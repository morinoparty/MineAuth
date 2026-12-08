package party.morino.mineauth.core.web.router.auth.oauth

import io.ktor.client.HttpClient
import io.ktor.client.request.forms.submitForm
import io.ktor.client.statement.HttpResponse
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.Parameters
import io.ktor.http.Url
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.install
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import io.ktor.server.testing.testApplication
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.koin.core.context.loadKoinModules
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import party.morino.mineauth.core.MineAuth
import party.morino.mineauth.core.file.data.JWTConfigData
import party.morino.mineauth.core.file.data.MineAuthConfig
import party.morino.mineauth.core.file.data.RateLimitConfig
import party.morino.mineauth.core.mocks.logging.RecordingLogHandler
import party.morino.mineauth.core.web.components.auth.ClientData
import party.morino.mineauth.core.web.ratelimit.OAuthRateLimits
import arrow.core.right
import party.morino.mineauth.core.web.passkey.PasskeyAssertion
import party.morino.mineauth.core.web.passkey.PasskeyService
import party.morino.mineauth.core.web.router.auth.oauth.AuthorizeRouter.authorizeRouter
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/**
 * passkeyでのログインの流量制限のルートテスト
 * テストホストの接続元は "localhost" 固定なので、全てのリクエストが同じクライアントとして数えられる
 */
class AuthorizeRouterRateLimitTest {
    private var now = 0L
    private val logHandler = RecordingLogHandler()
    private val redirectUri = "https://app.example.com/callback"
    private val success = PasskeyAssertion(UUID.fromString("00000000-0000-0000-0000-000000000001"), "Steve", listOf("hwk", "user"))

    // 1分間に許すログインの試行
    private val attemptsPerMinute = 2

    @BeforeEach
    fun setUp() {
        val plugin = mockk<MineAuth>(relaxed = true)
        every { plugin.logger } returns logHandler.newLogger()
        startKoin {
            modules(module {
                single { plugin }
                single { MineAuthConfig() }
                single { JWTConfigData(issuer = "https://auth.example.com", keyId = UUID.randomUUID()) }
            })
        }
        useRateLimits(RateLimitConfig(loginAttemptsPerMinutePerIp = attemptsPerMinute))

        val client = ClientData.PublicClientData("client", "Sample", listOf(redirectUri))
        mockkObject(OAuthService)
        every { OAuthService.getClientData(any()) } answers { client.takeIf { it.clientId == firstArg<String>() } }
        // passkeyの検証そのものは PasskeyServiceTest で確かめるので、ここでは成功させる
        mockkObject(PasskeyService)
        coEvery { PasskeyService.authenticate(any(), any(), any()) } returns success.right()
    }

    @AfterEach
    fun tearDown() {
        unmockkObject(OAuthService, PasskeyService)
        stopKoin()
        OAuthRouter.authorizedData.clear()
    }

    /** 流量制限を指定した設定に置き換える */
    private fun useRateLimits(config: RateLimitConfig): OAuthRateLimits {
        val limits = OAuthRateLimits(config, emptyList(), logHandler.newLogger(), clock = { now })
        loadKoinModules(module { single { limits } })
        return limits
    }

    /** 認可エンドポイントだけを持つアプリケーションで、リダイレクトを追わないクライアントを使ってテストする */
    private fun withClient(block: suspend (HttpClient) -> Unit) {
        testApplication {
            application {
                install(ContentNegotiation) { json(Json) }
                routing {
                    route("/oauth2") {
                        authorizeRouter()
                    }
                }
            }
            block(createClient { followRedirects = false })
        }
    }

    /** passkeyでのログインを送信する。overridesで有効なパラメータの一部を上書きできる（nullはキーごと削除する） */
    private suspend fun HttpClient.login(vararg overrides: Pair<String, String?>): HttpResponse {
        val defaults = mapOf(
            "response_type" to "code",
            "client_id" to "client",
            "redirect_uri" to redirectUri,
            "scope" to "openid",
            "state" to "state-1",
            "code_challenge" to "challenge",
            "code_challenge_method" to "S256",
            "mineauth_action" to "passkey",
            "credential" to "{}",
        )
        return submitForm(
            "/oauth2/authorize",
            Parameters.build { (defaults + overrides).forEach { (key, value) -> value?.let { append(key, it) } } },
        )
    }

    private fun HttpResponse.redirectParameters(): Parameters {
        assertEquals(HttpStatusCode.Found, status)
        return Url(assertNotNull(headers[HttpHeaders.Location])).parameters
    }

    @Test
    @DisplayName("Logins over the per-IP limit are not evaluated and redirect with temporarily_unavailable")
    fun limitedLoginIsNotEvaluated() = withClient { client ->
        repeat(attemptsPerMinute) { assertNotNull(client.login().redirectParameters()["code"]) }

        val limited = client.login()

        val redirect = limited.redirectParameters()
        assertEquals("temporarily_unavailable", redirect["error"])
        assertEquals("state-1", redirect["state"])
        assertNotNull(limited.headers[HttpHeaders.RetryAfter])
        coVerify(exactly = attemptsPerMinute) { PasskeyService.authenticate(any(), any(), any()) }
        // ログの洪水にならないよう、制限をログに出力しない
        assertEquals(emptyList(), logHandler.warnings)
    }
}
