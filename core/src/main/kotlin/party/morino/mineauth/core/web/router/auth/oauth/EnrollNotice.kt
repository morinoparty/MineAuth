package party.morino.mineauth.core.web.router.auth.oauth

/**
 * passkeyの登録画面に表示するお知らせ
 * core/src/main/frontend/src/model.ts の EnrollNotice と同じ値を保つこと
 *
 * @property value ビューモデルに入れる値
 */
enum class EnrollNotice(val value: String) {
    // リンクやコードが無効、期限切れ、または使用済み
    CODE_INVALID("code_invalid"),

    // 登録の検証に失敗した、または時間が経ちすぎた
    ENROLL_FAILED("enroll_failed"),

    // 同じ認証器が既に登録されている
    ALREADY_REGISTERED("already_registered"),

    // 登録できるpasskeyの上限に達している
    LIMIT_REACHED("limit_reached"),

    // 別のサイトからの送信
    CSRF_FAILED("csrf_failed"),

    // 試行が多すぎる
    RATE_LIMITED("rate_limited"),

    // サーバーの障害
    UNAVAILABLE("unavailable"),
}
