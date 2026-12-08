package party.morino.mineauth.core.web.router.auth.data

import kotlinx.serialization.Serializable

/**
 * 認可画面のアカウント選択に表示する、記憶したアカウント
 * core/src/main/frontend/src/model.ts の RememberedAccount と同じ形を保つこと
 *
 * プレイヤーのUUIDは含めない。フォームが送るのはスロットIDだけで、サーバーはCookieのログイン状態からUUIDを引く
 *
 * @property slot スロットID（フォームで送る値）
 * @property name プレイヤー名
 * @property pictureUrl 頭の画像のURL。表示しない設定の場合はnull
 * @property reauthRequired prompt=login や max_age のため、パスワードの再入力が必要な場合true
 * @property preselected login_hint と一致する場合true
 */
@Serializable
data class RememberedAccountView(
    val slot: String,
    val name: String,
    val pictureUrl: String? = null,
    val reauthRequired: Boolean,
    val preselected: Boolean = false,
)
