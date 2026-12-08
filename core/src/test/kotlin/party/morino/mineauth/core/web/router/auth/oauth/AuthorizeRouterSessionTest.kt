package party.morino.mineauth.core.web.router.auth.oauth

import io.ktor.client.HttpClient
import io.ktor.client.request.forms.submitForm
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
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
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.jetbrains.exposed.v1.jdbc.Database
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import party.morino.mineauth.api.config.PluginDirectory
import party.morino.mineauth.core.MineAuth
import party.morino.mineauth.core.database.DatabaseMigrator
import party.morino.mineauth.core.file.data.JWTConfigData
import party.morino.mineauth.core.file.data.MineAuthConfig
import party.morino.mineauth.core.file.data.OAuthConfigData
import party.morino.mineauth.core.file.data.ServerConfig
import party.morino.mineauth.core.file.data.SessionConfig
import party.morino.mineauth.core.web.components.auth.ClientData
import party.morino.mineauth.core.web.page.AuthorizePageRenderer
import party.morino.mineauth.core.web.ratelimit.RateLimitTestSupport
import arrow.core.right
import party.morino.mineauth.core.web.passkey.LoginApprovalService
import party.morino.mineauth.core.web.passkey.PasskeyAssertion
import party.morino.mineauth.core.web.passkey.PasskeyService
import party.morino.mineauth.core.web.router.auth.oauth.AuthorizeRouter.authorizeRouter
import java.io.File
import java.util.UUID
import java.util.logging.Logger
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * 認可画面のアカウント選択（記憶したアカウントでのログイン）のテスト
 * ログイン状態とゲーム内承認は実際のSQLiteに保存し、passkeyの検証だけをモックする
 */
class AuthorizeRouterSessionTest {
    @TempDir
    lateinit var rootDirectory: File

    private val endpoint = "/oauth2/authorize"
    private val baseUrl = "https://auth.example.com"
    private val redirectUri = "https://app.example.com/callback"
    private val playerId: UUID = UUID.fromString("00000000-0000-0000-0000-000000000001")

    private val validParams = mapOf(
        "response_type" to "code",
        "client_id" to "client",
        "redirect_uri" to redirectUri,
        "scope" to "openid profile",
        "state" to "state-1",
        "code_challenge" to "challenge",
        "code_challenge_method" to "S256",
    )

    @BeforeEach
    fun setUp() {
        File(rootDirectory, AuthorizePageRenderer.OVERRIDE_PATH).apply {
            parentFile.mkdirs()
            writeText("<html>${AuthorizePageRenderer.CAPABILITY_MARKER}${AuthorizePageRenderer.PLACEHOLDER}</html>")
        }
        Database.connect(url = "jdbc:sqlite:${rootDirectory.resolve("test.db")}", driver = "org.sqlite.JDBC")
        DatabaseMigrator.migrate()

        val plugin = mockk<MineAuth>(relaxed = true)
        every { plugin.logger } returns Logger.getLogger("AuthorizeRouterSessionTest")
        val pluginDirectory = mockk<PluginDirectory>()
        every { pluginDirectory.getRootDirectory() } returns rootDirectory
        startKoin {
            modules(
                module {
                    single { plugin }
                    single { pluginDirectory }
                    single { JWTConfigData(issuer = baseUrl, keyId = UUID.randomUUID()) }
                    single { OAuthConfigData(applicationName = "MineAuth", logoUrl = "/assets/lock.svg") }
                    single { RateLimitTestSupport.disabled() }
                    single { MineAuthConfig(server = ServerConfig(baseUrl = baseUrl), session = SessionConfig(enabled = true)) }
                },
            )
        }

        val client = ClientData.PublicClientData("client", "Sample", listOf(redirectUri))
        mockkObject(OAuthService)
        every { OAuthService.getClientData(any()) } answers { client.takeIf { it.clientId == firstArg<String>() } }
        mockkObject(PasskeyService)
        coEvery { PasskeyService.authenticate(any(), any(), any()) } returns PasskeyAssertion(playerId, "Steve", PASSKEY_AMR).right()
    }

    @AfterEach
    fun tearDown() {
        unmockkObject(OAuthService, PasskeyService)
        stopKoin()
        OAuthRouter.authorizedData.clear()
    }

    private fun withClient(block: suspend (HttpClient) -> Unit) {
        testApplication {
            application {
                install(ContentNegotiation) { json(Json) }
                routing { route("/oauth2") { authorizeRouter() } }
            }
            block(createClient { followRedirects = false })
        }
    }

    private fun params(vararg extra: Pair<String, String?>): Parameters = Parameters.build {
        (validParams + extra).forEach { (key, value) -> value?.let { append(key, it) } }
    }

    /** 同じオリジンのフォームから送信する（Cookieは引数で渡す） */
    private suspend fun HttpClient.post(cookie: String?, vararg extra: Pair<String, String?>): HttpResponse =
        submitForm(endpoint, params(*extra)) {
            header("Sec-Fetch-Site", "same-origin")
            cookie?.let { header(HttpHeaders.Cookie, it) }
        }

    private suspend fun HttpClient.page(cookie: String, vararg extra: Pair<String, String>) =
        get(endpoint) {
            url { parameters.appendAll(params(*extra)) }
            header(HttpHeaders.Cookie, cookie)
        }.bodyAsText().let { html ->
            val json = html.substringAfter("""type="application/json">""").substringBefore("</script>")
            Json.parseToJsonElement(json).jsonObject
        }

    /** passkeyでログインして記憶させ、Cookieを返す */
    private suspend fun HttpClient.rememberLogin(): String {
        val response = post(null, "mineauth_action" to "passkey", "credential" to "{}", "remember" to "on")
        assertEquals(HttpStatusCode.Found, response.status)
        val setCookie = assertNotNull(response.headers[HttpHeaders.SetCookie])
        assertTrue(setCookie.startsWith("__Host-mineauth_session=") && "HttpOnly" in setCookie && "Secure" in setCookie)
        return setCookie.substringBefore(';')
    }

    private fun HttpResponse.redirectParameters(): Parameters {
        assertEquals(HttpStatusCode.Found, status)
        return Url(assertNotNull(headers[HttpHeaders.Location])).parameters
    }

    @Test
    @DisplayName("A remembered account authorizes without a passkey and keeps the original auth_time")
    fun selectRememberedAccount() = withClient { client ->
        val cookie = client.rememberLogin()
        val firstAuthTime = OAuthRouter.authorizedData.values.single().authTime
        OAuthRouter.authorizedData.clear()

        val model = client.page(cookie)
        val account = model["accounts"]!!.jsonArray.single().jsonObject
        assertEquals("Steve", account["name"]!!.jsonPrimitive.content)
        // フォームで送る識別子はスロットだけで、UUIDのフィールドは持たない（頭の画像のURLは pictureFormat に従う）
        assertEquals(setOf("slot", "name", "pictureUrl", "reauthRequired", "preselected"), account.keys)

        val response = client.post(
            cookie,
            "mineauth_action" to "select_account",
            "account" to account["slot"]!!.jsonPrimitive.content,
            "csrf_token" to model["csrfToken"]!!.jsonPrimitive.content,
        )

        assertNotNull(response.redirectParameters()["code"])
        val data = OAuthRouter.authorizedData.values.single()
        assertEquals(playerId, data.uniqueId)
        assertEquals(firstAuthTime, data.authTime)
        assertEquals(PASSKEY_AMR, data.amr)
        // passkeyの検証は最初のログインの1回だけ
        coVerify(exactly = 1) { PasskeyService.authenticate(any(), any(), any()) }
    }

    @Test
    @DisplayName("Selection is refused without a matching CSRF token or with prompt=login")
    fun selectionRequiresCsrfAndFreshLogin() = withClient { client ->
        val cookie = client.rememberLogin()
        OAuthRouter.authorizedData.clear()
        val model = client.page(cookie)
        val slot = model["accounts"]!!.jsonArray.single().jsonObject["slot"]!!.jsonPrimitive.content
        val csrf = model["csrfToken"]!!.jsonPrimitive.content

        // 他のリクエスト用のトークン（state違い）は使えない
        val wrongState = client.post(cookie, "mineauth_action" to "select_account", "account" to slot, "csrf_token" to csrf, "state" to "other")
        assertEquals(HttpStatusCode.Forbidden, wrongState.status)

        // prompt=login を付け足した送信は、CSRFトークンが合っていても（付け足すと合わない）コードを発行しない
        val promptLogin = client.post(cookie, "mineauth_action" to "select_account", "account" to slot, "csrf_token" to csrf, "prompt" to "login")
        assertEquals(HttpStatusCode.Forbidden, promptLogin.status)

        // 他のサイトからの送信は拒否する
        val crossSite = client.submitForm(endpoint, params("mineauth_action" to "select_account", "account" to slot, "csrf_token" to csrf)) {
            header("Sec-Fetch-Site", "cross-site")
            header(HttpHeaders.Cookie, cookie)
        }
        assertEquals(HttpStatusCode.Forbidden, crossSite.status)

        assertTrue(OAuthRouter.authorizedData.isEmpty())
    }

    @Test
    @DisplayName("prompt=none returns login_required even with a remembered account")
    fun promptNoneStaysLoginRequired() = withClient { client ->
        val cookie = client.rememberLogin()

        val response = client.get(endpoint) {
            url { parameters.appendAll(params("prompt" to "none")) }
            header(HttpHeaders.Cookie, cookie)
        }

        assertEquals("login_required", response.redirectParameters()["error"])
    }

    @Test
    @DisplayName("In-game approval signs in only the browser that showed the code, after approval")
    fun inGameApprovalIsBoundToBrowser() = withClient { client ->
        val started = client.post(null, "mineauth_action" to "approval_start")
        assertEquals(HttpStatusCode.OK, started.status)
        val setCookie = assertNotNull(started.headers[HttpHeaders.SetCookie])
        assertTrue(setCookie.startsWith("__Host-mineauth_approval=") && "HttpOnly" in setCookie)
        val cookie = setCookie.substringBefore(';')
        val html = started.bodyAsText()
        val model = Json.parseToJsonElement(html.substringAfter("""type="application/json">""").substringBefore("</script>")).jsonObject
        val code = model["approval"]!!.jsonObject["code"]!!.jsonPrimitive.content

        // 承認前は待ち状態のまま、コードを表示し続ける
        val pending = client.post(cookie, "mineauth_action" to "approval_complete", "approval_code" to code)
        assertTrue(pending.bodyAsText().contains(""""notice":"approval_pending""""))

        assertEquals("Sample", LoginApprovalService.approve(playerId, "Steve", code).getOrNull())

        // コードを知っていても、別のブラウザ（Cookie無し）では使えない
        val otherBrowser = client.post(null, "mineauth_action" to "approval_complete", "approval_code" to code)
        assertTrue(otherBrowser.bodyAsText().contains(""""notice":"approval_expired""""))

        val completed = client.post(cookie, "mineauth_action" to "approval_complete", "approval_code" to code)
        assertNotNull(completed.redirectParameters()["code"])
        val data = OAuthRouter.authorizedData.values.single()
        assertEquals(playerId, data.uniqueId)
        assertEquals(listOf("mca"), data.amr)

        // 承認は1回だけ使える
        val replay = client.post(cookie, "mineauth_action" to "approval_complete", "approval_code" to code)
        assertTrue(replay.bodyAsText().contains(""""notice":"approval_expired""""))
    }

    private companion object {
        val PASSKEY_AMR = listOf("hwk", "user", "mfa")
    }
}
