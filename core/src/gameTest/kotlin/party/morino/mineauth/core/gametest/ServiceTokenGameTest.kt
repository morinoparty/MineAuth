package party.morino.mineauth.core.gametest

import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import party.morino.fukurou.eventually
import party.morino.fukurou.pause
import party.morino.fukurou.player.Player
import party.morino.fukurou.server.GameServer
import party.morino.fukurou.step
import kotlin.time.Duration.Companion.seconds

/**
 * サービスアカウントの作成からトークンでの API の呼び出しまでを、本物のプレイヤーとサーバーで通すゲームテスト
 *
 * ダイアログの入力、トークンの発行、データベースでの状態の確認、サーバーのプラグイン一覧の取得は、
 * クライアントと Paper が揃って初めて一続きに確かめられる。
 */
@ExtendWith(MineAuthServer::class)
class ServiceTokenGameTest {
    @Test
    @DisplayName("Returns the installed plugins only to a service token")
    suspend fun `returns installed plugins to a service token`(arena: MineAuthServer, server: GameServer) {
        val alice = arena.alice
        val api = server.http(MineAuthServer.HTTP_PORT)
        val path = "/api/v1/commons/server/plugins"

        // HTTP サーバーの起動を待ち、トークン無しでは読めないことを確かめる
        eventually(60.seconds) { assertEquals(401, api.get(path).status) }

        createServiceAccount(alice)
        val token = issueServiceToken(server)

        // トークンはヘッダーでだけ送る（URL と本文は公開される result.json に残る）
        val reply = api.get(path, headers = mapOf("Authorization" to "Bearer $token"))
        assertEquals(200, reply.status)
        val names = reply.json().jsonArray.map { it.jsonObject.getValue("name").jsonPrimitive.content }
        assertTrue("MineAuth" in names, "MineAuth is not in $names")
    }

    @Test
    @DisplayName("Returns an online player's activity without a token")
    suspend fun `returns online player activity without a token`(arena: MineAuthServer, server: GameServer) {
        val alice = arena.alice
        val api = server.http(MineAuthServer.HTTP_PORT)

        // プレイヤーの活動はプロフィールとして公開しているため、トークン無しで読める
        val reply = eventually(60.seconds) {
            api.get("/api/v1/plugins/mineauth/players/${alice.uuid}").also { assertEquals(200, it.status) }
        }
        val activity = reply.json().jsonObject
        assertEquals(alice.name, activity.getValue("name").jsonPrimitive.content)
        assertEquals(true, activity.getValue("online").jsonPrimitive.boolean)
    }

    /**
     * /mineauth service create のダイアログを操作し、サービスアカウントを作る
     *
     * @param player ダイアログを操作するプレイヤー
     */
    private suspend fun createServiceAccount(player: Player) = step("create a service account in the dialog") {
        player.sendCommand("mineauth service create")
        // ダイアログが開いたことはサーバーからもクライアントのログからも分からないので、表示を待つ
        pause(3.seconds)
        player.screenshot("service-create-dialog")
        // 入力欄と作成ボタンの位置。fukurou のウィンドウは常に 1280x720 なので、ダイアログの配置は変わらない
        player.click(640, 262)
        player.typeText(SERVICE_NAME)
        player.click(482, 688)
        // 打った文字が欠けていれば、トークンの発行ではなくここで失敗させる
        player.awaitChat(Regex("Service name: $SERVICE_NAME$"))
    }

    /**
     * コンソールの権限でサービストークンを発行する
     *
     * @param server MineAuth のサーバー
     * @return トークン。ログやアサーションのメッセージに出さないこと
     */
    private suspend fun issueServiceToken(server: GameServer): String {
        val command = "mineauth service token $SERVICE_NAME"
        server.run { CommandFeedback.dispatch(command) }
        return eventually { server.run { CommandFeedback.copyText() } ?: throw AssertionError("no token was issued") }
    }

    private companion object {
        // 作成するサービスアカウントの名前
        const val SERVICE_NAME = "game-test"
    }
}
