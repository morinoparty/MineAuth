package party.morino.mineauth.core.web.router.auth.oauth

import io.ktor.http.Parameters

/**
 * POST /authorize の種類
 *
 * 認可リクエストをフォームで送るRPと、認可画面のフォームが同じURLへ送信するため、フォームの値で区別する。
 * 認可画面のフォームは mineauth_action で操作を指定する。
 * usernameやpasswordの送信はパスワードを廃止する前の認可画面（カスタムテンプレート）からのもので、認証せずに案内を表示する
 */
sealed interface AuthorizePost {
    // パスワードでのログイン（廃止した）
    data object PasswordLogin : AuthorizePost

    // passkeyでのログイン
    data object PasskeyLogin : AuthorizePost

    // ゲーム内で承認するログインを始める
    data object ApprovalStart : AuthorizePost

    // ゲーム内で承認されたログインを使う
    data object ApprovalComplete : AuthorizePost

    // 記憶したアカウントを選んで認可する
    data object SelectAccount : AuthorizePost

    // 記憶したアカウントをこのブラウザから外す
    data object ForgetAccount : AuthorizePost

    // OIDC Core 1.0 Section 3.1.2.1: フォームで送られた認可リクエスト
    data object AuthorizationRequest : AuthorizePost

    /**
     * 組み合わせの不正な送信
     *
     * @property description エラーの説明
     */
    data class Invalid(val description: String) : AuthorizePost

    companion object {
        // 認可画面のフォームが操作を指定するフィールド
        const val ACTION_FIELD = "mineauth_action"

        // 選択したアカウントのスロットID
        const val ACCOUNT_FIELD = "account"

        // CSRFトークン
        const val CSRF_FIELD = "csrf_token"

        // 「このブラウザでログインしたままにする」のチェックボックス（"on" の場合だけ記憶する）
        const val REMEMBER_FIELD = "remember"

        // passkeyの PublicKeyCredential.toJSON() の値
        const val CREDENTIAL_FIELD = "credential"

        // ゲーム内承認のコード（画面に表示したものを送り返す）
        const val APPROVAL_CODE_FIELD = "approval_code"

        private const val ACTION_PASSWORD = "password"
        private const val ACTION_PASSKEY = "passkey"
        private const val ACTION_APPROVAL_START = "approval_start"
        private const val ACTION_APPROVAL_COMPLETE = "approval_complete"
        private const val ACTION_SELECT_ACCOUNT = "select_account"
        private const val ACTION_FORGET_ACCOUNT = "forget_account"

        /**
         * フォームの値からPOSTの種類を判定する
         * 重複したフィールドは validateAuthorizationRequest が拒否するので、ここでは先頭の値を見る
         *
         * @param params フォームのパラメータ
         * @return POSTの種類
         */
        fun classify(params: Parameters): AuthorizePost {
            val hasPassword = "username" in params || "password" in params
            // パスワードは評価しないが、他の操作と一緒に送られた場合はどちらの意図か判断できないので拒否する
            if (hasPassword) {
                return when (params[ACTION_FIELD]) {
                    null, ACTION_PASSWORD -> PasswordLogin
                    else -> Invalid("Credentials must not be sent with $ACTION_FIELD")
                }
            }
            return when (params[ACTION_FIELD]) {
                // アカウントの指定だけがあるのは、操作の指定が抜けた不正な送信
                null -> if (ACCOUNT_FIELD in params) Invalid("The $ACCOUNT_FIELD parameter requires $ACTION_FIELD") else AuthorizationRequest
                ACTION_PASSWORD -> PasswordLogin
                ACTION_PASSKEY -> PasskeyLogin
                ACTION_APPROVAL_START -> ApprovalStart
                ACTION_APPROVAL_COMPLETE -> ApprovalComplete
                ACTION_SELECT_ACCOUNT -> SelectAccount
                ACTION_FORGET_ACCOUNT -> ForgetAccount
                else -> Invalid("Unsupported $ACTION_FIELD")
            }
        }
    }
}
