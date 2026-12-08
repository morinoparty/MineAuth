package party.morino.mineauth.core.repository

/**
 * ブラウザのログイン状態の操作エラー
 */
sealed class BrowserSessionError {
    // データベース操作に失敗した
    data class DatabaseError(val message: String) : BrowserSessionError()
}
