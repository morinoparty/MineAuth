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
 * 表示はパケットだけで行うので、クライアントが本当に描いたかは画面を見るまで分からない
 */
@ExtendWith(MineAuthServer::class)
class QrDisplayGameTest {
    @Test
    @DisplayName("Shows a readable QR code at the edge of the screen")
    suspend fun `shows a readable QR code at the edge of the screen`(arena: MineAuthServer) {
        val alice = arena.alice
        // 水平に前を向かせて撮る
        alice.look(0f, 0f)
        try {
            val screenshot = step("show the QR code") {
                alice.sendCommand("mineauth qr show $CONTENT")
                alice.awaitChat(Regex("Showing the QR code"))
                // パケットが届いて描かれるまで待つ
                pause(2.seconds)
                alice.screenshot("qr")
            }
            assertEquals(CONTENT, read(screenshot))
            // 斜め下を向いても画面の端で欠けないこと（視点と乗る位置の高さの差で、QR コードは少し動いて大きくなる）
            val oblique = step("look obliquely") {
                alice.look(OBLIQUE_YAW, OBLIQUE_PITCH)
                pause(1.seconds)
                alice.screenshot("qr-oblique")
            }
            assertEquals(CONTENT, read(oblique))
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
    }
}
