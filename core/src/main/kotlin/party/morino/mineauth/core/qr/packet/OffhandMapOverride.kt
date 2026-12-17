package party.morino.mineauth.core.qr.packet

import com.github.retrooper.packetevents.event.PacketListener
import com.github.retrooper.packetevents.event.PacketSendEvent
import com.github.retrooper.packetevents.protocol.item.ItemStack
import com.github.retrooper.packetevents.protocol.packettype.PacketType
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSetPlayerInventory
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSetSlot
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerWindowItems
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * QR コードの地図を表示している間、サーバーが送るオフハンドのアイテムを地図に差し替える
 *
 * 地図はクライアントにしか無いので、インベントリの同期（アイテムを拾う、メニューを閉じるなど）で
 * サーバーが本物のオフハンドを送ると消えてしまう。送る直前に書き換えて表示を保つ
 */
class OffhandMapOverride : PacketListener {
    // 地図を表示中のプレイヤーと、オフハンドに見せるアイテム
    private val items = ConcurrentHashMap<UUID, ItemStack>()

    /**
     * 差し替えを始める
     *
     * @param player プレイヤーの UUID
     * @param item オフハンドに見せるアイテム
     */
    fun set(player: UUID, item: ItemStack) {
        items[player] = item
    }

    /**
     * 差し替えをやめる
     *
     * @param player プレイヤーの UUID
     */
    fun clear(player: UUID) {
        items.remove(player)
    }

    override fun onPacketSend(event: PacketSendEvent) {
        val item = items[event.user.uuid ?: return] ?: return
        when (event.packetType) {
            // 1 つのスロットの更新（プレイヤーのインベントリの画面ではスロット 45 がオフハンド）
            PacketType.Play.Server.SET_SLOT -> {
                val packet = WrapperPlayServerSetSlot(event)
                if (packet.windowId == PLAYER_WINDOW_ID && packet.slot == OFFHAND_WINDOW_SLOT) {
                    packet.item = item
                    event.markForReEncode(true)
                }
            }
            // 画面全体の更新
            PacketType.Play.Server.WINDOW_ITEMS -> {
                val packet = WrapperPlayServerWindowItems(event)
                if (packet.windowId == PLAYER_WINDOW_ID && packet.items.size > OFFHAND_WINDOW_SLOT) {
                    packet.items = packet.items.toMutableList().also { it[OFFHAND_WINDOW_SLOT] = item }
                    event.markForReEncode(true)
                }
            }
            // 画面を介さないインベントリの更新（インベントリの番号ではオフハンドは 40）
            PacketType.Play.Server.SET_PLAYER_INVENTORY -> {
                val packet = WrapperPlayServerSetPlayerInventory(event)
                if (packet.slot == OFFHAND_INVENTORY_SLOT) {
                    packet.stack = item
                    event.markForReEncode(true)
                }
            }
            else -> Unit
        }
    }

    companion object {
        // プレイヤー自身のインベントリの画面の番号
        const val PLAYER_WINDOW_ID = 0

        // インベントリの画面でのオフハンドのスロット番号
        const val OFFHAND_WINDOW_SLOT = 45

        // プレイヤーのインベントリでのオフハンドの番号
        const val OFFHAND_INVENTORY_SLOT = 40
    }
}
