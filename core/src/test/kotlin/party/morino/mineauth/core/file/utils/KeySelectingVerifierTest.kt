package party.morino.mineauth.core.file.utils

import com.auth0.jwt.JWT
import com.auth0.jwt.algorithms.Algorithm
import com.auth0.jwt.exceptions.JWTVerificationException
import com.nimbusds.jose.jwk.ECKey
import com.nimbusds.jose.jwk.JWKSet
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import party.morino.mineauth.core.mocks.logging.RecordingLogHandler
import party.morino.mineauth.core.model.SigningAlgorithm
import party.morino.mineauth.core.model.TokenKind
import java.io.File
import java.security.interfaces.ECPublicKey
import java.security.interfaces.RSAPrivateKey
import java.security.interfaces.RSAPublicKey
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/**
 * kidによる署名鍵の選択のテスト
 * ES256のID TokenがJWK Setの鍵で検証でき、algとkidが鍵と食い違うトークンは拒否されることを確認する
 */
class KeySelectingVerifierTest {
    @TempDir
    lateinit var generatedDir: File

    private val signingKeys = JwtTestSupport.signingKeys
    private val rs256Key = signingKeys.forAlgorithm(SigningAlgorithm.RS256)
    private val es256Key = signingKeys.forAlgorithm(SigningAlgorithm.ES256)

    /**
     * 指定したkidとアルゴリズムでID Tokenを発行する
     *
     * @param keyId JOSEヘッダーのkid（nullならkidを付けない）
     * @param algorithm 署名に使うアルゴリズム
     * @return 署名済みのID Token
     */
    private fun idToken(keyId: String?, algorithm: Algorithm): String =
        JwtTestSupport.sign(TokenKind.ID, algorithm = algorithm) {
            withSubject("subject")
            keyId?.let { withKeyId(it) }
        }

    @Test
    @DisplayName("ES256 ID token verifies with the JWKS key selected by its kid")
    fun es256IdTokenVerifiesWithPublishedKey() {
        SigningKeyPublisher(generatedDir, RecordingLogHandler().newLogger()).publish(
            JwtTestSupport.rsaKeyPair.private as RSAPrivateKey,
            JwtTestSupport.rsaKeyPair.public as RSAPublicKey,
            UUID.fromString(rs256Key.keyId),
            JwtTestSupport.es256KeyPair.public as ECPublicKey,
            UUID.fromString(es256Key.keyId)
        )
        val token = idToken(es256Key.keyId, es256Key.jwtAlgorithm)

        // RPと同じく、トークンのkidでjwks.jsonから鍵を選び、その鍵のalgで検証する
        val decoded = JWT.decode(token)
        val jwk = JWKSet.parse(generatedDir.resolve("jwks.json").readText()).getKeyByKeyId(decoded.keyId) as ECKey
        assertEquals(decoded.algorithm, jwk.algorithm.name)
        JWT.require(Algorithm.ECDSA256(jwk.toECPublicKey(), null)).build().verify(token)

        // MineAuth自身（id_token_hint）も同じトークンを受け付ける
        JwtTestSupport.verifiers.idTokenHint.verify(token)
    }

    @Test
    @DisplayName("Tokens whose header alg does not match the key selected by kid are rejected")
    fun algorithmAndKeyIdMismatchIsRejected() {
        val verifier = JwtTestSupport.verifiers.idTokenHint
        val mismatched = listOf(
            // ES256鍵のkidを名乗るRS256署名
            idToken(es256Key.keyId, rs256Key.jwtAlgorithm),
            // RS256鍵のkidを名乗るES256署名
            idToken(rs256Key.keyId, es256Key.jwtAlgorithm),
            // kidのないトークンは既定のRS256鍵でしか検証しない
            idToken(null, es256Key.jwtAlgorithm),
        )

        mismatched.forEach { token ->
            assertFailsWith<JWTVerificationException> { verifier.verify(token) }
        }
    }
}
