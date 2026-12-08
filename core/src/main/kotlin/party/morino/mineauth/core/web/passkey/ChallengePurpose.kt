package party.morino.mineauth.core.web.passkey

/**
 * WebAuthnのチャレンジの用途
 * 別の用途に発行したチャレンジは使えない
 */
enum class ChallengePurpose {
    // 認可画面でのpasskeyでのログイン
    AUTHORIZE,

    // passkeyの登録
    ENROLL,
}
