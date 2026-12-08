package party.morino.mineauth.core.model.session

import java.util.UUID

/**
 * ブラウザに記憶したアカウント
 *
 * @property slotId スロットID（フォームで送る値）
 * @property playerUuid プレイヤーのUUID
 * @property displayName 認証した時点のプレイヤー名
 * @property authTime 実際に認証した日時（エポックミリ秒）
 * @property amr 認証方法（RFC 8176）
 */
data class RememberedAccount(
    val slotId: String,
    val playerUuid: UUID,
    val displayName: String,
    val authTime: Long,
    val amr: List<String>,
)
