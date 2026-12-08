package party.morino.mineauth.core.web.router.auth.oauth

import org.koin.core.component.KoinComponent
import party.morino.mineauth.core.web.components.auth.ClientData

/**
 * 認可エンドポイントが使う、クライアントの照会
 *
 * プレイヤーの認証はpasskey（PasskeyService）とゲーム内の承認で行い、パスワードは扱わない
 */
object OAuthService : KoinComponent {
    /**
     * クライアントIDから登録情報を取得する
     *
     * @param clientId クライアントID
     * @return 登録情報。無い場合はnull
     */
    fun getClientData(clientId: String): ClientData? = OAuthValidation.validateAndGetClientData(clientId)

}
