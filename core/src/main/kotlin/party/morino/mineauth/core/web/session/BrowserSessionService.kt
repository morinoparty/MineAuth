package party.morino.mineauth.core.web.session

import arrow.core.Either
import arrow.core.left
import io.ktor.http.HttpHeaders
import io.ktor.server.application.ApplicationCall
import kotlinx.coroutines.withTimeoutOrNull
import org.koin.core.component.KoinComponent
import org.koin.core.component.get
import party.morino.mineauth.core.MineAuth
import party.morino.mineauth.core.file.data.JWTConfigData
import party.morino.mineauth.core.file.data.MineAuthConfig
import party.morino.mineauth.core.model.session.BrowserSession
import party.morino.mineauth.core.model.session.RememberedAccount
import party.morino.mineauth.core.repository.BrowserSessionError
import party.morino.mineauth.core.repository.BrowserSessionRepository
import party.morino.mineauth.core.web.router.auth.oauth.AuthorizeRequestDigest
import party.morino.mineauth.core.web.router.auth.oauth.ValidatedAuthorizeRequest
import java.net.URI
import java.util.UUID

/**
 * ブラウザのログイン状態（アカウント選択）を扱うサービス
 *
 * Cookieの読み書き、データベースの操作、CSRFトークン、同一オリジンの確認をまとめ、ルーターからはこのサービスだけを使う。
 * 設定は /mineauth reload で置き換わるため、保持せず呼び出しのたびにKoinから取得する
 *
 * データベースが遅い・止まっている場合でもパスワードでのログインを止めないよう、
 * 全ての操作に時間の上限を設け、失敗した場合はログイン状態が無いものとして続ける
 */
object BrowserSessionService : KoinComponent {
    // データベースの操作を待つ上限（接続プールの待ち時間より十分短くする）
    private const val DATABASE_TIMEOUT_MS = 1_500L

    // CSRFトークンの用途とバージョン（形式を変える場合はこの値も変え、古いトークンを無効にする）
    private const val CSRF_PURPOSE = "mineauth-authorize-v1"

    // 1日のミリ秒
    private const val DAY_MS = 24L * 60 * 60 * 1000

    /**
     * Cookieから解決したログイン状態
     *
     * @property session ログイン状態
     * @property handleHash Cookieのハンドルの SHA-256（ハンドルの交換で元の値として使う）
     */
    data class ResolvedSession(val session: BrowserSession, val handleHash: String)

    /**
     * Cookieからログイン状態を探した結果
     *
     * @property resolved 見つかったログイン状態。無い場合はnull
     * @property unknownHandle 形式は正しいがデータベースに無いハンドルを提示された場合true（流量制限の失敗として数える）
     */
    data class SessionLookup(val resolved: ResolvedSession?, val unknownHandle: Boolean = false)

    /**
     * アカウント選択が有効かどうか
     */
    val enabled: Boolean
        get() = get<MineAuthConfig>().session.enabled

    /**
     * リクエストのCookieからログイン状態を取得する
     *
     * 形式の不正なCookieや、データベースに無いハンドルのCookieは消す。データベースの障害では消さない
     *
     * @param call リクエスト
     * @return 探した結果
     */
    suspend fun resolve(call: ApplicationCall): SessionLookup {
        if (!enabled) return SessionLookup(null)
        val name = cookieName()
        val handle = when (val read = BrowserSessionCookie.read(call.request.headers.getAll(HttpHeaders.Cookie).orEmpty(), name)) {
            CookieRead.Absent -> return SessionLookup(null)
            CookieRead.Malformed -> {
                clearCookie(call)
                return SessionLookup(null)
            }
            is CookieRead.Present -> read.handle
        }
        val handleHash = SessionSecrets.sha256Hex(handle)
        return when (val found = withDatabase { BrowserSessionRepository.findSession(handleHash, now()) }) {
            is Either.Left -> {
                warn("look up the browser session", found.value)
                SessionLookup(null)
            }
            is Either.Right -> {
                val session = found.value
                if (session == null) {
                    // 期限切れや削除済みのハンドルは、次回から送られないように消す
                    clearCookie(call)
                    SessionLookup(null, unknownHandle = true)
                } else {
                    SessionLookup(ResolvedSession(session, handleHash))
                }
            }
        }
    }

    /**
     * ブラウザに記憶した有効なアカウントを取得する
     * データベースの障害では空にし、パスワードのフォームを表示させる
     *
     * @param resolved ログイン状態
     * @return 有効なアカウント
     */
    suspend fun accounts(resolved: ResolvedSession): List<RememberedAccount> =
        withDatabase { BrowserSessionRepository.listAccounts(resolved.session.id) }
            .onLeft { warn("list remembered accounts", it) }
            .getOrNull()
            .orEmpty()

    /**
     * スロットIDから記憶したアカウントを取得する
     *
     * @param resolved ログイン状態
     * @param slotId フォームで送られたスロットID
     * @return 有効なアカウント（見つからない場合はnull）、またはデータベースのエラー
     */
    suspend fun findAccount(resolved: ResolvedSession, slotId: String): Either<BrowserSessionError, RememberedAccount?> {
        // 形式の違う値はデータベースに問い合わせない
        if (!SessionSecrets.isWellFormedToken(slotId)) return Either.Right(null)
        return withDatabase { BrowserSessionRepository.findAccount(resolved.session.id, slotId) }
            .onLeft { warn("look up a remembered account", it) }
    }

    /**
     * アカウントが選択されたことを記録する（失敗しても認可は続ける）
     *
     * @param account 選択されたアカウント
     */
    suspend fun touch(account: RememberedAccount) {
        withDatabase { BrowserSessionRepository.touch(account.slotId, now()) }
            .onLeft { warn("record the use of a remembered account", it) }
    }

    /**
     * 認証に成功したアカウントをブラウザに記憶し、新しいハンドルのCookieを設定する
     * 記憶に失敗してもログイン自体は成功させる（警告だけを出す）
     *
     * @param call リクエスト
     * @param existing 追加先のログイン状態（CSRFトークンで同じ画面からの送信と確認できた場合だけ渡す）
     * @param playerUuid プレイヤーのUUID
     * @param playerName プレイヤー名
     * @param authTime 認証した時刻（エポックミリ秒）
     * @param amr 認証方法（RFC 8176）
     */
    suspend fun remember(
        call: ApplicationCall,
        existing: ResolvedSession?,
        playerUuid: UUID,
        playerName: String,
        authTime: Long,
        amr: List<String>,
    ) {
        val config = get<MineAuthConfig>().session
        val now = now()
        val handle = SessionSecrets.newToken()
        val expiresAt = now + config.absoluteLifetimeDays * DAY_MS
        val account = RememberedAccount(slotId = "", playerUuid = playerUuid, displayName = playerName, authTime = authTime, amr = amr)
        withDatabase {
            BrowserSessionRepository.remember(
                existing = existing?.let { it.session to it.handleHash },
                newHandleHash = SessionSecrets.sha256Hex(handle),
                expiresAt = expiresAt,
                account = account,
                maxAccounts = config.maxAccountsPerBrowser,
                now = now,
            )
        }.onLeft { warn("remember the signed-in account", it) }
            .onRight { session ->
                val maxAgeSeconds = (session.expiresAt - now) / 1000
                call.response.headers.append(
                    HttpHeaders.SetCookie,
                    BrowserSessionCookie.setCookie(cookieName(), handle, maxAgeSeconds, isSecure()),
                )
            }
    }

    /**
     * ブラウザに記憶したアカウントを1つ外す
     * アカウントが残らない場合はログイン状態ごと削除し、Cookieも消す
     *
     * @param call リクエスト
     * @param resolved ログイン状態
     * @param slotId スロットID（nullの場合はplayerUuidで探す）
     * @param playerUuid プレイヤーのUUID
     * @return 外せた場合はtrue
     */
    suspend fun forget(call: ApplicationCall, resolved: ResolvedSession, slotId: String?, playerUuid: UUID?): Boolean =
        withDatabase { BrowserSessionRepository.revokeAccount(resolved.session.id, slotId, playerUuid, now()) }
            .onLeft { warn("forget a remembered account", it) }
            .onRight { sessionDeleted -> if (sessionDeleted) clearCookie(call) }
            .isRight()

    /**
     * 認可画面に埋め込むCSRFトークンを作る
     *
     * ログイン状態ごとの鍵で、issuerと認可リクエストの値に署名する。
     * フォームの hidden フィールドから prompt=login や max_age を消して送り直すと一致しなくなるので、
     * 再認証の要求を利用者の手元で外せない
     *
     * @param resolved ログイン状態
     * @param request 検証済みの認可リクエスト
     */
    fun csrfToken(resolved: ResolvedSession, request: ValidatedAuthorizeRequest): String =
        SessionSecrets.hmac(resolved.session.csrfSecret, csrfMessage(request))

    /**
     * 送られたCSRFトークンを確認する
     *
     * @param resolved ログイン状態
     * @param request 検証済みの認可リクエスト
     * @param token フォームで送られたトークン
     * @return 一致した場合true
     */
    fun verifyCsrf(resolved: ResolvedSession, request: ValidatedAuthorizeRequest, token: String?): Boolean =
        token != null && SessionSecrets.constantTimeEquals(csrfToken(resolved, request), token)

    /**
     * 送信が認可画面と同じオリジンから来たかを確認する
     *
     * @param call リクエスト
     */
    fun isSameOrigin(call: ApplicationCall): Boolean {
        val headers = call.request.headers
        return SameOriginCheck.isSameOrigin(
            expectedOrigin = SameOriginCheck.originOf(get<MineAuthConfig>().server.baseUrl),
            secFetchSite = headers["Sec-Fetch-Site"],
            origin = headers[HttpHeaders.Origin],
            referer = headers[HttpHeaders.Referrer],
        )
    }

    /**
     * セッションのCookieを消す
     *
     * @param call リクエスト
     */
    fun clearCookie(call: ApplicationCall) {
        call.response.headers.append(HttpHeaders.SetCookie, BrowserSessionCookie.clearCookie(cookieName(), isSecure()))
    }

    /**
     * CSRFトークンで署名する値を組み立てる
     */
    private fun csrfMessage(request: ValidatedAuthorizeRequest): String =
        AuthorizeRequestDigest.canonical(CSRF_PURPOSE, request)

    // httpsのbaseUrlでだけSecure属性と__Host-接頭辞を付ける
    internal fun isSecure(): Boolean = try {
        URI(get<MineAuthConfig>().server.baseUrl).scheme.equals("https", ignoreCase = true)
    } catch (e: java.net.URISyntaxException) {
        false
    }

    private fun cookieName(): String = BrowserSessionCookie.nameOf(get<MineAuthConfig>().session, isSecure())

    private fun now(): Long = System.currentTimeMillis()

    /**
     * データベースの操作に時間の上限を設ける
     */
    private suspend fun <T> withDatabase(block: suspend () -> Either<BrowserSessionError, T>): Either<BrowserSessionError, T> =
        withTimeoutOrNull(DATABASE_TIMEOUT_MS) { block() }
            ?: BrowserSessionError.DatabaseError("Timed out after $DATABASE_TIMEOUT_MS ms").left()

    /**
     * 記憶に関する失敗を警告として出す（ログイン自体は続けるので、気付けるようにする）
     * Cookieのハンドルやプレイヤーの情報は出力しない
     */
    private fun warn(action: String, error: BrowserSessionError) {
        val message = when (error) {
            is BrowserSessionError.DatabaseError -> error.message
        }
        get<MineAuth>().logger.warning("Failed to $action: $message")
    }
}
