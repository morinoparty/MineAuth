package party.morino.mineauth.core.qr

import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.player.PlayerChangedWorldEvent
import org.bukkit.event.player.PlayerQuitEvent
import org.bukkit.event.player.PlayerRespawnEvent

/**
 * クライアントの表示が消える出来事に合わせて、QR コードの表示の記録を消す
 *
 * ワールドの移動とリスポーンではクライアントがエンティティを作り直すため、乗せた Text Display も消える。
 * 消えた後に乗客の一覧が古いままにならないよう、パケットを送って元に戻す
 *
 * @param service QR コードの表示
 */
class QrDisplayListener(private val service: QrDisplayService) : Listener {

    /** ログアウトしたプレイヤーの記録を消す */
    @EventHandler(priority = EventPriority.MONITOR)
    fun onQuit(event: PlayerQuitEvent) {
        // 接続が切れるので、パケットは送らない
        service.forget(event.player.uniqueId, sendPackets = false)
    }

    /** ワールドを移動したプレイヤーの表示を消す */
    @EventHandler(priority = EventPriority.MONITOR)
    fun onChangedWorld(event: PlayerChangedWorldEvent) {
        service.forget(event.player.uniqueId, sendPackets = true)
    }

    /** リスポーンしたプレイヤーの表示を消す */
    @EventHandler(priority = EventPriority.MONITOR)
    fun onRespawn(event: PlayerRespawnEvent) {
        service.forget(event.player.uniqueId, sendPackets = true)
    }
}
