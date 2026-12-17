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
import net.kyori.adventure.text.Component
import org.bukkit.Bukkit
import org.bukkit.entity.Player
import party.morino.mineauth.core.qr.QrMatrix
import party.morino.mineauth.core.qr.QrRectangles
import party.morino.mineauth.core.qr.QrRenderSession
import party.morino.mineauth.core.qr.QrRenderer
import java.util.Optional
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 白黒の長方形ごとに Text Display を作り、プレイヤーに乗せて画面の右側に固定する
 *
 * 長方形は空白 1 文字の Text Display の背景色で描く。
 * エンティティはクライアントにしか無い（サーバーのワールドには召喚しない）。
 * 乗せるのもパケットだけなので、サーバーから見たプレイヤーには乗客がおらず、テレポートなどは妨げない
 */
class TextDisplayQrRenderer : QrRenderer {

    override fun show(player: Player, matrix: QrMatrix): QrRenderSession {
        val padded = matrix.withQuietZone(QUIET_ZONE)
        // 黒と白の両方を長方形で描く（重ねると奥行きの差で白が透けて見えることがあるため、重ならないようにする）
        val pieces = QrRectangles.merge(padded).map { it to true } +
            QrRectangles.merge(padded.inverted()).map { it to false }
        val eye = player.eyeLocation
        val ids = pieces.map { (rect, dark) ->
            // サーバーのエンティティと番号が重ならないよう、サーバーの採番から取る
            val id = Bukkit.getUnsafe().nextEntityId(player.world)
            player.sendPacket(
                WrapperPlayServerSpawnEntity(
                    id,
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
            val placed = HudLayout.place(rect.x, rect.y, rect.width, rect.height, padded.size)
            player.sendPacket(WrapperPlayServerEntityMetadata(id, metadata(placed, dark)))
            id
        }
        // 本物の乗客がいれば残したまま、Text Display を乗せる
        val realPassengers = player.passengers.map { it.entityId }
        player.sendPacket(WrapperPlayServerSetPassengers(player.entityId, (realPassengers + ids).toIntArray()))

        val hidden = AtomicBoolean(false)
        return QrRenderSession {
            if (!hidden.compareAndSet(false, true)) return@QrRenderSession
            player.sendPacket(WrapperPlayServerDestroyEntities(*ids.toIntArray()))
            // 乗客の一覧を本物に戻す
            player.sendPacket(WrapperPlayServerSetPassengers(player.entityId, player.passengers.map { it.entityId }.toIntArray()))
        }
    }

    /**
     * 長方形を背景色で描くためのメタデータ
     *
     * 空白（幅 4 ピクセル）の背景は横 5、縦 10 ピクセルで、1 ピクセルは 0.025 ブロック。
     * 背景は原点から右に 3、左に 2 ピクセルはみ出し、下端が原点になる
     *
     * @param rect 描く位置と大きさ
     * @param dark 黒いモジュールなら true、白なら false
     */
    private fun metadata(rect: HudRect, dark: Boolean): List<EntityData<*>> {
        val scaleX = rect.width / BACKGROUND_WIDTH
        val scaleY = rect.height / BACKGROUND_HEIGHT
        // 背景の左端が rect.left に来るよう、はみ出す分だけ原点をずらす
        val translation = Vector3f(rect.left - BACKGROUND_LEFT * scaleX, rect.bottom, rect.z)
        return DisplayMetadata.common(translation, Vector3f(scaleX, scaleY, 1f)) + listOf(
            EntityData(DisplayMetadata.TEXT, EntityDataTypes.ADV_COMPONENT, SPACE),
            EntityData(DisplayMetadata.BACKGROUND_COLOR, EntityDataTypes.INT, if (dark) BLACK else WHITE),
            EntityData(DisplayMetadata.TEXT_STYLE_FLAGS, EntityDataTypes.BYTE, SEE_THROUGH),
        )
    }

    private companion object {
        // クワイエットゾーン（モジュール数）。背景は白い Text Display で描くので、規格どおり 4 にする
        const val QUIET_ZONE = 4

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
