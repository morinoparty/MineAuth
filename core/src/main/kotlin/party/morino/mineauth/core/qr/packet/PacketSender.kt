package party.morino.mineauth.core.qr.packet

import com.github.retrooper.packetevents.PacketEvents
import com.github.retrooper.packetevents.wrapper.PacketWrapper
import org.bukkit.entity.Player

/**
 * プレイヤーにパケットを送る
 *
 * PacketEvents のパケット送信はスレッドセーフなので、どのスレッドから呼んでもよい
 *
 * @param packet 送るパケット
 */
internal fun Player.sendPacket(packet: PacketWrapper<*>) {
    PacketEvents.getAPI().playerManager.sendPacket(this, packet)
}
