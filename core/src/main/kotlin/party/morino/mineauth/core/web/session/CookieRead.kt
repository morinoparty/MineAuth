package party.morino.mineauth.core.web.session

/**
 * リクエストのCookieヘッダーからセッションCookieを読み取った結果
 */
sealed interface CookieRead {
    // セッションCookieが無い
    data object Absent : CookieRead

    // 同じ名前のCookieが複数ある、または形式が不正（ログイン状態は無いものとして扱い、Cookieを消す）
    data object Malformed : CookieRead

    /**
     * 形式の正しいハンドルがある
     *
     * @property handle Cookieのハンドル
     */
    data class Present(val handle: String) : CookieRead
}
