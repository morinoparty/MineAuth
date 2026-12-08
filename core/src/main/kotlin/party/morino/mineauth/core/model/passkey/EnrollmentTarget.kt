package party.morino.mineauth.core.model.passkey

import java.util.UUID

/**
 * 使い捨てのトークンで確認できた、passkeyを登録するプレイヤー
 *
 * @property playerUuid プレイヤーのUUID
 * @property playerName トークンを発行した時点のプレイヤー名
 */
data class EnrollmentTarget(
    val playerUuid: UUID,
    val playerName: String,
)
