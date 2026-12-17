package party.morino.mineauth.core.qr.packet

import com.github.retrooper.packetevents.protocol.component.ComponentTypes
import com.github.retrooper.packetevents.protocol.item.ItemStack
import com.github.retrooper.packetevents.protocol.item.type.ItemTypes
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerMapData
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSetPlayerInventory
import org.bukkit.Bukkit
import org.bukkit.entity.Player
import org.bukkit.plugin.Plugin
import party.morino.mineauth.core.qr.QrMapRaster
import party.morino.mineauth.core.qr.QrMatrix
import party.morino.mineauth.core.qr.QrRenderSession
import party.morino.mineauth.core.qr.QrRenderer
import java.util.concurrent.atomic.AtomicBoolean

/**
 * QR コードを描いた地図をオフハンドに持たせる
 *
 * 地図のデータとオフハンドのアイテムはどちらもパケットだけで送る。
 * ワールドに地図の番号を割り当てず（map_N.dat を作らない）、本物のインベントリも変えない
 *
 * @param plugin インベントリの再送をメインスレッドで行うためのプラグイン
 * @param override オフハンドの差し替え
 */
class MapQrRenderer(
    private val plugin: Plugin,
    private val override: OffhandMapOverride,
) : QrRenderer {

    override fun show(player: Player, matrix: QrMatrix): QrRenderSession {
        val pixels = QrMapRaster.render(matrix)
        // 地図の中身を先に送る（アイテムが先に届くと一瞬空の地図が見える）
        player.sendPacket(
            WrapperPlayServerMapData(
                FAKE_MAP_ID,
                // 縮尺は描画に使わない。ロックして、プレイヤーの位置のマーカーも出さない
                0,
                false,
                true,
                emptyList(),
                QrMapRaster.MAP_SIZE,
                QrMapRaster.MAP_SIZE,
                0,
                0,
                pixels,
            ),
        )
        val item = ItemStack.builder()
            .type(ItemTypes.FILLED_MAP)
            .component(ComponentTypes.MAP_ID, FAKE_MAP_ID)
            .build()
        // インベントリの同期で消えないよう、差し替えを先に登録してから送る
        override.set(player.uniqueId, item)
        player.sendPacket(WrapperPlayServerSetPlayerInventory(OffhandMapOverride.OFFHAND_INVENTORY_SLOT, item))

        val hidden = AtomicBoolean(false)
        return QrRenderSession {
            if (!hidden.compareAndSet(false, true)) return@QrRenderSession
            override.clear(player.uniqueId)
            // 本物のオフハンドを送り直す。Bukkit の API なのでメインスレッドで呼ぶ
            Bukkit.getScheduler().runTask(plugin, Runnable { if (player.isOnline) player.updateInventory() })
        }
    }

    private companion object {
        // クライアントにだけ存在する地図の番号。地図の番号はワールドで 0 から順に使われるので、届かない大きな値にする
        const val FAKE_MAP_ID = Int.MAX_VALUE - 0x4D41 // "MA"
    }
}
