package party.morino.mineauth.core.web.passkey

import arrow.core.Either
import arrow.core.right
import io.ktor.http.HttpHeaders
import io.ktor.server.application.ApplicationCall
import org.koin.core.component.KoinComponent
import org.koin.core.component.get
import party.morino.mineauth.core.file.data.MineAuthConfig
import party.morino.mineauth.core.model.passkey.ApprovalState
import party.morino.mineauth.core.model.passkey.PendingApproval
import party.morino.mineauth.core.repository.LoginApprovalRepository
import party.morino.mineauth.core.repository.PasskeyError
import party.morino.mineauth.core.web.ratelimit.RateLimiter
import party.morino.mineauth.core.web.router.auth.data.ApprovalView
import party.morino.mineauth.core.web.router.auth.oauth.AuthorizeRequestDigest
import party.morino.mineauth.core.web.router.auth.oauth.ValidatedAuthorizeRequest
import party.morino.mineauth.core.web.session.BrowserSessionCookie
import party.morino.mineauth.core.web.session.BrowserSessionService
import party.morino.mineauth.core.web.session.CookieRead
import party.morino.mineauth.core.web.session.SessionSecrets
import java.util.UUID

/**
 * ゲーム内で承認するログイン
 *
 * passkeyを使えない端末向けに、認可画面に表示したコードをプレイヤーがゲーム内で /ma approve <code> と入力してログインする。
 * 承認の結果は、コードを表示したブラウザ（HttpOnlyのCookie）と同じ認可リクエストでしか使えない。
 * コードを知っているだけの第三者は、承認されたログインを横取りできない
 *
 * 第三者が自分の画面のコードを入力させようとするフィッシングがありうるので、ゲーム内では
 * クライアント名と注意を表示し、確認を経てから承認する
 */
object LoginApprovalService : KoinComponent {
    // コードの有効期間
    private const val LIFETIME_MS = 10 * 60 * 1000L

    // Cookie名（httpsでは __Host- 接頭辞を付ける）
    private const val COOKIE_BASE = "mineauth_approval"

    // 認可リクエストの値を、CSRFトークンなどと別の値にするための用途
    private const val REQUEST_PURPOSE = "mineauth-approval-v1"

    // 1人のプレイヤーが1分間に入力できるコードの数（他人のコードを推測して承認し続けることを抑える）
    private const val APPROVE_ATTEMPTS_PER_MINUTE = 5

    private val approveAttempts = RateLimiter(APPROVE_ATTEMPTS_PER_MINUTE)

    // 設定は/mineauth reloadで置き換わるため、保持せず毎回取得する
    val enabled: Boolean
        get() = get<MineAuthConfig>().passkey.inGameApproval

    /**
     * 承認を待つログインを作り、このブラウザにCookieを付ける
     *
     * @param call リクエスト
     * @param request 検証済みの認可リクエスト
     * @return 画面に表示するコード
     */
    suspend fun start(call: ApplicationCall, request: ValidatedAuthorizeRequest): Either<PasskeyError, ApprovalView> {
        val now = System.currentTimeMillis()
        val code = HumanCode.generate()
        val handle = SessionSecrets.newToken()
        val expiresAt = now + LIFETIME_MS
        return LoginApprovalRepository.create(
            codeHash = SessionSecrets.sha256Hex(code),
            browserHash = SessionSecrets.sha256Hex(handle),
            requestHash = AuthorizeRequestDigest.of(REQUEST_PURPOSE, request),
            clientName = request.clientName,
            expiresAt = expiresAt,
            now = now,
        ).map {
            val secure = BrowserSessionService.isSecure()
            call.response.headers.append(
                HttpHeaders.SetCookie,
                BrowserSessionCookie.setCookie(cookieName(secure), handle, LIFETIME_MS / 1000, secure),
            )
            ApprovalView(HumanCode.display(code), expiresAt)
        }
    }

    /**
     * 承認されたログインを使う
     *
     * @param call リクエスト
     * @param request 検証済みの認可リクエスト
     * @param codeInput フォームで送り返されたコード
     * @return 承認の状態
     */
    suspend fun complete(
        call: ApplicationCall,
        request: ValidatedAuthorizeRequest,
        codeInput: String?,
    ): Either<PasskeyError, ApprovalState> {
        val code = codeInput?.let(HumanCode::normalize) ?: return ApprovalState.Invalid.right()
        val secure = BrowserSessionService.isSecure()
        val read = BrowserSessionCookie.read(call.request.headers.getAll(HttpHeaders.Cookie).orEmpty(), cookieName(secure))
        val handle = (read as? CookieRead.Present)?.handle ?: return ApprovalState.Invalid.right()
        return LoginApprovalRepository.consume(
            codeHash = SessionSecrets.sha256Hex(code),
            browserHash = SessionSecrets.sha256Hex(handle),
            requestHash = AuthorizeRequestDigest.of(REQUEST_PURPOSE, request),
            now = System.currentTimeMillis(),
        ).onRight { state ->
            // 使い終わったCookieは消す（承認待ちの間は、続けて確認できるよう残す）
            if (state is ApprovalState.Approved) {
                call.response.headers.append(HttpHeaders.SetCookie, BrowserSessionCookie.clearCookie(cookieName(secure), secure))
            }
        }
    }

    /**
     * ゲーム内で入力されたコードの、承認を待っているログインを取得する（承認はしない）
     *
     * @param playerUuid 入力したプレイヤー（入力の回数を数える）
     * @param codeInput 入力されたコード
     * @return 承認を待っているログイン。無効な場合や、入力が多すぎる場合はnull
     */
    suspend fun describe(playerUuid: UUID, codeInput: String): Either<PasskeyError, PendingApproval?> {
        val code = HumanCode.normalize(codeInput) ?: return null.right()
        if (approveAttempts.tryAcquire(playerUuid.toString()).isLeft()) return null.right()
        return LoginApprovalRepository.findPending(SessionSecrets.sha256Hex(code), System.currentTimeMillis())
    }

    /**
     * ゲーム内でログインを承認する
     *
     * @param playerUuid 承認するプレイヤー
     * @param playerName 承認するプレイヤーの名前
     * @param codeInput 入力されたコード
     * @return 承認したログインのクライアント名。無効な場合や、入力が多すぎる場合はnull
     */
    suspend fun approve(playerUuid: UUID, playerName: String, codeInput: String): Either<PasskeyError, String?> {
        val code = HumanCode.normalize(codeInput) ?: return null.right()
        // 確認を経ずに承認のコマンドを直接打っても、コードを推測し続けられないよう同じ制限で数える
        if (approveAttempts.tryAcquire(playerUuid.toString()).isLeft()) return null.right()
        return LoginApprovalRepository.approve(SessionSecrets.sha256Hex(code), playerUuid, playerName, System.currentTimeMillis())
    }

    private fun cookieName(secure: Boolean): String = if (secure) "__Host-$COOKIE_BASE" else COOKIE_BASE
}
