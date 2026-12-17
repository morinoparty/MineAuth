package party.morino.mineauth.core.qr.packet

import com.github.retrooper.packetevents.util.Vector3d
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerDestroyEntities
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityMetadata
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSetPassengers
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSpawnEntity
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
 * 白黒の長方形ごとに Display エンティティを作り、プレイヤーに乗せて画面の右側に固定する
 *
 * エンティティはクライアントにしか無い（サーバーのワールドには召喚しない）。
 * 乗せるのもパケットだけなので、サーバーから見たプレイヤーには乗客がおらず、テレポートなどは妨げない
 *
 * @param style 長方形を描く Display の種類
 */
class HudDisplayRenderer(private val style: HudDisplayStyle) : QrRenderer {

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
                    style.entityType,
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
            player.sendPacket(WrapperPlayServerEntityMetadata(id, style.metadata(placed, dark)))
            id
        }
        // 本物の乗客がいれば残したまま、Display を乗せる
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

    private companion object {
        // クワイエットゾーン（モジュール数）。背景は白い Display で描くので、規格どおり 4 にする
        const val QUIET_ZONE = 4
    }
}
