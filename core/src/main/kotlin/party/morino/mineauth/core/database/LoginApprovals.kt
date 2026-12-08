package party.morino.mineauth.core.database

import org.jetbrains.exposed.v1.core.Table

/**
 * ゲーム内で承認するログイン（/ma approve <code>）のテーブル
 *
 * 認可画面に表示したコードをプレイヤーがゲーム内で入力すると、承認したプレイヤーが記録される。
 * 承認の結果は、コードを表示したブラウザ（Cookie）と同じ認可リクエストでしか使えない
 */
object LoginApprovals : Table("login_approvals") {
    // コードの SHA-256
    val codeHash = varchar("code_hash", 64)

    // コードを表示したブラウザのCookieの値の SHA-256
    val browserHash = varchar("browser_hash", 64)

    // 認可リクエストの値の SHA-256（別のクライアントやリクエストで使えないようにする）
    val requestHash = varchar("request_hash", 64)

    // 承認するプレイヤーに表示するクライアント名
    val clientName = varchar("client_name", 255)

    // 承認したプレイヤー（承認前はnull）
    val approvedUuid = varchar("approved_uuid", 36).nullable()
    val approvedName = varchar("approved_name", 16).nullable()

    // 作成日時・有効期限・承認日時・使用日時（エポックミリ秒）
    val createdAt = long("created_at")
    val expiresAt = long("expires_at").index()
    val approvedAt = long("approved_at").nullable()
    val consumedAt = long("consumed_at").nullable()

    override val primaryKey = PrimaryKey(codeHash)
}
