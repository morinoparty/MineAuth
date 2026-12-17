package party.morino.mineauth.core.gametest

import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.NotFoundException
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import party.morino.fukurou.pause
import party.morino.fukurou.player.Screenshot
import party.morino.fukurou.step
import java.nio.file.Path
import javax.imageio.ImageIO
import kotlin.time.Duration.Companion.seconds

/**
 * QR コードを画面の端に表示し、クライアントのスクリーンショットから読み取れることを確かめるゲームテスト
 *
 * 表示はパケットだけで行うので、クライアントが本当に描いたかは画面を見るまで分からない。
 * 3 つの表示方式（地図・Text Display・Block Display）を同じ内容で表示し、スクリーンショットを比べられるようにする
 */
@ExtendWith(MineAuthServer::class)
class QrDisplayGameTest {
    @Test
    @DisplayName("Shows a readable QR code on an off-hand map")
    suspend fun `shows a readable QR code on an off-hand map`(arena: MineAuthServer) = showAndRead(arena, "map")

    @Test
    @DisplayName("Shows a readable QR code with text displays")
    suspend fun `shows a readable QR code with text displays`(arena: MineAuthServer) = showAndRead(arena, "text_display")

    @Test
    @DisplayName("Shows a readable QR code with block displays")
    suspend fun `shows a readable QR code with block displays`(arena: MineAuthServer) = showAndRead(arena, "block_display")

    /**
     * QR コードを表示してスクリーンショットを撮り、読み取った内容を確かめてから消す
     *
     * @param arena MineAuth のサーバー
     * @param mode /mineauth qr show に渡す表示方式
     */
    private suspend fun showAndRead(arena: MineAuthServer, mode: String) {
        val alice = arena.alice
        // 水平に前を向かせ、どの方式も同じ視点で撮る
        alice.look(0f, 0f)
        try {
            val screenshot = step("show the QR code ($mode)") {
                alice.sendCommand("mineauth qr show $mode $CONTENT")
                alice.awaitChat(Regex("Showing the QR code"))
                // パケットが届いて描かれるまで待つ。オフハンドの地図は画面の左下でチャット欄と重なるので、
                // チャットが消える（表示から 10 秒）まで待つ
                pause(if (mode == "map") CHAT_FADE else 2.seconds)
                alice.screenshot("qr-$mode")
            }
            assertEquals(CONTENT, read(screenshot))
            // 斜め下を向いたときの位置も記録する（Display は視点と乗る位置の高さの差だけ画面上でずれる）。比較用なので読み取りは確かめない
            step("look obliquely ($mode)") {
                alice.look(OBLIQUE_YAW, OBLIQUE_PITCH)
                pause(1.seconds)
                alice.screenshot("qr-$mode-oblique")
            }
        } finally {
            // サーバーは他のテストと共有するので、失敗しても QR コードを残さない（ダイアログの座標のクリックを妨げる）
            alice.sendCommand("mineauth qr hide")
            alice.awaitChat(Regex("Hid the QR code"))
            alice.look(0f, 0f)
        }
    }

    /**
     * スクリーンショットの QR コードを読み取る
     *
     * @param screenshot fukurou のスクリーンショット
     * @return 読み取った文字列
     */
    private fun read(screenshot: Screenshot): String {
        val image = ImageIO.read(screenshot.path.toFile())
        val rgb = image.getRGB(0, 0, image.width, image.height, null, 0, image.width)
        val bitmap = BinaryBitmap(HybridBinarizer(RGBLuminanceSource(image.width, image.height, rgb)))
        return try {
            QRCodeReader().decode(bitmap, mapOf(DecodeHintType.TRY_HARDER to true)).text
        } catch (e: NotFoundException) {
            throw AssertionError("no QR code was found in ${screenshot.artifactPath}", e)
        }
    }

    private companion object {
        // /mineauth register の登録リンクと同じ長さ（トークンは 43 文字）にし、本番と同じ細かさの QR コードで確かめる。
        // 公開される result.json とスクリーンショットに残るので、本物のトークンは入れない
        val CONTENT = "https://auth.example.com/passkey/enroll#token=" + "x".repeat(43)

        // 斜めの視点（南東を向き、45 度下を見る）
        const val OBLIQUE_YAW = -45f
        const val OBLIQUE_PITCH = 45f

        // チャットのメッセージが画面から消えるまでの時間（10 秒）に余裕を足したもの
        val CHAT_FADE = 12.seconds
    }
}
