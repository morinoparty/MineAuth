package party.morino.mineauth.core.qr.packet

import com.github.retrooper.packetevents.protocol.entity.data.EntityData
import com.github.retrooper.packetevents.protocol.entity.data.EntityDataTypes
import com.github.retrooper.packetevents.protocol.entity.type.EntityTypes
import com.github.retrooper.packetevents.util.Vector3d
import com.github.retrooper.packetevents.util.Vector3f
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerDestroyEntities
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityMetadata
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSetPassengers
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSpawnEntity
import com.github.shynixn.mccoroutine.bukkit.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import net.kyori.adventure.text.Component
import org.bukkit.Bukkit
import org.bukkit.entity.Player
import org.bukkit.plugin.Plugin
import party.morino.mineauth.core.qr.QrMatrix
import party.morino.mineauth.core.qr.QrRectangles
import party.morino.mineauth.core.qr.QrRenderSession
import party.morino.mineauth.core.qr.QrRenderer
import java.util.Optional
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.time.Duration.Companion.milliseconds

/**
 * 白黒の長方形ごとに Text Display を作り、プレイヤーに乗せて画面の右側に固定する
 *
 * 長方形は空白 1 文字の Text Display の背景色で描く。
 * エンティティはクライアントにしか無い（サーバーのワールドには召喚しない）。
 * 乗せるのもパケットだけなので、サーバーから見たプレイヤーには乗客がおらず、テレポートなどは妨げない。
 * 視線の上下の角度が変わると、乗る位置と視点の高さの差で QR コードが画面上で動くので、角度に合わせて位置を送り直す
 *
 * @param plugin 角度を追うコルーチンを動かすプラグイン
 */
class TextDisplayQrRenderer(private val plugin: Plugin) : QrRenderer {

    /**
     * 召喚した Text Display 1 つ
     *
     * @property id エンティティの番号
     * @property rect 視点からの位置（角度の補正の前）
     * @property dark 黒いモジュールなら true
     */
    private class Piece(val id: Int, val rect: HudRect, val dark: Boolean)

    override fun show(player: Player, matrix: QrMatrix): QrRenderSession {
        val padded = matrix.withQuietZone(QUIET_ZONE)
        // 黒と白の両方を長方形で描く（重ねると奥行きの差で白が透けて見えることがあるため、重ならないようにする）
        val rects = QrRectangles.merge(padded).map { it to true } +
            QrRectangles.merge(padded.inverted()).map { it to false }
        val pieces = rects.map { (rect, dark) ->
            // サーバーのエンティティと番号が重ならないよう、サーバーの採番から取る
            Piece(
                id = Bukkit.getUnsafe().nextEntityId(player.world),
                rect = HudLayout.place(rect.x, rect.y, rect.width, rect.height, padded.size),
                dark = dark,
            )
        }
        // Bukkit のエンティティから読む値は、メインスレッドで先に読んでおく
        val eye = player.eyeLocation
        val pitch = eye.pitch
        val aboveEye = originAboveEye(player)
        val realPassengers = player.passengers.map { it.entityId }
        val ids = pieces.map { it.id }

        // 数百個のパケットを作って送る処理は IO のスレッドで行い、続けて角度を追う
        val display = plugin.launch {
            withContext(Dispatchers.IO) {
                pieces.forEach { piece ->
                    player.sendPacket(
                        WrapperPlayServerSpawnEntity(
                            piece.id,
                            Optional.of(UUID.randomUUID()),
                            EntityTypes.TEXT_DISPLAY,
                            // 乗せた時点でクライアントが頭の上に動かすので、近くに出せばよい
                            Vector3d(eye.x, eye.y, eye.z),
                            0f,
                            0f,
                            0f,
                            0,
                            Optional.empty(),
                        ),
                    )
                    player.sendPacket(WrapperPlayServerEntityMetadata(piece.id, metadata(piece, pitch, aboveEye)))
                }
                // 本物の乗客がいれば残したまま、Text Display を乗せる
                player.sendPacket(WrapperPlayServerSetPassengers(player.entityId, (realPassengers + ids).toIntArray()))
            }
            followPitch(player, pieces, pitch, aboveEye)
        }

        val hidden = AtomicBoolean(false)
        return QrRenderSession {
            if (!hidden.compareAndSet(false, true)) return@QrRenderSession
            if (!plugin.isEnabled) {
                // 無効化の途中ではコルーチンを始められないので、その場で消す（表示を送り終えてから時間が経っている）
                display.cancel()
                destroy(player, ids)
                return@QrRenderSession
            }
            plugin.launch {
                // 表示のパケットを送っている途中なら、送り終えるのを待ってから消す（後から召喚が届いて残らないように）
                display.cancelAndJoin()
                withContext(Dispatchers.IO) { destroy(player, ids) }
            }
        }
    }

    /**
     * Text Display を消す
     *
     * 消えたエンティティはクライアントが乗客の一覧からも外すので、乗客の一覧は送り直さない。
     * 送り直すと、続けて表示した新しい QR コードのパケットより後に届いたときに、新しい Text Display を降ろしてしまう
     *
     * @param player 表示していたプレイヤー
     * @param ids 消す Text Display の番号
     */
    private fun destroy(player: Player, ids: List<Int>) {
        player.sendPacket(WrapperPlayServerDestroyEntities(*ids.toIntArray()))
    }

    /**
     * 視線の上下の角度としゃがみを追い、変わったら位置を送り直す
     *
     * 角度はメインスレッドで短い間隔で読み（読むだけなので軽い）、送り直すのは変わったときだけにする。
     * 数百個のパケットを作って送る処理は IO のスレッドで行い、メインスレッドを止めない
     *
     * @param player 表示しているプレイヤー
     * @param pieces 召喚した Text Display
     * @param initialPitch 召喚したときの角度
     * @param initialAboveEye 召喚したときの原点と視点の高さの差
     */
    private suspend fun followPitch(player: Player, pieces: List<Piece>, initialPitch: Float, initialAboveEye: Float) {
        var sentPitch = initialPitch
        var sentAboveEye = initialAboveEye
        while (currentCoroutineContext().isActive && player.isOnline) {
            delay(CHECK_INTERVAL)
            val pitch = player.location.pitch
            val aboveEye = originAboveEye(player)
            if (abs(pitch - sentPitch) < PITCH_THRESHOLD && aboveEye == sentAboveEye) continue
            sentPitch = pitch
            sentAboveEye = aboveEye
            withContext(Dispatchers.IO) {
                pieces.forEach { piece ->
                    player.sendPacket(WrapperPlayServerEntityMetadata(piece.id, movement(piece, pitch, aboveEye)))
                }
            }
        }
    }

    /**
     * 召喚したときに送る、長方形を背景色で描くためのメタデータ
     *
     * 空白（幅 4 ピクセル）の背景は横 5、縦 10 ピクセルで、1 ピクセルは 0.025 ブロック。
     * 背景は原点から右に 3、左に 2 ピクセルはみ出し、下端が原点になる
     *
     * @param piece 描く長方形
     * @param pitch 視線の上下の角度
     * @param aboveEye 原点と視点の高さの差
     */
    private fun metadata(piece: Piece, pitch: Float, aboveEye: Float): List<EntityData<*>> {
        val scale = Vector3f(piece.rect.width / BACKGROUND_WIDTH, piece.rect.height / BACKGROUND_HEIGHT, 1f)
        return DisplayMetadata.common(translation(piece, pitch, aboveEye), scale) + listOf(
            EntityData(DisplayMetadata.TEXT, EntityDataTypes.ADV_COMPONENT, SPACE),
            EntityData(DisplayMetadata.BACKGROUND_COLOR, EntityDataTypes.INT, if (piece.dark) BLACK else WHITE),
            EntityData(DisplayMetadata.TEXT_STYLE_FLAGS, EntityDataTypes.BYTE, SEE_THROUGH),
        )
    }

    /**
     * 角度が変わったときに送る、位置だけのメタデータ。補間して滑らかに動かす
     *
     * @param piece 動かす長方形
     * @param pitch 視線の上下の角度
     * @param aboveEye 原点と視点の高さの差
     */
    private fun movement(piece: Piece, pitch: Float, aboveEye: Float): List<EntityData<*>> = listOf(
        // 補間をすぐに始める
        EntityData(DisplayMetadata.INTERPOLATION_START, EntityDataTypes.INT, 0),
        EntityData(DisplayMetadata.TRANSFORMATION_INTERPOLATION_DURATION, EntityDataTypes.INT, INTERPOLATION_TICKS),
        EntityData(DisplayMetadata.TRANSLATION, EntityDataTypes.VECTOR3F, translation(piece, pitch, aboveEye)),
    )

    // 背景の左端と下端が長方形に合うよう、角度を補正した位置から原点をずらす
    private fun translation(piece: Piece, pitch: Float, aboveEye: Float): Vector3f {
        val rect = HudLayout.correct(piece.rect, pitch, aboveEye)
        val scaleX = rect.width / BACKGROUND_WIDTH
        return Vector3f(rect.left - BACKGROUND_LEFT * scaleX, rect.bottom, rect.z)
    }

    // 乗った Text Display の原点（プレイヤーの頭の上）と視点の高さの差。しゃがむと変わる
    private fun originAboveEye(player: Player): Float = (player.height - player.eyeHeight).toFloat()

    private companion object {
        // クワイエットゾーン（モジュール数）。背景は白い Text Display で描くので、規格どおり 4 にする
        const val QUIET_ZONE = 4

        // 角度を確かめる間隔（2 tick）
        val CHECK_INTERVAL = 100.milliseconds

        // 送り直す角度の変化（度）。1 度の変化での画面上のずれは 1 ピクセルに満たない
        const val PITCH_THRESHOLD = 3f

        // 位置の補間にかける tick 数（確かめる間隔と同じにして、動きを途切れさせない）
        const val INTERPOLATION_TICKS = 2

        // 空白 1 文字の背景の大きさ（ブロック）
        const val BACKGROUND_WIDTH = 5 * 0.025f
        const val BACKGROUND_HEIGHT = 10 * 0.025f

        // 背景の左端の、原点からの距離（ブロック、scale 1 のとき）
        const val BACKGROUND_LEFT = -2 * 0.025f

        // 背景色（ARGB、不透明）
        const val BLACK = 0xFF000000.toInt()
        const val WHITE = 0xFFFFFFFF.toInt()

        // ブロックの向こう側にも描く（see-through）。影と既定の背景色は使わない
        const val SEE_THROUGH: Byte = 0x02

        val SPACE = Component.text(" ")
    }
}
