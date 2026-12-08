package party.morino.mineauth.core.web.router.auth.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

/**
 * passkeyの登録画面（React）に渡すビューモデル
 * core/src/main/frontend/src/model.ts の EnrollModel と同じ形を保つこと
 *
 * 登録は3段階で進む
 * - start: ゲーム内の /ma register で表示されたリンクのトークン、またはプレイヤー名とコードを送る
 * - create: 送られたオプションで navigator.credentials.create() を呼び、結果を送る
 * - done: 登録が終わった
 */
@Serializable
data class EnrollPageModel(
    // 画面の種類（認可画面と同じバンドルで描くため）
    val page: String = PAGE,
    // 現在の段階（start, create, done）
    val step: String,
    val issuer: String,
    val logoUrl: String,
    val applicationName: String,
    // 登録するプレイヤーの名前（create と done のみ）
    val playerName: String? = null,
    // navigator.credentials.create() に渡すオプション（PublicKeyCredentialCreationOptionsJSON、create のみ）
    val creationOptions: JsonObject? = null,
    // 画面に表示するお知らせ（値は EnrollNotice）
    val notice: String? = null,
) {
    companion object {
        const val PAGE = "enroll"
        const val STEP_START = "start"
        const val STEP_CREATE = "create"
        const val STEP_DONE = "done"
    }
}
