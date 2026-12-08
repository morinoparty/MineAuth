package party.morino.mineauth.core.web.router.auth.data

import kotlinx.serialization.Serializable

/**
 * 認可画面に表示する、ゲーム内で承認するログインのコード
 *
 * @property code ゲーム内で入力するコード（表示用の区切り付き）
 * @property expiresAt 有効期限（エポックミリ秒）
 */
@Serializable
data class ApprovalView(
    val code: String,
    val expiresAt: Long,
)
