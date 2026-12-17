package party.morino.mineauth.core.gametest

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import party.morino.fukurou.FukurouConfig
import party.morino.fukurou.junit.GameServerExtension
import party.morino.fukurou.plugin.PluginSource
import party.morino.fukurou.server.Isolation
import party.morino.fukurou.server.ServerSpec
import party.morino.fukurou.server.ServerType
import party.morino.fukurou.server.paper.Paper

/**
 * MineAuth を入れた Paper サーバー（fukurou の拡張 1 つ = サーバー 1 台）
 *
 * テスト対象の shadowJar（-Dfukurou.plugin.mineauth）と、plugin.yml でハード依存にしている LuckPerms、
 * QR コードの表示に使う PacketEvents を入れて起動する。
 * ダイアログの操作とオンラインのプレイヤーの情報を確かめるため、プレイヤー（クライアント）を 1 人参加させる。
 */
class MineAuthServer : GameServerExtension() {
    /** MineAuth のコマンドを実行するプレイヤー */
    val alice by player("Alice", op = true)

    /**
     * サーバーの種類
     * CI は -Pfukurou.minecraftVersion を渡し、手元では paper-api と同じバージョンを使う
     */
    override fun type(config: FukurouConfig): ServerType =
        Paper.fromProperties(config, defaultVersion = DEFAULT_MINECRAFT_VERSION)

    /**
     * サーバーの宣言
     * テスト対象の MineAuth、依存の LuckPerms、空きポートを指定した config.json を用意する
     */
    override fun ServerSpec.configure() {
        // result id を paper-<version>-mineauth にする
        label = "mineauth"
        plugins {
            // Gradle の gameTest タスクが shadowJar のパスを渡す
            underTest(PluginSource.systemProperty("mineauth"))
            // ハード依存（depend: [LuckPerms]）なので、無いと MineAuth が有効化されない
            dependency(PluginSource.url(LUCKPERMS_URL, LUCKPERMS_SHA256))
            // ソフト依存。QR コードの画面表示（QrDisplayGameTest）に使う
            dependency(PluginSource.url(PACKETEVENTS_URL, PACKETEVENTS_SHA256))
        }
        // 起動前にサーバーディレクトリへ書かれるので、MineAuth は初回起動からこの config.json を読む
        file("plugins/MineAuth/config.json", configJson(port(HTTP_PORT)))
        // ワールドもインベントリも使わないので、テストの間のリセットは要らない
        isolation = Isolation.None
    }

    companion object {
        /** MineAuth の HTTP サーバーのポートの名前（server.http に渡す） */
        const val HTTP_PORT = "api"

        // gradle/libs.versions.toml の paper（paper-api）と同じ Minecraft のバージョン
        private const val DEFAULT_MINECRAFT_VERSION = "26.3"

        // Minecraft 26.3 に対応する LuckPerms（Modrinth の v5.5.71-bukkit）
        private const val LUCKPERMS_URL = "https://cdn.modrinth.com/data/Vebnzrzj/versions/b0mk8uS6/LuckPerms-Bukkit-5.5.71.jar"

        // Modrinth は sha1 と sha512 しか公開しないので、それらと一致したファイルから計算した sha256
        private const val LUCKPERMS_SHA256 = "49cecb66fa1fd22a133039a490e9c1e5095a238e7cd66eb9d2a16fe6c897550d"

        // Minecraft 26.3 に対応する PacketEvents（Modrinth の 2.15.1+spigot。26.3 は 2.14.0 から対応）
        private const val PACKETEVENTS_URL = "https://cdn.modrinth.com/data/HYKaKraK/versions/qayhOCO2/packetevents-spigot-2.15.1.jar"

        // Modrinth の sha512 と一致したファイルから計算した sha256
        private const val PACKETEVENTS_SHA256 = "7574f06ce5bbe2fc6c342c220465eeba4bae95b1aa9765d7ae2c636f370ddd53"

        /**
         * plugins/MineAuth/config.json の内容を作る
         * 指定しない項目は MineAuthConfig の既定値になる
         *
         * @param port HTTP サーバーのポート
         * @return config.json の内容
         */
        private fun configJson(port: Int): String = buildJsonObject {
            putJsonObject("server") {
                // ループバックアドレスなので http でも警告されない。OIDC Discovery の issuer はこの値になる
                put("baseUrl", "http://127.0.0.1:$port")
                put("port", port)
            }
        }.toString()
    }
}
