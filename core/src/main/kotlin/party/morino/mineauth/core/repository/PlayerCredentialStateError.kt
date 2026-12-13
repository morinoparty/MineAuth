package party.morino.mineauth.core.repository

/**
 * プレイヤーの認証情報の状態に関するデータベース操作のエラー
 */
sealed class PlayerCredentialStateError {
    // データベース操作に失敗した
    data class DatabaseError(val message: String) : PlayerCredentialStateError()
}
