package party.morino.mineauth.core.database

import org.jetbrains.exposed.v1.core.Table

/**
 * プレイヤーの認証情報の状態のテーブル
 *
 * passkeyの削除やリセットのように認証情報を変えたとき、それより前に発行したトークンをまとめて無効にするための時刻を持つ。
 * 失効グラントはグラントIDでしか引けず、プレイヤーの全グラントを列挙できないため、プレイヤー単位の時刻で判定する
 */
object PlayerCredentialStates : Table("player_credential_state") {
    // プレイヤーのUUID
    val playerUuid = varchar("player_uuid", 36)

    // この時刻（エポックミリ秒）以前に発行されたトークンを無効とする
    // タイムゾーンの変換でずれないよう、日時型ではなくエポックミリ秒で保存する
    val tokensValidAfter = long("tokens_valid_after")

    override val primaryKey = PrimaryKey(playerUuid)
}
