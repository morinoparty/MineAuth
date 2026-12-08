package party.morino.mineauth.core.model.passkey

import java.util.UUID

/**
 * passkeyを登録するプレイヤー（WebAuthnのユーザー）
 *
 * @property playerUuid プレイヤーのUUID
 * @property userHandle WebAuthnのuser.id（base64url）
 * @property name 最後に確認したプレイヤー名
 */
data class PasskeyUser(
    val playerUuid: UUID,
    val userHandle: String,
    val name: String,
)
