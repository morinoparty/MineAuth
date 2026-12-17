package party.morino.mineauth.core.web.router.auth.oauth

import arrow.core.Either
import arrow.core.getOrElse
import arrow.core.raise.either
import arrow.core.right
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.Parameters
import io.ktor.server.application.install
import io.ktor.server.request.receiveParameters
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.RoutingContext
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import io.opentelemetry.api.trace.Span
import org.bukkit.Bukkit
import org.koin.core.component.KoinComponent
import org.koin.core.component.get
import party.morino.mineauth.api.qr.QrDisplayApi
import party.morino.mineauth.core.file.data.JWTConfigData
import party.morino.mineauth.core.file.data.OAuthConfigData
import party.morino.mineauth.core.model.passkey.EnrollmentTarget
import party.morino.mineauth.core.model.passkey.PasskeyUser
import party.morino.mineauth.core.repository.PasskeyError
import party.morino.mineauth.core.repository.PasskeyEnrollmentRepository
import party.morino.mineauth.core.repository.PasskeyRepository
import party.morino.mineauth.core.web.page.AuthorizePageRenderer
import party.morino.mineauth.core.web.passkey.HumanCode
import party.morino.mineauth.core.web.passkey.PasskeyFailure
import party.morino.mineauth.core.web.passkey.PasskeyService
import party.morino.mineauth.core.web.ratelimit.OAuthRateLimits
import party.morino.mineauth.core.web.ratelimit.clientIpOf
import party.morino.mineauth.core.web.ratelimit.markRateLimited
import party.morino.mineauth.core.web.router.auth.data.EnrollPageModel
import party.morino.mineauth.core.web.session.BrowserSessionService
import party.morino.mineauth.core.web.session.SessionSecrets
import party.morino.mineauth.core.web.telemetry.TelemetryAttributes
import kotlinx.serialization.json.JsonObject

/**
 * passkeyの登録画面を提供するルーター
 *
 * ゲームにログインしていることを本人の証明にする。ゲーム内の /ma register が発行したリンクのトークン
 * （またはプレイヤー名と短いコード）を使い捨てで確認し、そのブラウザでpasskeyを作らせる
 *
 * GET  /passkey/enroll: トークンやコードを入力する画面を表示する（リンクのトークンはURLのフラグメントにあり、画面のJSが送る）
 * POST /passkey/enroll: mineauth_action が enroll_start ならトークンを確認して作成のオプションを返し、
 *                       enroll_finish なら作成したpasskeyを検証して保存する
 */
object PasskeyEnrollRouter : KoinComponent {
    // フォームのフィールド
    private const val ACTION_FIELD = "mineauth_action"
    private const val TOKEN_FIELD = "token"
    private const val CODE_FIELD = "code"
    private const val PLAYER_FIELD = "player_name"
    private const val CREDENTIAL_FIELD = "credential"
    private const val NICKNAME_FIELD = "nickname"

    private const val ACTION_START = "enroll_start"
    private const val ACTION_FINISH = "enroll_finish"

    /**
     * 登録画面のルーティングを設定する
     */
    fun Route.passkeyEnrollRouter() {
        route("/passkey/enroll") {
            // 認可画面と同じく、iframeへの埋め込みとキャッシュを禁止する
            install(AuthorizeSecurityHeaders)

            get {
                renderEnroll(EnrollPageModel.STEP_START)
            }

            post {
                val params = call.receiveParameters()
                // 他のサイトから、そのサイトが用意したトークンで登録させない
                if (!BrowserSessionService.isSameOrigin(call)) {
                    renderEnroll(EnrollPageModel.STEP_START, notice = EnrollNotice.CSRF_FAILED, status = HttpStatusCode.Forbidden)
                    return@post
                }
                when (params[ACTION_FIELD]) {
                    ACTION_START -> handleStart(params)
                    ACTION_FINISH -> handleFinish(params)
                    else -> renderEnroll(EnrollPageModel.STEP_START, status = HttpStatusCode.BadRequest)
                }
            }
        }
    }

    /**
     * トークンまたはコードを確認し、passkeyを作るためのオプションを返す
     *
     * @param params フォームのパラメータ
     */
    private suspend fun RoutingContext.handleStart(params: Parameters) {
        // 設定は/mineauth reloadで置き換わるため、保持せずリクエストごとに取得する
        val rateLimits = get<OAuthRateLimits>()
        val clientIp = rateLimits.clientIpOf(call)
        rateLimits.acquireLoginAttempt(clientIp).onLeft { limited ->
            call.markRateLimited(limited)
            renderEnroll(EnrollPageModel.STEP_START, notice = EnrollNotice.RATE_LIMITED, status = HttpStatusCode.TooManyRequests)
            return
        }

        val now = System.currentTimeMillis()
        val target = consumeTicket(params, now).getOrElse {
            renderEnroll(EnrollPageModel.STEP_START, notice = EnrollNotice.UNAVAILABLE)
            return
        }
        if (target == null) {
            // 短いコードは推測されうるので、失敗を数えて総当たりを止める
            rateLimits.recordLoginFailure(clientIp)
            renderEnroll(EnrollPageModel.STEP_START, notice = EnrollNotice.CODE_INVALID)
            return
        }
        // リンクとコードは使い捨てなので、画面に出している登録リンクの QR コードを消す
        Bukkit.getPlayer(target.playerUuid)?.let { QrDisplayApi.get(Bukkit.getServer())?.hide(it) }

        val options = PasskeyRepository.ensureUser(target.playerUuid, target.playerName, now).flatMapCredentials()
            .getOrElse {
                renderEnroll(EnrollPageModel.STEP_START, notice = EnrollNotice.UNAVAILABLE)
                return
            }
        Span.current().setAttribute(TelemetryAttributes.PLAYER_UUID, target.playerUuid.toString())
        renderEnroll(EnrollPageModel.STEP_CREATE, playerName = target.playerName, creationOptions = options)
    }

    /**
     * 作成されたpasskeyを検証して保存する
     *
     * @param params フォームのパラメータ
     */
    private suspend fun RoutingContext.handleFinish(params: Parameters) {
        val now = System.currentTimeMillis()
        val (target, _) = PasskeyService.register(
            responseJson = params[CREDENTIAL_FIELD].orEmpty(),
            nickname = params[NICKNAME_FIELD].orEmpty(),
            now = now,
        ).getOrElse { failure ->
            val notice = when (failure) {
                PasskeyFailure.ALREADY_REGISTERED -> EnrollNotice.ALREADY_REGISTERED
                PasskeyFailure.LIMIT_REACHED -> EnrollNotice.LIMIT_REACHED
                PasskeyFailure.UNAVAILABLE -> EnrollNotice.UNAVAILABLE
                else -> EnrollNotice.ENROLL_FAILED
            }
            renderEnroll(EnrollPageModel.STEP_START, notice = notice)
            return
        }
        Span.current().setAttribute(TelemetryAttributes.PLAYER_UUID, target.playerUuid.toString())
        renderEnroll(EnrollPageModel.STEP_DONE, playerName = target.playerName)
    }

    /**
     * リンクのトークン、またはプレイヤー名とコードを使い捨てで確認する
     *
     * @param params フォームのパラメータ
     * @param now 現在時刻（エポックミリ秒）
     * @return 登録するプレイヤー。無効な場合はnull
     */
    private suspend fun consumeTicket(params: Parameters, now: Long): Either<PasskeyError, EnrollmentTarget?> {
        val token = params[TOKEN_FIELD]?.takeIf(SessionSecrets::isWellFormedToken)
        if (token != null) {
            return PasskeyEnrollmentRepository.consumeByToken(SessionSecrets.sha256Hex(token), now)
        }
        val code = params[CODE_FIELD]?.let(HumanCode::normalize)
        val playerName = params[PLAYER_FIELD]?.trim()?.takeIf { it.isNotEmpty() }
        if (code == null || playerName == null) return null.right()
        return PasskeyEnrollmentRepository.consumeByCode(SessionSecrets.sha256Hex(code), playerName, now)
    }

    /**
     * プレイヤーの登録済みのpasskeyを読み、作成のオプションを作る
     */
    private suspend fun Either<PasskeyError, PasskeyUser>.flatMapCredentials(): Either<PasskeyError, JsonObject> =
        either {
            val user = bind()
            val existing = PasskeyRepository.listCredentials(user.playerUuid).bind()
            PasskeyService.creationOptions(user, existing)
        }

    /**
     * 登録画面を表示する
     *
     * @param step 現在の段階
     * @param playerName 登録するプレイヤーの名前
     * @param creationOptions passkeyを作るためのオプション
     * @param notice 画面に表示するお知らせ
     * @param status 応答のステータスコード
     */
    private suspend fun RoutingContext.renderEnroll(
        step: String,
        playerName: String? = null,
        creationOptions: JsonObject? = null,
        notice: EnrollNotice? = null,
        status: HttpStatusCode = HttpStatusCode.OK,
    ) {
        val oauthConfig = get<OAuthConfigData>()
        val model = EnrollPageModel(
            step = step,
            issuer = get<JWTConfigData>().issuer,
            logoUrl = oauthConfig.logoUrl,
            applicationName = oauthConfig.applicationName,
            playerName = playerName,
            creationOptions = creationOptions,
            notice = notice?.value,
        )
        call.respondText(AuthorizePageRenderer.render(model), ContentType.Text.Html, status)
    }
}
