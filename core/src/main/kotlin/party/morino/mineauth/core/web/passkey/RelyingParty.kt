package party.morino.mineauth.core.web.passkey

import party.morino.mineauth.core.web.session.SameOriginCheck
import java.net.URI

/**
 * WebAuthnのRP（このサーバー）
 *
 * RP ID とオリジンは server.baseUrl から作り、リクエストからは作らない。
 * リバースプロキシの後ろではリクエストのスキームやパスが公開されているものと異なるためである。
 * 同じホストでパスを分けた全てのサーバーは同じRP IDになり、passkeyを共有できる
 *
 * @property id RP ID（baseUrlのホスト）
 * @property origin 期待するオリジン（baseUrlのパスを除いたもの）
 * @property name 認証器に表示するサービス名
 */
data class RelyingParty(val id: String, val origin: String, val name: String) {
    companion object {
        /**
         * baseUrlからRPを作る
         *
         * @param baseUrl server.baseUrl
         * @param name 認証器に表示するサービス名
         * @return RP。baseUrlを解釈できない場合はnull
         */
        fun of(baseUrl: String, name: String): RelyingParty? {
            val host = runCatching { URI(baseUrl).host?.lowercase() }.getOrNull() ?: return null
            val origin = SameOriginCheck.originOf(baseUrl) ?: return null
            return RelyingParty(host, origin, name)
        }
    }
}
