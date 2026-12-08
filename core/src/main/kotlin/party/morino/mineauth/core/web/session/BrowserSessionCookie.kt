package party.morino.mineauth.core.web.session

import party.morino.mineauth.core.file.data.SessionConfig

/**
 * ブラウザのログイン状態のCookieを読み書きする純粋な関数
 *
 * Ktorの Sessions や cookies.append(secure = true) は、リバースプロキシからの平文HTTPの接続で例外を送出するため使わない。
 * Secure属性と __Host- 接頭辞は、リクエストではなく server.baseUrl のスキームから決める
 *
 * Path は常に / にする。リバースプロキシが /main などの接頭辞を取り除くので、リクエストのパスからは公開されているパスが分からず、
 * 同じホストで動く全てのサーバーが同じCookieを使えるのは / だけである
 */
object BrowserSessionCookie {
    // Cookie名の既定値（接頭辞を除く）
    private const val DEFAULT_NAME = "mineauth_session"

    // httpsで使う接頭辞。Secure・Path=/・Domain無しを強制し、サブドメインなどから上書きされないようにする
    private const val HOST_PREFIX = "__Host-"

    /**
     * Cookie名を決める
     *
     * @param config セッションの設定
     * @param secure baseUrlがhttpsの場合true
     */
    fun nameOf(config: SessionConfig, secure: Boolean): String {
        val base = config.cookieName ?: DEFAULT_NAME
        return if (secure) HOST_PREFIX + base else base
    }

    /**
     * Cookieヘッダーからセッションのハンドルを読み取る
     *
     * 同じ名前のCookieが複数あるのは、第三者が別のパスなどで仕込んだCookieが混ざった可能性があるので、どちらも信用しない
     *
     * @param cookieHeaders リクエストの全てのCookieヘッダーの値
     * @param name Cookie名
     * @return 読み取った結果
     */
    fun read(cookieHeaders: List<String>, name: String): CookieRead {
        val values = cookieHeaders
            .flatMap { it.split(';') }
            .map { it.trim() }
            .filter { it.substringBefore('=') == name && it.contains('=') }
            .map { it.substringAfter('=') }
        return when {
            values.isEmpty() -> CookieRead.Absent
            values.size > 1 -> CookieRead.Malformed
            !SessionSecrets.isWellFormedToken(values.single()) -> CookieRead.Malformed
            else -> CookieRead.Present(values.single())
        }
    }

    /**
     * Cookieを設定するSet-Cookieヘッダーの値を作る
     *
     * @param name Cookie名
     * @param handle ハンドル
     * @param maxAgeSeconds 有効期間（秒）
     * @param secure baseUrlがhttpsの場合true
     */
    fun setCookie(name: String, handle: String, maxAgeSeconds: Long, secure: Boolean): String =
        attributes("$name=$handle", maxAgeSeconds.coerceAtLeast(0), secure)

    /**
     * Cookieを消すSet-Cookieヘッダーの値を作る
     *
     * @param name Cookie名
     * @param secure baseUrlがhttpsの場合true
     */
    fun clearCookie(name: String, secure: Boolean): String = attributes("$name=", 0, secure)

    /**
     * 共通の属性を付ける
     * HttpOnly でスクリプトから読めないようにし、SameSite=Lax で他サイトからのPOSTに付かないようにする
     */
    private fun attributes(pair: String, maxAgeSeconds: Long, secure: Boolean): String = buildString {
        append(pair)
        append("; Path=/; Max-Age=").append(maxAgeSeconds)
        append("; HttpOnly; SameSite=Lax")
        if (secure) append("; Secure")
    }
}
