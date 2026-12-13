package party.morino.mineauth.core.file.utils

import com.auth0.jwt.JWT
import com.auth0.jwt.JWTCreator
import com.auth0.jwt.algorithms.Algorithm
import party.morino.mineauth.core.model.SigningAlgorithm
import party.morino.mineauth.core.model.TokenKind
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.interfaces.ECPrivateKey
import java.security.interfaces.ECPublicKey
import java.security.interfaces.RSAPrivateKey
import java.security.interfaces.RSAPublicKey
import java.time.Duration
import java.security.spec.ECGenParameterSpec
import java.time.Instant
import java.util.Date
import java.util.UUID

/**
 * JWTを扱うテスト用のヘルパー
 *
 * KeyUtilsはプラグインのデータフォルダの鍵を読み、結果をJVM全体でキャッシュする。
 * テスト間で影響し合わないよう、ここでは鍵をメモリ上で生成してTokenVerifiersへ直接渡す
 */
internal object JwtTestSupport {
    const val ISSUER = "https://issuer.test"

    // RSA鍵の生成は遅いため、テスト全体で1つを共有する（公開鍵はJWK Setの生成にも使う）
    val rsaKeyPair: KeyPair by lazy { KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair() }

    val algorithm: Algorithm by lazy {
        Algorithm.RSA256(rsaKeyPair.public as RSAPublicKey, rsaKeyPair.private as RSAPrivateKey)
    }

    // ES256の鍵ペア（公開鍵はJWK Setの生成にも使う）
    val es256KeyPair: KeyPair by lazy {
        KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
    }

    val es256Algorithm: Algorithm by lazy {
        Algorithm.ECDSA256(es256KeyPair.public as ECPublicKey, es256KeyPair.private as ECPrivateKey)
    }

    // 本番と同じくRS256とES256の鍵を1つずつ持つ
    val signingKeys: SigningKeys by lazy {
        SigningKeys(
            listOf(
                SigningKey(SigningAlgorithm.RS256, UUID.randomUUID().toString(), algorithm),
                SigningKey(SigningAlgorithm.ES256, UUID.randomUUID().toString(), es256Algorithm)
            )
        )
    }

    val verifiers: TokenVerifiers by lazy { TokenVerifiers(signingKeys, listOf(ISSUER)) }

    /**
     * 別の鍵を持つアルゴリズムを生成する
     *
     * @return 新しいRSA256アルゴリズム
     */
    fun newAlgorithm(): Algorithm {
        val keyPair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        return Algorithm.RSA256(keyPair.public as RSAPublicKey, keyPair.private as RSAPrivateKey)
    }

    /**
     * 本番と同じビルダーで指定した種別のトークンを発行する
     *
     * @param kind トークンの種別
     * @param expiresIn 現在時刻から有効期限までの期間（負の値で期限切れ）
     * @param algorithm 署名に使うアルゴリズム
     * @param configure クレームの追加設定
     * @return 署名済みのJWT
     */
    fun sign(
        kind: TokenKind,
        expiresIn: Duration = Duration.ofMinutes(5),
        algorithm: Algorithm = this.algorithm,
        configure: JWTCreator.Builder.() -> Unit = {}
    ): String = JwtProvider.newToken(kind)
        .withIssuer(ISSUER)
        .withExpiresAt(Date.from(Instant.now().plus(expiresIn)))
        .apply(configure)
        .sign(algorithm)

    /**
     * 明示的なtypを導入する前の形式（typ: JWT）で旧トークンを発行する
     *
     * @param tokenType token_typeクレームの値
     * @param configure クレームの追加設定
     * @return 署名済みのJWT
     */
    fun signLegacy(tokenType: String, configure: JWTCreator.Builder.() -> Unit = {}): String = JWT.create()
        .withIssuer(ISSUER)
        .withExpiresAt(Date.from(Instant.now().plus(Duration.ofMinutes(5))))
        .withClaim(TokenKind.TOKEN_TYPE_CLAIM, tokenType)
        .apply(configure)
        .sign(algorithm)
}
