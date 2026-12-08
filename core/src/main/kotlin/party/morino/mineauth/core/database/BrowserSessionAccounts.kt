package party.morino.mineauth.core.database

import org.jetbrains.exposed.v1.core.ReferenceOption
import org.jetbrains.exposed.v1.core.Table

/**
 * ブラウザに記憶したアカウントのテーブル
 *
 * 1つのブラウザのログイン状態（browser_sessions）に複数のプレイヤーを記憶できる。
 * 認可画面のフォームが送るのはこのテーブルのID（スロットID）だけで、プレイヤーのUUIDは送らない
 */
object BrowserSessionAccounts : Table("browser_session_accounts") {
    // スロットID: 256bitの乱数（base64url）。Cookieのセッションに属する場合だけ受け付ける
    val id = varchar("id", 43)

    // 所属するブラウザのログイン状態
    // SQLiteでは外部キーの連鎖削除が有効にならないため、削除はリポジトリで明示的に行う（ここの指定はMySQLでの保険）
    val browserSessionId = varchar("browser_session_id", 36)
        .references(BrowserSessions.id, onDelete = ReferenceOption.CASCADE)

    // プレイヤーのUUID
    val playerUuid = varchar("player_uuid", 36).index()

    // 認証した時点のプレイヤー名（表示とID Tokenに使う。識別にはUUIDを使う）
    val displayName = varchar("display_name", 16)

    // 実際に認証した日時（ID Tokenのauth_time）
    val authTime = long("auth_time")

    // 認証方法（RFC 8176 の値をスペース区切りで保存する。パスワードは "pwd"）
    val amr = varchar("amr", 64)

    // 作成日時
    val createdAt = long("created_at")

    // 最後に選択された日時（上限を超えたときに外すアカウントの判定に使う）
    val lastUsedAt = long("last_used_at")

    // 失効日時。nullの場合は有効
    val revokedAt = long("revoked_at").nullable()

    override val primaryKey = PrimaryKey(id)

    init {
        // 同じブラウザに同じプレイヤーを二重に記憶しない（ログインし直した場合は既存の行を更新する）
        uniqueIndex(browserSessionId, playerUuid)
    }
}
