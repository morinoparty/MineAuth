package party.morino.mineauth.core.web.ratelimit

import arrow.core.left
import arrow.core.right
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import party.morino.mineauth.core.file.data.RateLimitConfig
import party.morino.mineauth.core.mocks.logging.RecordingLogHandler
import party.morino.mineauth.core.web.components.auth.ClientData
import party.morino.mineauth.core.web.router.auth.oauth.ClientAuthFailure
import party.morino.mineauth.core.web.router.auth.oauth.ClientAuthFailureKind
import party.morino.mineauth.core.web.router.auth.oauth.OAuthErrorCode
import kotlin.test.assertEquals

/**
 * OAuthRateLimitsのテスト
 * 設定の反映と、失敗の数え方（どのキーに記録し、何でリセットするか）を確認する
 */
class OAuthRateLimitsTest {
    private var now = 0L
    private val logHandler = RecordingLogHandler()
    private val invalidClient = ClientAuthFailure(
        OAuthErrorCode.INVALID_CLIENT,
        "Client authentication failed",
        ClientAuthFailureKind.CREDENTIALS_REJECTED
    )
    private val publicClient = ClientData.PublicClientData("public", "Public", emptyList())
    private val confidentialClient = ClientData.ConfidentialClientData("confidential", "Confidential", emptyList(), "hash")

    private fun limits(config: RateLimitConfig = RateLimitConfig()) =
        OAuthRateLimits(config, emptyList(), logHandler.newLogger(), clock = { now })

    private fun ip(lastOctet: Int) = ClientIpKey("203.0.113.$lastOctet")

    @Test
    @DisplayName("Public clients are counted per IP and confidential clients per client_id")
    fun tokenRequestsSpendOneBucket() {
        val limits = limits(RateLimitConfig(tokenRequestsPerMinutePerIp = 1, tokenRequestsPerMinutePerClient = 1))

        // Publicクライアントは誰でも名乗れるので、別のIPからの利用で正規の利用者を締め出せない
        assertEquals(Unit.right(), limits.acquireTokenRequest(ip(1), publicClient))
        assertEquals(RateLimited(60).left(), limits.acquireTokenRequest(ip(1), publicClient))
        assertEquals(Unit.right(), limits.acquireTokenRequest(ip(2), publicClient))

        // Confidentialクライアントはclient_idで数え、IPのバケットは使わない
        assertEquals(Unit.right(), limits.acquireTokenRequest(ip(1), confidentialClient))
        assertEquals(RateLimited(60).left(), limits.acquireTokenRequest(ip(3), confidentialClient))
    }

    @Test
    @DisplayName("Client authentication allows 10 failures per IP and counts only rejected credentials")
    fun clientAuthBackoff() {
        val limits = limits()

        // 照合していない失敗と、混雑で照合しなかった失敗は数えない
        repeat(50) {
            limits.recordClientAuthFailure(ip(1), ClientAuthFailure(OAuthErrorCode.INVALID_REQUEST, "bad"))
            limits.recordClientAuthFailure(
                ip(1),
                ClientAuthFailure(OAuthErrorCode.INVALID_CLIENT, "Client authentication required")
            )
            limits.recordClientAuthFailure(
                ip(1),
                ClientAuthFailure(OAuthErrorCode.TEMPORARILY_UNAVAILABLE, "busy", ClientAuthFailureKind.VERIFIER_BUSY)
            )
        }
        assertEquals(Unit.right(), limits.checkClientAuthentication(ip(1)))

        repeat(10) { limits.recordClientAuthFailure(ip(1), invalidClient) }
        assertEquals(Unit.right(), limits.checkClientAuthentication(ip(1)))

        limits.recordClientAuthFailure(ip(1), invalidClient)
        assertEquals(RateLimited(1).left(), limits.checkClientAuthentication(ip(1)))
        // 別のIPには影響しない
        assertEquals(Unit.right(), limits.checkClientAuthentication(ip(2)))
    }

    @Test
    @DisplayName("Code failures block the IP after 5")
    fun loginIpBackoffBlocksAfterFiveFailures() {
        val limits = limits()

        repeat(5) { limits.recordLoginFailure(ip(1)) }
        assertEquals(Unit.right(), limits.acquireLoginAttempt(ip(1)))

        limits.recordLoginFailure(ip(1))
        assertEquals(RateLimited(1).left(), limits.acquireLoginAttempt(ip(1)))
        // 別のIPには影響しない
        assertEquals(Unit.right(), limits.acquireLoginAttempt(ip(2)))
    }
}
