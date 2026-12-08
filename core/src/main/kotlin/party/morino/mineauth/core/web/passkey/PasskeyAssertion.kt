package party.morino.mineauth.core.web.passkey

import java.util.UUID

/**
 * passkeyでのログインに成功した結果
 *
 * @property playerUuid ログインしたプレイヤー
 * @property playerName プレイヤー名
 * @property amr 認証方法（RFC 8176）
 */
data class PasskeyAssertion(
    val playerUuid: UUID,
    val playerName: String,
    val amr: List<String>,
)
