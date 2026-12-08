package party.morino.mineauth.core.repository

/**
 * passkeyの追加の結果
 */
enum class AddCredentialResult {
    // 追加した
    ADDED,

    // 同じ認証器が既に登録されている（削除済みを含む）
    ALREADY_REGISTERED,

    // 1人のプレイヤーが登録できる上限に達している
    LIMIT_REACHED,
}
