package party.morino.mineauth.core.model.passkey

import java.util.UUID

/**
 * ゲーム内で承認するログインの状態
 */
sealed interface ApprovalState {
    // コードが無い、期限切れ、使用済み、または別のブラウザ・認可リクエストのもの
    data object Invalid : ApprovalState

    /**
     * まだゲーム内で承認されていない
     *
     * @property expiresAt 有効期限（エポックミリ秒）
     */
    data class Pending(val expiresAt: Long) : ApprovalState

    /**
     * 承認された（この状態を読み取った時点で使用済みになる）
     *
     * @property playerUuid 承認したプレイヤー
     * @property playerName 承認したプレイヤーの名前
     */
    data class Approved(val playerUuid: UUID, val playerName: String) : ApprovalState
}
