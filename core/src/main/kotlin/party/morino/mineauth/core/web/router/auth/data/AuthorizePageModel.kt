package party.morino.mineauth.core.web.router.auth.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

/**
 * 認可画面（React）に渡すビューモデル
 * core/src/main/frontend/src/model.ts の AuthorizeModel と同じ形を保つこと
 */
@Serializable
data class AuthorizePageModel(
    // 画面の種類。同じバンドルで登録画面（enroll）も描くため、フロントエンドはこの値で画面を選ぶ
    val page: String = PAGE,
    val clientId: String,
    val clientName: String,
    val redirectUri: String,
    val responseType: String,
    val state: String,
    // 正規化済みのスコープ文字列（hiddenフィールドでそのまま送り返す）
    val scope: String,
    // 表示用に分割したスコープ
    val scopeList: List<String>,
    val issuer: String,
    val codeChallenge: String,
    val codeChallengeMethod: String,
    val logoUrl: String,
    val applicationName: String,
    // OIDC nonce: リクエストに含まれていた場合のみ
    val nonce: String? = null,
    // 以下はログインのためのフィールド。全て省略可能
    // このブラウザに記憶したアカウント（アカウント選択が無効、または記憶したアカウントが無い場合はnull）
    val accounts: List<RememberedAccountView>? = null,
    // アカウントの選択・削除のフォームで送り返すCSRFトークン
    val csrfToken: String? = null,
    // OIDC login_hint: 一致する記憶したアカウントを目立たせるために使う
    val loginHint: String? = null,
    // 画面に表示するお知らせ（値は AuthorizeNotice）
    val notice: String? = null,
    // OIDC prompt と max_age: hiddenフィールドでそのまま送り返す（CSRFトークンの署名対象）
    val prompt: String? = null,
    val maxAge: Long? = null,
    // 「このブラウザでログインしたままにする」を表示する場合true
    val rememberAvailable: Boolean? = null,
    // 「このブラウザでログインしたままにする」の初期状態
    val rememberDefault: Boolean? = null,
    // navigator.credentials.get() に渡すオプション（PublicKeyCredentialRequestOptionsJSON）
    val passkeyOptions: JsonObject? = null,
    // ゲーム内で承認するログインを使える場合true
    val approvalAvailable: Boolean? = null,
    // ゲーム内で承認を待っているログインのコード
    val approval: ApprovalView? = null,
) {
    companion object {
        const val PAGE = "authorize"
    }
}
