package party.morino.mineauth.core.repository

/**
 * passkeyに関するデータベース操作のエラー
 */
sealed class PasskeyError {
    // データベース操作に失敗した
    data class DatabaseError(val message: String) : PasskeyError()
}
