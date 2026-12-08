package party.morino.mineauth.core.database

import org.jetbrains.exposed.v1.core.Table

/**
 * passkeyの登録に使う、ゲーム内で発行した使い捨てのトークンのテーブル
 *
 * ゲームにログインしていることを、そのプレイヤーである証明として使う。
 * 値はハッシュだけを保存し、使用は条件付きの更新で1回に限る（同じデータベースを使う複数サーバーで同時に使われても安全）
 */
object PasskeyEnrollmentTokens : Table("passkey_enrollment_tokens") {
    // リンクに入れるトークンの SHA-256
    val tokenHash = varchar("token_hash", 64)

    // 手入力用の短いコードの SHA-256
    val codeHash = varchar("code_hash", 64).uniqueIndex()

    // 発行したプレイヤー
    val playerUuid = varchar("player_uuid", 36).index()
    val playerName = varchar("player_name", 16)

    // 発行日時・有効期限・使用日時（エポックミリ秒）
    val createdAt = long("created_at")
    val expiresAt = long("expires_at").index()
    val consumedAt = long("consumed_at").nullable()

    override val primaryKey = PrimaryKey(tokenHash)
}
