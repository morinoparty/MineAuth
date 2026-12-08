package party.morino.mineauth.core.web.passkey

/**
 * passkeyの登録・ログインの失敗
 */
enum class PasskeyFailure {
    // 送信を解釈できない
    MALFORMED,

    // チャレンジが無い、期限切れ、使用済み、または別の用途のもの
    CHALLENGE_INVALID,

    // 登録されていない、または削除されたpasskey
    UNKNOWN_CREDENTIAL,

    // 署名やオリジンなどの検証に失敗した
    VERIFICATION_FAILED,

    // 同じ認証器が既に登録されている
    ALREADY_REGISTERED,

    // 登録できる上限に達している
    LIMIT_REACHED,

    // データベースの障害
    UNAVAILABLE,
}
