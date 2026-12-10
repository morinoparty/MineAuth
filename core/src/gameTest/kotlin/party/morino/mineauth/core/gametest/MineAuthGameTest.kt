package party.morino.mineauth.core.gametest

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.MethodOrderer
import org.junit.jupiter.api.Order
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestMethodOrder
import org.junit.jupiter.api.extension.ExtendWith
import party.morino.fukurou.eventually
import party.morino.fukurou.http.HttpTarget
import party.morino.fukurou.server.GameServer
import kotlin.time.Duration.Companion.seconds

/**
 * 本物の Paper サーバーでしか確かめられない MineAuth の振る舞いのゲームテスト
 *
 * 単体テストでは、plugin.yml の libraries を Paper が取得して MineAuth を有効化できるか、
 * relocate した Ktor と Jetty が実サーバー上で応答するか、コンソールからの reload で HTTP サーバーが戻るかを確かめられない。
 * ここではその点だけを見る。サーバーの起動は重いので、新しいテストは単体テストで確かめられない場合にだけ足す。
 */
@ExtendWith(MineAuthServer::class)
@TestMethodOrder(MethodOrderer.OrderAnnotation::class)
class MineAuthGameTest {
    @Test
    @Order(1)
    @DisplayName("Serves OIDC discovery and JWKS after enabling")
    suspend fun `serves discovery and jwks after enabling`(server: GameServer) {
        // fukurou は MineAuth の有効化を確認してからテストを始めるので、ここでは HTTP サーバーの応答を見る
        assertEndpointsAnswer(server.http(MineAuthServer.HTTP_PORT))
    }

    @Test
    @Order(2)
    @DisplayName("Keeps endpoints answering after console reload")
    suspend fun `keeps endpoints answering after console reload`(server: GameServer) {
        val api = server.http(MineAuthServer.HTTP_PORT)
        // reload の前に公開していた鍵（このテストだけを実行した場合は起動を待つ）
        val keyIdsBefore = keyIdsOf(awaitJson(api, JWKS_PATH))

        // コマンドは Cloud のコルーチン上で非同期に実行され、RCON の応答には結果が載らないため、サーバーログで完了を待つ
        val beforeReload = server.mark()
        server.command("mineauth reload")
        // 起動時の Responding at は印より前にあるので、印の後に出る行は reload による再起動を示す
        server.awaitLog(RESTARTED, after = beforeReload)
        server.assertNoLog(RESTART_FAILED, after = beforeReload)

        // HTTP サーバーが作り直された後も応答し、発行済みトークンを検証できるよう同じ鍵を公開し続ける
        val keyIdsAfter = assertEndpointsAnswer(api)
        assertEquals(keyIdsBefore, keyIdsAfter)
    }

    /**
     * OIDC Discovery の issuer が baseUrl と一致し、JWK Set に鍵があることを確かめる
     *
     * @param api MineAuth の HTTP サーバー
     * @return JWK Set に含まれる鍵の kid
     */
    private suspend fun assertEndpointsAnswer(api: HttpTarget): List<String> {
        val discovery = awaitJson(api, DISCOVERY_PATH)
        // issuer はトークンの iss と同じく server.baseUrl から作られる
        assertEquals(api.baseUri.toString(), discovery.getValue("issuer").jsonPrimitive.content)

        val keyIds = keyIdsOf(awaitJson(api, JWKS_PATH))
        assertTrue(keyIds.isNotEmpty(), "the JWK Set has no key")
        return keyIds
    }

    /**
     * path に GET し、200 が返るまで待って JSON オブジェクトとして読む
     * HTTP サーバーはプラグインの有効化の後に非同期で起動し、reload でも一度止まるので、接続できない間も待つ
     *
     * @param api MineAuth の HTTP サーバー
     * @param path パス（例: /.well-known/openid-configuration）
     * @return レスポンスの JSON オブジェクト
     */
    private suspend fun awaitJson(api: HttpTarget, path: String): JsonObject =
        eventually(START_TIMEOUT) { api.get(path).also { assertEquals(200, it.status) } }.json().jsonObject

    /**
     * JWK Set から鍵の kid を取り出す
     *
     * @param jwks JWK Set（RFC 7517）
     * @return 各鍵の kid
     */
    private fun keyIdsOf(jwks: JsonObject): List<String> =
        jwks.getValue("keys").jsonArray.map { key -> key.jsonObject.getValue("kid").jsonPrimitive.content }

    private companion object {
        // Paper が libraries を取得した後に HTTP サーバーが起動するまでの余裕を見た待ち時間
        val START_TIMEOUT = 60.seconds

        // OIDC Discovery 1.0 のエンドポイント
        const val DISCOVERY_PATH = "/.well-known/openid-configuration"

        // jwks_uri のエンドポイント
        const val JWKS_PATH = "/.well-known/jwks.json"

        // Ktor が HTTP サーバーの起動を終えたときのログ（relocate 後のロガー名でも本文は変わらない）
        val RESTARTED = Regex("""Responding at http://""")

        // ReloadCommand が HTTP サーバーを起動し直せなかったときのログ
        val RESTART_FAILED = Regex("""could not be started after /mineauth reload""")
    }
}
