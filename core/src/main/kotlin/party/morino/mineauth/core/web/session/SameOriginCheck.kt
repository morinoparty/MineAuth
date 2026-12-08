package party.morino.mineauth.core.web.session

import java.net.URI

/**
 * フォームの送信が認可画面と同じオリジンから来たかを確認する純粋な関数
 *
 * 期待するオリジンは server.baseUrl から作り、リクエストのHostヘッダーは使わない（リバースプロキシが書き換えるため）
 */
object SameOriginCheck {
    /**
     * baseUrlからオリジン（scheme://host[:port]）を作る
     * 既定のポートは省略し、ブラウザが送るOriginヘッダーと同じ形にする
     *
     * @param baseUrl server.baseUrl
     * @return オリジン。解釈できない場合はnull
     */
    fun originOf(baseUrl: String): String? = try {
        val uri = URI(baseUrl)
        val scheme = uri.scheme?.lowercase() ?: return null
        val host = uri.host?.lowercase() ?: return null
        val defaultPort = (scheme == "https" && uri.port == 443) || (scheme == "http" && uri.port == 80)
        if (uri.port == -1 || defaultPort) "$scheme://$host" else "$scheme://$host:${uri.port}"
    } catch (e: IllegalArgumentException) {
        null
    } catch (e: java.net.URISyntaxException) {
        null
    }

    /**
     * 同じオリジンからの送信かを判定する
     *
     * 1. Sec-Fetch-Site があれば、それが same-origin の場合だけ許可する（ブラウザが付け、スクリプトから変えられない）
     * 2. 無ければ Origin を比較する。"null" はリファラーポリシーなどで隠された値なので、無いものとして扱う
     * 3. どちらも無ければ Referer のオリジンを比較する
     *
     * @param expectedOrigin 期待するオリジン
     * @param secFetchSite Sec-Fetch-Site ヘッダー
     * @param origin Origin ヘッダー
     * @param referer Referer ヘッダー
     * @return 同じオリジンと確認できた場合true
     */
    fun isSameOrigin(expectedOrigin: String?, secFetchSite: String?, origin: String?, referer: String?): Boolean {
        if (expectedOrigin == null) return false
        if (secFetchSite != null) return secFetchSite.equals("same-origin", ignoreCase = true)
        if (origin != null && origin != "null") return origin.equals(expectedOrigin, ignoreCase = true)
        if (referer != null) return originOf(referer)?.equals(expectedOrigin, ignoreCase = true) ?: false
        return false
    }
}
