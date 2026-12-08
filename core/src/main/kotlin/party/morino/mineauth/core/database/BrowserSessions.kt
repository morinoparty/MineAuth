package party.morino.mineauth.core.database

import org.jetbrains.exposed.v1.core.Table

/**
 * ブラウザのログイン状態（アカウント選択）のテーブル
 *
 * ブラウザのCookieにはランダムなハンドルだけを持たせ、ここにはそのSHA-256だけを保存する。
 * データベースが漏れても、ハンドルを復元してログイン状態を乗っ取ることはできない
 *
 * 時刻はタイムゾーンの影響を受けないよう、全てエポックミリ秒で保存する
 */
object BrowserSessions : Table("browser_sessions") {
    // 内部ID（UUIDv7）。Cookieやフォームには出さない
    val id = varchar("id", 36)

    // Cookieのハンドルの SHA-256（16進数）
    val handleHash = varchar("handle_hash", 64).uniqueIndex()

    // CSRFトークンのHMAC鍵（16進数）。セッションごとに持つので、設定の再読み込みや再起動の影響を受けない
    val csrfSecret = varchar("csrf_secret", 64)

    // 作成日時
    val createdAt = long("created_at")

    // 最後に使われた日時
    val lastSeenAt = long("last_seen_at")

    // 有効期限（絶対時刻）。パスワードでログインし直すと延長する
    val expiresAt = long("expires_at").index()

    override val primaryKey = PrimaryKey(id)
}
