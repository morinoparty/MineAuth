package party.morino.mineauth.core.web.router.auth.oauth

/**
 * 検証を通過した認可リクエスト
 * 認可画面の表示とログインの処理は、生のパラメータではなくこの値だけを使う
 *
 * @property clientId 登録済みのクライアントID
 * @property clientName 認可画面に表示するクライアント名
 * @property redirectUri 登録情報と照合済みのリダイレクトURI
 * @property state リクエストのstate
 * @property grantedScopes リクエストから解決した、実際に付与するスコープ
 * @property codeChallenge PKCEのcode_challenge
 * @property codeChallengeMethod PKCEのcode_challenge_method（S256のみ）
 * @property nonce OIDCのnonce。リクエストに含まれていた場合のみ
 * @property prompts OIDCのprompt（スペース区切りを分割した値）
 * @property maxAge OIDCのmax_age（秒）。リクエストに含まれていた場合のみ
 * @property loginHint OIDCのlogin_hint。アカウントの事前選択とユーザー名の入力欄の初期値にだけ使う
 */
data class ValidatedAuthorizeRequest(
    val clientId: String,
    val clientName: String,
    val redirectUri: String,
    val state: String,
    val grantedScopes: Set<OAuthScope>,
    val codeChallenge: String,
    val codeChallengeMethod: String,
    val nonce: String?,
    val prompts: Set<String> = emptySet(),
    val maxAge: Long? = null,
    val loginHint: String? = null,
) {
    // パスワードの再入力を求められているか（OIDC Core 1.0 Section 3.1.2.1）
    val forcesLogin: Boolean
        get() = PROMPT_LOGIN in prompts

    /**
     * 記憶したアカウントの認証時刻が、このリクエストで使えるほど新しいかを判定する
     *
     * @param authTime 認証した時刻（エポックミリ秒）
     * @param now 現在時刻（エポックミリ秒）
     * @return prompt=login または max_age を超えている場合はfalse
     */
    fun acceptsAuthTime(authTime: Long, now: Long): Boolean =
        !forcesLogin && (maxAge == null || now - authTime <= maxAge * 1000)

    // 認可画面と認可コードが保持する、付与スコープのスペース区切り文字列
    val scope: String
        get() = OAuthScope.format(grantedScopes)

    private companion object {
        const val PROMPT_LOGIN = "login"
    }
}
