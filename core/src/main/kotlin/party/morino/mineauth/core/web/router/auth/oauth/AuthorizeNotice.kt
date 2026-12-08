package party.morino.mineauth.core.web.router.auth.oauth

/**
 * 認可画面に表示するお知らせ
 * core/src/main/frontend/src/model.ts の Notice と同じ値を保つこと
 *
 * @property value ビューモデルに入れる値
 */
enum class AuthorizeNotice(val value: String) {
    // 記憶したアカウントの期限が切れた、または外された
    SESSION_EXPIRED("session_expired"),

    // 記憶したアカウントをこのブラウザから外した
    ACCOUNT_REMOVED("account_removed"),

    // 画面を開き直す必要がある（別のサイトからの送信や、画面を開いてから状態が変わった場合）
    CSRF_FAILED("csrf_failed"),

    // prompt=login や max_age のため、passkeyなどでのログインし直しが必要
    REAUTH_REQUIRED("reauth_required"),

    // パスワードでのログインは廃止した（以前の認可画面からの送信）
    PASSWORD_DISABLED("password_disabled"),

    // passkeyでのログインに失敗した（登録されていない、検証に失敗した、時間が経ちすぎた）
    PASSKEY_FAILED("passkey_failed"),

    // ゲーム内でまだ承認されていない
    APPROVAL_PENDING("approval_pending"),

    // ゲーム内承認のコードが無効、期限切れ、または別のブラウザのもの
    APPROVAL_EXPIRED("approval_expired"),

    // サーバーの障害で処理できなかった
    UNAVAILABLE("unavailable"),
}
