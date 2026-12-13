package party.morino.mineauth.core.file.utils

import com.nimbusds.jose.JWSAlgorithm
import com.nimbusds.jose.jwk.ECKey
import com.nimbusds.jose.jwk.JWKSet
import com.nimbusds.jose.jwk.KeyUse
import com.nimbusds.jose.jwk.RSAKey
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import party.morino.mineauth.core.mocks.logging.RecordingLogHandler
import java.io.File
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.interfaces.ECPublicKey
import java.security.interfaces.RSAPrivateKey
import java.security.interfaces.RSAPublicKey
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * 公開用ファイルの同期のテスト
 * jwks.jsonとcertificate.pemが常に署名鍵とkidに揃い、揃っていれば書き換えられないことを確認する
 */
class SigningKeyPublisherTest {
    @TempDir
    lateinit var generatedDir: File

    private val logHandler = RecordingLogHandler()
    private val keyId = UUID.randomUUID()
    private val es256KeyId = UUID.randomUUID()

    private val jwksFile: File get() = generatedDir.resolve("jwks.json")
    private val certificateFile: File get() = generatedDir.resolve("certificate.pem")

    /**
     * 指定したディレクトリの公開用ファイルを鍵ペアとkidに揃える
     */
    private fun publish(keyPair: KeyPair, keyId: UUID, directory: File = generatedDir) =
        SigningKeyPublisher(directory, logHandler.newLogger())
            .publish(
                keyPair.private as RSAPrivateKey,
                keyPair.public as RSAPublicKey,
                keyId,
                JwtTestSupport.es256KeyPair.public as ECPublicKey,
                es256KeyId
            )

    /**
     * 公開中のJWKと証明書が鍵ペアとkidに一致することを確認する
     */
    private fun assertPublished(keyPair: KeyPair, keyId: UUID) {
        val publicKey = keyPair.public as RSAPublicKey
        val jwk = assertNotNull(JWKSet.parse(jwksFile.readText()).getKeyByKeyId(keyId.toString())) as RSAKey
        assertEquals(publicKey.modulus, jwk.modulus.decodeToBigInteger())
        assertEquals(publicKey.publicExponent, jwk.publicExponent.decodeToBigInteger())
        // 配信されるファイルに秘密鍵が含まれてはならない
        assertFalse(jwk.isPrivate)
        assertTrue(PublishedKeyInspector.inspectCertificate(certificateFile.readText(), publicKey).isRight())
    }

    @Test
    @DisplayName("Replacing the key pair regenerates both files once and warns")
    fun replacedKeyPairRegenerates() {
        publish(firstKeyPair, keyId)

        assertTrue(publish(secondKeyPair, keyId).isRight())

        assertPublished(secondKeyPair, keyId)
        assertEquals(1, logHandler.warnings.size)
        assertTrue(logHandler.warnings.single().contains(PublishedKeyIssue.CERTIFICATE_KEY_DIFFERS.description))

        // 揃った後の起動では再生成も警告もしない
        publish(secondKeyPair, keyId)
        assertEquals(1, logHandler.warnings.size)
    }

    @Test
    @DisplayName("Changing keyId regenerates the JWK Set with the new kid")
    fun changedKeyIdRegenerates() {
        publish(firstKeyPair, keyId)
        val newKeyId = UUID.randomUUID()

        assertTrue(publish(firstKeyPair, newKeyId).isRight())

        assertPublished(firstKeyPair, newKeyId)
        assertTrue(logHandler.warnings.single().contains(PublishedKeyIssue.JWKS_KEY_ID_NOT_FOUND.description))
    }

    @Test
    @DisplayName("Upgrading from an RSA-only JWK Set adds the ES256 key with alg and use, logged as info")
    fun rsaOnlyJwksGainsEs256Key() {
        publish(firstKeyPair, keyId)
        // ES256の導入前の形式（alg と use を持たないRSA鍵だけ）に戻す
        val legacyRsaKey = RSAKey.Builder(firstKeyPair.public as RSAPublicKey).keyID(keyId.toString()).build()
        jwksFile.writeText(JWKSet(legacyRsaKey).toString(true))

        assertTrue(publish(firstKeyPair, keyId).isRight())

        assertPublished(firstKeyPair, keyId)
        val jwkSet = JWKSet.parse(jwksFile.readText())
        val rsaKey = jwkSet.getKeyByKeyId(keyId.toString())
        assertEquals(JWSAlgorithm.RS256, rsaKey.algorithm)
        assertEquals(KeyUse.SIGNATURE, rsaKey.keyUse)
        val ecKey = assertNotNull(jwkSet.getKeyByKeyId(es256KeyId.toString())) as ECKey
        assertEquals(JWSAlgorithm.ES256, ecKey.algorithm)
        assertEquals(KeyUse.SIGNATURE, ecKey.keyUse)
        assertEquals((JwtTestSupport.es256KeyPair.public as ECPublicKey).w, ecKey.toECPublicKey().w)
        assertFalse(ecKey.isPrivate)
        // アップグレードは想定どおりの再生成なので警告しない
        assertTrue(logHandler.warnings.isEmpty())
    }

    private companion object {
        // RSA鍵の生成は遅いので、テスト間で共有する
        val firstKeyPair: KeyPair = generateKeyPair()
        val secondKeyPair: KeyPair = generateKeyPair()

        fun generateKeyPair(): KeyPair =
            KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
    }
}
