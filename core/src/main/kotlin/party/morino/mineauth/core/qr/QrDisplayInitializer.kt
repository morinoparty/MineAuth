package party.morino.mineauth.core.qr

import com.github.retrooper.packetevents.PacketEvents
import com.github.retrooper.packetevents.event.PacketListenerPriority
import org.bukkit.plugin.ServicePriority
import org.bukkit.plugin.java.JavaPlugin
import party.morino.mineauth.api.qr.QrDisplayApi
import party.morino.mineauth.api.qr.QrDisplayMode
import party.morino.mineauth.core.qr.packet.BlockDisplayStyle
import party.morino.mineauth.core.qr.packet.HudDisplayRenderer
import party.morino.mineauth.core.qr.packet.MapQrRenderer
import party.morino.mineauth.core.qr.packet.OffhandMapOverride
import party.morino.mineauth.core.qr.packet.TextDisplayStyle

/**
 * PacketEvents がある場合だけ QR コードの表示を有効にする
 *
 * PacketEvents のクラスに触れるのはこのクラスの [start] と packet パッケージだけにする。
 * [isAvailable] で確かめてから呼べば、PacketEvents が無いサーバーで NoClassDefFoundError にならない
 */
object QrDisplayInitializer {
    // PacketEvents のプラグイン名（plugin.yml の name）
    private const val PACKETEVENTS = "packetevents"

    /**
     * PacketEvents が有効かどうか
     *
     * @param plugin MineAuth
     */
    fun isAvailable(plugin: JavaPlugin): Boolean = plugin.server.pluginManager.isPluginEnabled(PACKETEVENTS)

    /**
     * QR コードの表示を有効にし、ServicesManager に登録する
     *
     * @param plugin MineAuth
     * @return 表示を止める関数（プラグインの無効化時に呼ぶ）。PacketEvents の型を呼び出し元に見せないため関数で返す
     */
    fun start(plugin: JavaPlugin): () -> Unit {
        val override = OffhandMapOverride()
        // 他のプラグインがオフハンドを書き換えても、最後に地図へ差し替える
        val listener = PacketEvents.getAPI().eventManager.registerListener(override, PacketListenerPriority.HIGHEST)
        val service = QrDisplayService(
            plugin,
            mapOf(
                QrDisplayMode.MAP to MapQrRenderer(plugin, override),
                QrDisplayMode.TEXT_DISPLAY to HudDisplayRenderer(TextDisplayStyle),
                QrDisplayMode.BLOCK_DISPLAY to HudDisplayRenderer(BlockDisplayStyle),
            ),
        )
        plugin.server.servicesManager.register(QrDisplayApi::class.java, service, plugin, ServicePriority.Normal)
        plugin.server.pluginManager.registerEvents(QrDisplayListener(service), plugin)
        return {
            // 表示を消してから差し替えをやめる（地図のオフハンドを元に戻すため）
            service.hideAll()
            PacketEvents.getAPI().eventManager.unregisterListener(listener)
            plugin.server.servicesManager.unregister(QrDisplayApi::class.java, service)
        }
    }
}
