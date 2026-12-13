package party.morino.mineauth.core.file.utils

import arrow.core.getOrElse
import org.bouncycastle.openssl.jcajce.JcaPEMWriter
import org.bouncycastle.util.io.pem.PemObject
import org.koin.core.component.KoinComponent
import org.koin.core.component.get
import org.koin.core.component.inject
import party.morino.mineauth.core.MineAuth
import party.morino.mineauth.core.file.data.JWTConfigData
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.PublicKey
import java.security.SecureRandom
import java.security.interfaces.ECPrivateKey
import java.security.interfaces.ECPublicKey
import java.security.interfaces.RSAPrivateKey
import java.security.interfaces.RSAPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import java.util.*

/**
 * 署名鍵ペア（RS256用のRSA鍵とES256用のEC P-256鍵）の管理ユーティリティ
 * 鍵の生成と読み込みを行い、証明書とJWKsは SigningKeyPublisher で署名鍵に揃える
 *
 * 生成されるファイルは plugins/MineAuth/generated/ に配置される
 * RSA鍵は従来どおり privateKey.pem / publicKey.pem、EC鍵は es256PrivateKey.pem / es256PublicKey.pem に置く
 */
object KeyUtils : KoinComponent {
    private val plugin: MineAuth by inject()

    // 生成ファイル用ディレクトリ
    val generatedDir: File
        get() = plugin.dataFolder.resolve("generated")

    /**
     * 鍵ペアを用意し、公開用ファイルを署名鍵とkidに揃える
     * 起動時と /mineauth reload の両方で呼ばれる
     */
    fun init() {
        // generated ディレクトリを作成
        generatedDir.mkdirs()

        // 鍵ごとに存在を確認するため、RSA鍵だけがある既存の環境でもES256鍵は初回起動時に生成される
        generateKeyPairIfMissing(RSA_KEY_FILES)
        generateKeyPairIfMissing(ES256_KEY_FILES)

        // getKeys()は実際に署名に使っている鍵を返すので、reload時も署名と同じ鍵で比較できる
        val (privateKey, publicKey) = getKeys()
        val (_, es256PublicKey) = getEs256Keys()
        warnIfKeyFilesChanged(RSA_KEY_FILES, getKeys())
        warnIfKeyFilesChanged(ES256_KEY_FILES, getEs256Keys())

        // JWTConfigData は ConfigLoader で既に登録済みで、reloadでは新しいkeyIdに置き換わっている
        // トークンのkidも発行時に同じ値を取得するため、ここで揃えておけば一致する
        val jwtConfigData: JWTConfigData = get()
        SigningKeyPublisher(generatedDir, plugin.logger)
            .publish(
                privateKey as RSAPrivateKey,
                publicKey as RSAPublicKey,
                jwtConfigData.keyId,
                es256PublicKey as ECPublicKey,
                jwtConfigData.es256KeyId
            )
            .getOrElse { error(it.message) }
    }

    /**
     * ディスク上の鍵が署名に使っている鍵と異なる場合に警告する
     *
     * 署名鍵は起動時に一度だけ読み込むため、reloadでは差し替わらない。
     * 差し替えたつもりで古い鍵のまま動き続けることのないよう、再起動が必要なことを管理者へ知らせる。
     * 読み込めないファイルも再起動時に問題になるので同様に警告する（署名には影響しないのでreloadは失敗させない）。
     */
    private fun warnIfKeyFilesChanged(files: KeyFiles, keysInUse: Pair<PrivateKey, PublicKey>) {
        val keysOnDisk = try {
            loadKeysFromDisk(files)
        } catch (e: IOException) {
            null
        } catch (e: GeneralSecurityException) {
            null
        } catch (e: IllegalArgumentException) {
            // Base64として不正な場合
            null
        }
        if (keysOnDisk != keysInUse) {
            plugin.logger.warning(
                "${files.privateKeyFile} or ${files.publicKeyFile} on disk differs from the signing key in use. " +
                    "Key files are read once at startup, so restart the server to apply them."
            )
        }
    }

    /**
     * 鍵ファイルが無ければ鍵ペアを生成して書き出す
     * 片方でも存在する場合は管理者が配置した鍵とみなし、上書きしない
     *
     * @param files 生成する鍵の種類とファイル名
     */
    private fun generateKeyPairIfMissing(files: KeyFiles) {
        val privateKeyFile = generatedDir.resolve(files.privateKeyFile)
        val publicKeyFile = generatedDir.resolve(files.publicKeyFile)
        if (privateKeyFile.exists() || publicKeyFile.exists()) {
            plugin.logger.warning("Key files already exist: ${files.privateKeyFile}, ${files.publicKeyFile}.")
            return
        }
        privateKeyFile.parentFile.mkdirs()
        publicKeyFile.parentFile.mkdirs()
        privateKeyFile.createNewFile()
        publicKeyFile.createNewFile()
        val keyPair = files.generator().generateKeyPair()

        JcaPEMWriter(privateKeyFile.writer()).use { pemWriter ->
            pemWriter.writeObject(
                PemObject("PRIVATE KEY", keyPair.private.encoded)
            )
        }

        JcaPEMWriter(publicKeyFile.writer()).use { pemWriter ->
            pemWriter.writeObject(
                PemObject("PUBLIC KEY", keyPair.public.encoded)
            )
        }
    }

    // 鍵ペアのキャッシュ（PEMファイルの読み込みは初回のみ）
    // lazy はデフォルトでスレッドセーフ（SynchronizedLazyImpl）
    private val cachedKeys: Pair<PrivateKey, PublicKey> by lazy { loadKeysFromDisk(RSA_KEY_FILES) }

    // ES256鍵ペアのキャッシュ（RSA鍵と同じく起動後は差し替えない）
    private val cachedEs256Keys: Pair<PrivateKey, PublicKey> by lazy { loadEs256KeysFromDisk() }

    /**
     * RSA鍵ペアを取得する（キャッシュ済み）
     * 初回呼び出し時にPEMファイルから読み込み、以降はキャッシュを返す
     *
     * @return Pair(秘密鍵, 公開鍵)
     */
    fun getKeys(): Pair<PrivateKey, PublicKey> = cachedKeys

    /**
     * ES256（EC P-256）鍵ペアを取得する（キャッシュ済み）
     *
     * @return Pair(秘密鍵, 公開鍵)
     */
    fun getEs256Keys(): Pair<PrivateKey, PublicKey> = cachedEs256Keys

    /**
     * ES256鍵ペアを読み込み、P-256の鍵であることを確認する
     * java-jwtのECDSA256は曲線を確認しないため、別の曲線の鍵を置かれてもES256として署名してしまうのを防ぐ
     */
    private fun loadEs256KeysFromDisk(): Pair<PrivateKey, PublicKey> {
        val keys = loadKeysFromDisk(ES256_KEY_FILES)
        val publicKey = keys.second as ECPublicKey
        val privateKey = keys.first as ECPrivateKey
        require(publicKey.params.curve.field.fieldSize == P256_FIELD_SIZE && privateKey.params.curve == publicKey.params.curve) {
            "${ES256_KEY_FILES.privateKeyFile} and ${ES256_KEY_FILES.publicKeyFile} must hold a P-256 key pair"
        }
        return keys
    }

    /**
     * PEMファイルから鍵ペアを読み込む（内部用）
     *
     * @param files 読み込む鍵の種類とファイル名
     */
    private fun loadKeysFromDisk(files: KeyFiles): Pair<PrivateKey, PublicKey> {
        val privateKeyFile = generatedDir.resolve(files.privateKeyFile)
        val publicKeyFile = generatedDir.resolve(files.publicKeyFile)
        val privateKeyContent = privateKeyFile.readText()
            .replace("-----BEGIN PRIVATE KEY-----", "")
            .replace("-----END PRIVATE KEY-----", "")
            .replace("\\s+".toRegex(), "")
        val publicKeyContent = publicKeyFile.readText()
            .replace("-----BEGIN PUBLIC KEY-----", "")
            .replace("-----END PUBLIC KEY-----", "")
            .replace("\\s+".toRegex(), "")
        val keyFactory = KeyFactory.getInstance(files.keyAlgorithm)
        val privateKey = keyFactory.generatePrivate(PKCS8EncodedKeySpec(Base64.getDecoder().decode(privateKeyContent)))
        val publicKey = keyFactory.generatePublic(
            X509EncodedKeySpec(
                Base64.getDecoder().decode(publicKeyContent)
            )
        )
        return Pair(privateKey, publicKey)
    }

    /**
     * 鍵ペアの種類と保存先のファイル名
     *
     * @property keyAlgorithm JCAの鍵アルゴリズム名（KeyFactory / KeyPairGenerator に渡す）
     * @property privateKeyFile 秘密鍵のファイル名（generated/ 相対）
     * @property publicKeyFile 公開鍵のファイル名（generated/ 相対）
     * @property generator 新しい鍵ペアの生成器を作る関数
     */
    private class KeyFiles(
        val keyAlgorithm: String,
        val privateKeyFile: String,
        val publicKeyFile: String,
        val generator: () -> KeyPairGenerator
    )

    // RS256用のRSA鍵（既存の環境と同じファイル名を使い続ける）
    private val RSA_KEY_FILES = KeyFiles("RSA", "privateKey.pem", "publicKey.pem") {
        KeyPairGenerator.getInstance("RSA").apply { initialize(2048, SecureRandom()) }
    }

    // ES256用のEC P-256鍵
    private val ES256_KEY_FILES = KeyFiles("EC", "es256PrivateKey.pem", "es256PublicKey.pem") {
        KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1"), SecureRandom()) }
    }

    // P-256の素体のビット数
    private const val P256_FIELD_SIZE = 256
}
