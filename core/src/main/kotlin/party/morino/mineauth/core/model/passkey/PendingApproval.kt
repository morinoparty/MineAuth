package party.morino.mineauth.core.model.passkey

/**
 * 承認を待っているログイン（ゲーム内で承認する前の確認に使う）
 *
 * @property clientName ログインしようとしているクライアントの名前
 * @property expiresAt 有効期限（エポックミリ秒）
 */
data class PendingApproval(
    val clientName: String,
    val expiresAt: Long,
)
