package party.morino.mineauth.core.web.router.auth.oauth

import arrow.core.getOrElse
import io.ktor.http.*
import io.ktor.server.application.install
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import io.opentelemetry.api.trace.Span
import java.security.SecureRandom
import org.koin.core.component.KoinComponent
import org.koin.core.component.get
import party.morino.mineauth.core.MineAuth
import party.morino.mineauth.core.file.data.JWTConfigData
import party.morino.mineauth.core.file.data.MineAuthConfig
import party.morino.mineauth.core.file.data.OAuthConfigData
import party.morino.mineauth.core.file.data.SessionConfig
import party.morino.mineauth.core.model.passkey.ApprovalState
import party.morino.mineauth.core.model.session.RememberedAccount
import party.morino.mineauth.core.web.passkey.HumanCode
import party.morino.mineauth.core.web.passkey.LoginApprovalService
import party.morino.mineauth.core.web.passkey.PasskeyFailure
import party.morino.mineauth.core.web.passkey.PasskeyService
import party.morino.mineauth.core.web.router.auth.data.ApprovalView
import party.morino.mineauth.core.web.components.auth.UserInfoResponse
import party.morino.mineauth.core.web.page.AuthorizePageRenderer
import party.morino.mineauth.core.web.ratelimit.OAuthRateLimits
import party.morino.mineauth.core.web.ratelimit.clientIpOf
import party.morino.mineauth.core.web.ratelimit.markRateLimited
import party.morino.mineauth.core.web.router.auth.data.AuthorizePageModel
import party.morino.mineauth.core.web.router.auth.data.AuthorizedData
import party.morino.mineauth.core.web.router.auth.data.RememberedAccountView
import party.morino.mineauth.core.web.router.auth.oauth.AuthorizationRequestValidator.validateAuthorizationRequest
import party.morino.mineauth.core.web.router.auth.oauth.OAuthRouter.authorizedData
import party.morino.mineauth.core.web.router.auth.oauth.OAuthValidation.buildErrorRedirectUri
import party.morino.mineauth.core.web.router.auth.oauth.OAuthValidation.buildSuccessRedirectUri
import party.morino.mineauth.core.web.session.BrowserSessionService
import party.morino.mineauth.core.web.session.BrowserSessionService.ResolvedSession
import party.morino.mineauth.core.web.telemetry.TelemetryAttributes
import party.morino.mineauth.core.web.telemetry.withSpan

/**
 * OAuth2.0の認可エンドポイントを提供するルーター
 * 認可コードフローを実装しています
 */
object AuthorizeRouter : KoinComponent {
    // RFC 6749 Section 10.10: 認可コード生成に暗号学的に安全な乱数を使用
    private val secureRandom = SecureRandom()
    private const val CODE_LENGTH = 32
    private val CODE_CHARS = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789".toCharArray()

    // RFC 8176: ゲーム内の承認は、ブラウザとゲームという別の経路を使う認証（multiple-channel authentication）
    private val APPROVAL_AMR = listOf("mca")

    // passkeyのチャレンジを、表示した認可リクエストに結び付けるための用途
    private const val PASSKEY_PURPOSE = "mineauth-passkey-v1"

    // チェックボックスが選ばれたときの値（HTMLのcheckboxの既定値）
    private const val REMEMBER_ON = "on"

    /**
     * 認可エンドポイントのルーティングを設定
     * GET /authorize: 認可リクエストを検証して認可画面を表示
     * POST /authorize: フォーム形式の認可リクエスト、passkeyでのログイン、ゲーム内承認、記憶したアカウントの選択・削除を処理
     */
    fun Route.authorizeRouter() {
        route("/authorize") {
            // RFC 9700 Section 4.16: GET・POST・エラー応答の全てをクリックジャッキングから守る
            install(AuthorizeSecurityHeaders)

            get {
                handleAuthorizationRequest(call.parameters)
            }

            post {
                val formParameters = call.receiveParameters()
                // OIDC Core 1.0 Section 3.1.2.1: POSTの認可リクエストにも対応する
                // 同梱のフロントエンドやカスタムテンプレートのフォームも同じURLへ送信するので、フォームの値で区別する
                when (val post = AuthorizePost.classify(formParameters)) {
                    AuthorizePost.PasswordLogin -> handlePasswordLogin(formParameters)
                    AuthorizePost.PasskeyLogin -> handlePasskeyLogin(formParameters)
                    AuthorizePost.ApprovalStart -> handleApprovalStart(formParameters)
                    AuthorizePost.ApprovalComplete -> handleApprovalComplete(formParameters)
                    AuthorizePost.SelectAccount -> handleSelectAccount(formParameters)
                    AuthorizePost.ForgetAccount -> handleForgetAccount(formParameters)
                    AuthorizePost.AuthorizationRequest -> handleAuthorizationRequest(formParameters)
                    is AuthorizePost.Invalid -> handleInvalidPost(formParameters, post.description)
                }
            }
        }
    }

    /**
     * 認可リクエストを検証して認可画面を表示する
     *
     * @param params クエリまたはフォームのパラメータ
     */
    private suspend fun RoutingContext.handleAuthorizationRequest(params: Parameters) {
        recordRequestAttributes(params)
        val request = validateAuthorizationRequest(params).getOrElse { error ->
            respondAuthorizeError(error, params)
            return
        }

        // このブラウザに記憶したアカウントがあれば、アカウント選択を表示する
        val resolved = BrowserSessionService.resolve(call).resolved
        renderPage(request, resolved)
    }

    /**
     * 認可画面を表示する
     *
     * @param request 検証済みの認可リクエスト
     * @param resolved このブラウザのログイン状態。無い場合はnull
     * @param notice 画面に表示するお知らせ
     * @param status 応答のステータスコード
     * @param approval ゲーム内で承認を待っているログインのコード
     */
    private suspend fun RoutingContext.renderPage(
        request: ValidatedAuthorizeRequest,
        resolved: ResolvedSession?,
        notice: AuthorizeNotice? = null,
        status: HttpStatusCode = HttpStatusCode.OK,
        approval: ApprovalView? = null,
    ) {
        // 設定は/mineauth reloadで置き換わるため、保持せずリクエストごとに取得する
        val oauthConfig = get<OAuthConfigData>()
        val config = get<MineAuthConfig>()
        val now = System.currentTimeMillis()
        val accounts = resolved?.let { BrowserSessionService.accounts(it) }.orEmpty()
        val model = AuthorizePageModel(
            clientId = request.clientId,
            clientName = request.clientName,
            redirectUri = request.redirectUri,
            responseType = "code",
            state = request.state,
            // 認可されるスコープだけを利用者に見せる（フォームに戻ってきた値は送信時に再度解決する）
            scope = request.scope,
            scopeList = request.grantedScopes.map { it.value },
            // Discoveryやトークンのissと同じ、正規化済みのissuerを表示する
            issuer = get<JWTConfigData>().issuer,
            codeChallenge = request.codeChallenge,
            codeChallengeMethod = request.codeChallengeMethod,
            logoUrl = oauthConfig.logoUrl,
            applicationName = oauthConfig.applicationName,
            // nonceが存在する場合のみJSONに含まれる（OIDC対応）
            nonce = request.nonce,
            accounts = accounts.takeIf { it.isNotEmpty() }?.map { it.toView(request, config, now) },
            // 記憶したアカウントがある場合だけ、選択・削除のフォームに使うCSRFトークンを埋め込む
            csrfToken = resolved?.takeIf { accounts.isNotEmpty() }?.let { BrowserSessionService.csrfToken(it, request) },
            loginHint = request.loginHint,
            notice = notice?.value,
            prompt = request.prompts.takeIf { it.isNotEmpty() }?.joinToString(" "),
            maxAge = request.maxAge,
            rememberAvailable = config.session.enabled.takeIf { it },
            rememberDefault = config.session.rememberByDefault.takeIf { config.session.enabled },
            // 画面を表示するたびに新しいチャレンジを発行し、この認可リクエストに結び付ける
            passkeyOptions = PasskeyService.requestOptions(AuthorizeRequestDigest.of(PASSKEY_PURPOSE, request)),
            approvalAvailable = LoginApprovalService.enabled.takeIf { it },
            approval = approval,
        )

        // ビューモデルを埋め込んだReactの認可画面を返す
        call.respondText(AuthorizePageRenderer.render(model), ContentType.Text.Html, status)
    }

    /**
     * 記憶したアカウントを画面に表示する形へ変換する
     *
     * @param request 検証済みの認可リクエスト
     * @param config 現在の設定
     * @param now 現在時刻（エポックミリ秒）
     */
    private fun RememberedAccount.toView(request: ValidatedAuthorizeRequest, config: MineAuthConfig, now: Long) =
        RememberedAccountView(
            slot = slotId,
            name = displayName,
            pictureUrl = if (config.session.avatarMode == SessionConfig.AVATAR_MODE_EXTERNAL) {
                UserInfoResponse.generatePicture(config.server.pictureFormat, playerUuid.toString(), displayName)
            } else {
                null
            },
            reauthRequired = !request.acceptsAuthTime(authTime, now),
            // login_hintは名前かUUIDで指定される。一致したアカウントを目立たせるだけで、他のアカウントは隠さない
            preselected = request.loginHint?.let {
                it.equals(displayName, ignoreCase = true) || it.equals(playerUuid.toString(), ignoreCase = true)
            } ?: false,
        )

    /**
     * 組み合わせの不正な送信を拒否する
     * redirect_uriを検証してから、その宛先へinvalid_requestを返す
     *
     * @param params フォームのパラメータ
     * @param description エラーの説明
     */
    private suspend fun RoutingContext.handleInvalidPost(params: Parameters, description: String) {
        recordRequestAttributes(params)
        val request = validateAuthorizationRequest(params).getOrElse { error ->
            respondAuthorizeError(error, params)
            return
        }
        call.respondRedirect(
            buildErrorRedirectUri(request.redirectUri, OAuthErrorCode.INVALID_REQUEST.code, description, request.state)
        )
    }

    /**
     * 記憶したアカウントを選んで認可する（passkeyを使わない）
     *
     * フォームが送るのはスロットIDだけで、プレイヤーはCookieのログイン状態からデータベースで引く。
     * 他のサイトから送らせることができないよう、同一オリジンとCSRFトークンの両方を確認する。
     * 同意画面で選んだことが同意になるので、画面を出さずに認可コードを発行することはない
     *
     * @param params フォームのパラメータ
     */
    private suspend fun RoutingContext.handleSelectAccount(params: Parameters) {
        recordRequestAttributes(params)
        val request = validateAuthorizationRequest(params).getOrElse { error ->
            respondAuthorizeError(error, params)
            return
        }
        val resolved = checkSessionAction(request, params) ?: return
        val slotId = params[AuthorizePost.ACCOUNT_FIELD].orEmpty()

        val account = BrowserSessionService.findAccount(resolved, slotId).getOrElse {
            // データベースの障害は利用者の誤りではないので、流量制限の失敗として数えない
            renderPage(request, resolved, AuthorizeNotice.SESSION_EXPIRED)
            return
        }
        if (account == null) {
            // 失効したアカウントや、他のブラウザのスロットIDが送られた
            get<OAuthRateLimits>().recordSessionFailure(get<OAuthRateLimits>().clientIpOf(call))
            renderPage(request, resolved, AuthorizeNotice.SESSION_EXPIRED)
            return
        }

        // OIDC Core 1.0 Section 3.1.2.1: prompt=login と max_age はログインし直しを求める
        if (!request.acceptsAuthTime(account.authTime, System.currentTimeMillis())) {
            renderPage(request.copy(loginHint = account.displayName), resolved, AuthorizeNotice.REAUTH_REQUIRED)
            return
        }

        Span.current().setAttribute(TelemetryAttributes.AUTH_RESULT, "remembered_account")
        BrowserSessionService.touch(account)
        issueAuthorizationCode(
            request = request,
            uniqueId = account.playerUuid,
            playerName = account.displayName,
            // ID Tokenのauth_timeは、passkeyなどで認証した時刻のまま
            authTime = account.authTime,
            amr = account.amr,
        )
    }

    /**
     * 記憶したアカウントをこのブラウザから外し、認可画面を表示し直す
     *
     * @param params フォームのパラメータ
     */
    private suspend fun RoutingContext.handleForgetAccount(params: Parameters) {
        recordRequestAttributes(params)
        val request = validateAuthorizationRequest(params).getOrElse { error ->
            respondAuthorizeError(error, params)
            return
        }
        val resolved = checkSessionAction(request, params) ?: return
        val slotId = params[AuthorizePost.ACCOUNT_FIELD]?.takeIf { it.isNotEmpty() }
        if (slotId == null) {
            renderPage(request, resolved)
            return
        }
        BrowserSessionService.forget(call, resolved, slotId, null)
        // 残ったアカウントで表示し直す（ログイン状態ごと削除された場合は、アカウントが無いのでpasskeyでのログインになる）
        renderPage(request, resolved, AuthorizeNotice.ACCOUNT_REMOVED)
    }

    /**
     * 記憶したアカウントの選択・削除に共通する確認を行う
     *
     * 1. アカウント選択が有効であること
     * 2. 同一オリジンからの送信であること（数えない。他のサイトから利用者のIPをブロックさせないため）
     * 3. 流量制限
     * 4. Cookieのログイン状態があること（データベースに無いハンドルは失敗として数える）
     * 5. CSRFトークンが一致すること（数えない）
     *
     * 確認に失敗した場合は応答を返し、nullを返す
     *
     * @param request 検証済みの認可リクエスト
     * @param params フォームのパラメータ
     * @return ログイン状態。確認に失敗した場合はnull
     */
    private suspend fun RoutingContext.checkSessionAction(
        request: ValidatedAuthorizeRequest,
        params: Parameters,
    ): ResolvedSession? {
        if (!BrowserSessionService.enabled) {
            renderPage(request, null)
            return null
        }
        if (!BrowserSessionService.isSameOrigin(call)) {
            renderPage(request, null, AuthorizeNotice.CSRF_FAILED, HttpStatusCode.Forbidden)
            return null
        }

        // 設定は/mineauth reloadで置き換わるため、保持せずリクエストごとに取得する
        val rateLimits = get<OAuthRateLimits>()
        val clientIp = rateLimits.clientIpOf(call)
        rateLimits.acquireSessionAction(clientIp).onLeft { limited ->
            call.markRateLimited(limited)
            // RFC 6749 Section 4.1.2.1: この状態は検証済みのredirect_uriへのリダイレクトで通知する
            call.respondRedirect(
                buildErrorRedirectUri(
                    request.redirectUri,
                    OAuthErrorCode.TEMPORARILY_UNAVAILABLE.code,
                    "Too many requests. Retry after ${limited.retryAfterSeconds} seconds",
                    request.state,
                )
            )
            return null
        }

        val lookup = BrowserSessionService.resolve(call)
        val resolved = lookup.resolved
        if (resolved == null) {
            if (lookup.unknownHandle) rateLimits.recordSessionFailure(clientIp)
            renderPage(request, null, AuthorizeNotice.SESSION_EXPIRED)
            return null
        }
        if (!BrowserSessionService.verifyCsrf(resolved, request, params[AuthorizePost.CSRF_FIELD])) {
            renderPage(request, resolved, AuthorizeNotice.CSRF_FAILED, HttpStatusCode.Forbidden)
            return null
        }
        return resolved
    }

    /**
     * パスワードでのログインの送信に、廃止したことを案内する
     * パスワードを廃止する前の認可画面（カスタムテンプレート）から送られる。認証はせず、RPへも戻さない
     *
     * @param params フォームのパラメータ
     */
    private suspend fun RoutingContext.handlePasswordLogin(params: Parameters) {
        recordRequestAttributes(params)
        val request = validateAuthorizationRequest(params).getOrElse { error ->
            respondAuthorizeError(error, params)
            return
        }
        Span.current().setAttribute(TelemetryAttributes.AUTH_RESULT, "password_disabled")
        renderPage(request, BrowserSessionService.resolve(call).resolved, AuthorizeNotice.PASSWORD_DISABLED)
    }

    /**
     * passkeyでのログインを検証し、認可コードを発行する
     *
     * チャレンジは表示した認可リクエストに結び付けてあるので、フォームの値を書き換えて別の認可に使うことはできない。
     * オリジンはブラウザが署名対象に含めるので、他のサイトに表示させたチャレンジでもログインできない
     *
     * @param params フォームのパラメータ
     */
    private suspend fun RoutingContext.handlePasskeyLogin(params: Parameters) {
        recordRequestAttributes(params)
        val request = validateAuthorizationRequest(params).getOrElse { error ->
            respondAuthorizeError(error, params)
            return
        }
        if (!acquireLoginAttempt(request)) return

        val credential = params[AuthorizePost.CREDENTIAL_FIELD].orEmpty()
        val now = System.currentTimeMillis()
        val assertion = withSpan("oauth.user.authenticate") { span ->
            PasskeyService.authenticate(credential, AuthorizeRequestDigest.of(PASSKEY_PURPOSE, request), now).also { result ->
                span.setAttribute(TelemetryAttributes.AUTH_RESULT, result.fold({ "passkey_${it.name.lowercase()}" }, { "passkey" }))
            }
        }.getOrElse { failure ->
            val notice = if (failure == PasskeyFailure.UNAVAILABLE) AuthorizeNotice.UNAVAILABLE else AuthorizeNotice.PASSKEY_FAILED
            renderPage(request, BrowserSessionService.resolve(call).resolved, notice)
            return
        }

        completeLogin(request, params, assertion.playerUuid, assertion.playerName, now, assertion.amr)
    }

    /**
     * ゲーム内で承認するログインを始め、コードを表示する
     *
     * @param params フォームのパラメータ
     */
    private suspend fun RoutingContext.handleApprovalStart(params: Parameters) {
        recordRequestAttributes(params)
        val request = validateAuthorizationRequest(params).getOrElse { error ->
            respondAuthorizeError(error, params)
            return
        }
        val resolved = BrowserSessionService.resolve(call).resolved
        // 無効な場合や他のサイトからの送信では、コードを発行しない
        if (!LoginApprovalService.enabled) {
            renderPage(request, resolved)
            return
        }
        if (!BrowserSessionService.isSameOrigin(call)) {
            renderPage(request, resolved, AuthorizeNotice.CSRF_FAILED, HttpStatusCode.Forbidden)
            return
        }
        if (!acquireLoginAttempt(request)) return

        val approval = LoginApprovalService.start(call, request).getOrElse {
            renderPage(request, resolved, AuthorizeNotice.UNAVAILABLE)
            return
        }
        renderPage(request, resolved, approval = approval)
    }

    /**
     * ゲーム内で承認されたログインを使い、認可コードを発行する
     *
     * @param params フォームのパラメータ
     */
    private suspend fun RoutingContext.handleApprovalComplete(params: Parameters) {
        recordRequestAttributes(params)
        val request = validateAuthorizationRequest(params).getOrElse { error ->
            respondAuthorizeError(error, params)
            return
        }
        val resolved = BrowserSessionService.resolve(call).resolved
        if (!LoginApprovalService.enabled) {
            renderPage(request, resolved)
            return
        }
        if (!BrowserSessionService.isSameOrigin(call)) {
            renderPage(request, resolved, AuthorizeNotice.CSRF_FAILED, HttpStatusCode.Forbidden)
            return
        }

        val codeInput = params[AuthorizePost.APPROVAL_CODE_FIELD]
        val state = LoginApprovalService.complete(call, request, codeInput).getOrElse {
            renderPage(request, resolved, AuthorizeNotice.UNAVAILABLE)
            return
        }
        when (state) {
            ApprovalState.Invalid -> renderPage(request, resolved, AuthorizeNotice.APPROVAL_EXPIRED)
            // 承認を待っている間は、同じコードを表示し続ける
            is ApprovalState.Pending -> renderPage(
                request,
                resolved,
                AuthorizeNotice.APPROVAL_PENDING,
                approval = codeInput?.let(HumanCode::normalize)?.let { ApprovalView(HumanCode.display(it), state.expiresAt) },
            )
            is ApprovalState.Approved -> {
                Span.current().setAttribute(TelemetryAttributes.AUTH_RESULT, "in_game_approval")
                completeLogin(request, params, state.playerUuid, state.playerName, System.currentTimeMillis(), APPROVAL_AMR)
            }
        }
    }

    /**
     * ログインの試行を数える
     * 制限中の場合は、検証済みのredirect_uriへ temporarily_unavailable を返してfalseを返す
     *
     * @param request 検証済みの認可リクエスト
     * @return 続けてよい場合true
     */
    private suspend fun RoutingContext.acquireLoginAttempt(request: ValidatedAuthorizeRequest): Boolean {
        // 設定は/mineauth reloadで置き換わるため、保持せずリクエストごとに取得する
        val rateLimits = get<OAuthRateLimits>()
        rateLimits.acquireLoginAttempt(rateLimits.clientIpOf(call)).onLeft { limited ->
            call.markRateLimited(limited)
            // RFC 6749 Section 4.1.2.1: この状態は検証済みのredirect_uriへのリダイレクトで通知する
            // ブラウザはRetry-Afterをクライアントへ渡さないので、待ち時間は説明文にも含める
            call.respondRedirect(
                buildErrorRedirectUri(
                    request.redirectUri,
                    OAuthErrorCode.TEMPORARILY_UNAVAILABLE.code,
                    "Too many login attempts. Retry after ${limited.retryAfterSeconds} seconds",
                    request.state,
                )
            )
            return false
        }
        return true
    }

    /**
     * 認証できたプレイヤーを必要に応じてブラウザに記憶し、認可コードを発行する
     *
     * @param request 検証済みの認可リクエスト
     * @param params フォームのパラメータ
     * @param playerUuid 認証したプレイヤー
     * @param playerName プレイヤー名
     * @param authTime 認証した時刻（エポックミリ秒）
     * @param amr 認証方法（RFC 8176）
     */
    private suspend fun RoutingContext.completeLogin(
        request: ValidatedAuthorizeRequest,
        params: Parameters,
        playerUuid: java.util.UUID,
        playerName: String,
        authTime: Long,
        amr: List<String>,
    ) {
        if (shouldRemember(params)) {
            // 既存のログイン状態に追加するのは、同じ画面から送られたと確認できた場合だけにする
            // （第三者が仕込んだログイン状態に、本人のアカウントを追加させないため）
            val existing = BrowserSessionService.resolve(call).resolved?.takeIf {
                BrowserSessionService.verifyCsrf(it, request, params[AuthorizePost.CSRF_FIELD])
            }
            BrowserSessionService.remember(call, existing, playerUuid, playerName, authTime, amr)
        }
        issueAuthorizationCode(request, playerUuid, playerName, authTime, amr)
    }

    /**
     * ログインを記憶するかを判定する
     *
     * 次の全てを満たす場合だけ記憶する
     * - アカウント選択が有効
     * - 「このブラウザでログインしたままにする」が選ばれている
     * - 同一オリジンからの送信（他のサイトから第三者のアカウントを記憶させないため）
     *
     * @param params フォームのパラメータ
     */
    private fun RoutingContext.shouldRemember(params: Parameters): Boolean =
        BrowserSessionService.enabled &&
            params[AuthorizePost.REMEMBER_FIELD] == REMEMBER_ON &&
            BrowserSessionService.isSameOrigin(call)

    /**
     * 認可コードを発行して、redirect_uriへリダイレクトする
     *
     * @param request 検証済みの認可リクエスト
     * @param uniqueId プレイヤーのUUID
     * @param playerName プレイヤー名
     * @param authTime 認証した時刻（エポックミリ秒）
     * @param amr 認証方法（RFC 8176）
     */
    private suspend fun RoutingContext.issueAuthorizationCode(
        request: ValidatedAuthorizeRequest,
        uniqueId: java.util.UUID,
        playerName: String,
        authTime: Long,
        amr: List<String>,
    ) {
        // テレメトリ: 認証成功したプレイヤーUUIDを記録する
        Span.current().setAttribute(TelemetryAttributes.PLAYER_UUID, uniqueId.toString())

        // RFC 6749 Section 10.10: 暗号学的に安全な乱数で認可コードを生成
        val code = String(CharArray(CODE_LENGTH) { CODE_CHARS[secureRandom.nextInt(CODE_CHARS.size)] })
        authorizedData[code] = AuthorizedData(
            clientId = request.clientId,
            redirectUri = request.redirectUri,
            // RFC 6749 Section 5.1: 要求と異なる場合があるので、付与したスコープを保存してトークンレスポンスで返す
            scope = request.scope,
            state = request.state,
            codeChallenge = request.codeChallenge,
            codeChallengeMethod = request.codeChallengeMethod,
            uniqueId = uniqueId,
            nonce = request.nonce,
            authTime = authTime,
            // 有効期限は認証時刻ではなく発行時刻から数える（記憶したアカウントの認証時刻は過去になる）
            codeIssuedAt = System.currentTimeMillis(),
            amr = amr,
            playerName = playerName,
            // この認可から発行される全トークンを束ねるID（リプレイや失効の際にまとめて失効させる単位）
            grantId = java.util.UUID.randomUUID().toString(),
        )

        // 認可コードをリダイレクトURIに付加してリダイレクト
        call.respondRedirect(buildSuccessRedirectUri(request.redirectUri, code, request.state))
    }

    /**
     * テレメトリ: サーバースパンにクライアントID・スコープを記録する（passkeyの値やコードは記録しない）
     *
     * @param params リクエストのパラメータ
     */
    private fun recordRequestAttributes(params: Parameters) {
        params["client_id"]?.let { Span.current().setAttribute(TelemetryAttributes.CLIENT_ID, it) }
        params["scope"]?.let { Span.current().setAttribute(TelemetryAttributes.OAUTH_SCOPE, it) }
    }

    /**
     * 認可リクエストの検証エラーを応答する
     * ShowErrorはリダイレクトせずに400で返し、RedirectWithErrorは検証済みのredirect_uriへ通知する
     *
     * @param error 検証エラー
     * @param params ログに残すリクエストのパラメータ
     */
    private suspend fun RoutingContext.respondAuthorizeError(error: AuthorizeError, params: Parameters) {
        val logger = get<MineAuth>().logger
        // リクエスト由来の値に改行などを含めてログを偽装されないよう、無害化してから出力する
        val clientId = sanitizeErrorDescription(params["client_id"])
        when (error) {
            is AuthorizeError.ShowError -> {
                val redirectUri = sanitizeErrorDescription(params["redirect_uri"])
                logger.warning("Authorize error: ${error.message} - client_id=$clientId, redirect_uri=$redirectUri")
                call.respond(HttpStatusCode.BadRequest, error.message)
            }
            is AuthorizeError.RedirectWithError -> {
                val description = sanitizeErrorDescription(error.description)
                logger.warning("Authorize error: ${error.code.code} - $description - client_id=$clientId")
                call.respondRedirect(buildErrorRedirectUri(error.redirectUri, error.code.code, error.description, error.state))
            }
        }
    }
}
