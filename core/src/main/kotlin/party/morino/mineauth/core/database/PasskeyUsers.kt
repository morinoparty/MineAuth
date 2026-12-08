package party.morino.mineauth.core.database

import org.jetbrains.exposed.v1.core.Table

/**
 * passkeyを登録したプレイヤー（WebAuthnのユーザー）のテーブル
 *
 * WebAuthnのuser.idにはプレイヤーのUUIDを使わず、ランダムなハンドルを使う。
 * 認証器に保存される値から、プレイヤーを追跡できないようにするためである
 */
object PasskeyUsers : Table("passkey_users") {
    // プレイヤーのUUID
    val playerUuid = varchar("player_uuid", 36)

    // WebAuthnのuser.id（32バイトの乱数、base64url）
    val userHandle = varchar("user_handle", 43).uniqueIndex()

    // 最後に確認したプレイヤー名（ゲーム内のコマンドを実行するたびに更新する）
    val lastKnownName = varchar("last_known_name", 16)

    // 作成日時（エポックミリ秒）
    val createdAt = long("created_at")

    override val primaryKey = PrimaryKey(playerUuid)
}
