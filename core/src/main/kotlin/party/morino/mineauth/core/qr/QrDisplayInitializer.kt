package party.morino.mineauth.core.qr

import org.bukkit.plugin.ServicePriority
import org.bukkit.plugin.java.JavaPlugin
import party.morino.mineauth.api.qr.QrDisplayApi
import party.morino.mineauth.core.qr.packet.TextDisplayQrRenderer

/**
 * QR コードの表示を有効にする
 *
 * PacketEvents のクラスに触れるのはこのクラスと packet パッケージだけにする。
 * 呼び出し元（MineAuth）が PacketEvents の有無を確かめてから触れるので、PacketEvents が無いサーバーではこのクラス自体を読み込まない
 */
object QrDisplayInitializer {
    /**
     * QR コードの表示を有効にし、ServicesManager に登録する
     *
     * @param plugin MineAuth
     * @return 表示を止める関数（プラグインの無効化時に呼ぶ）
     */
    fun start(plugin: JavaPlugin): () -> Unit {
        val service = QrDisplayService(plugin, TextDisplayQrRenderer(plugin))
        plugin.server.servicesManager.register(QrDisplayApi::class.java, service, plugin, ServicePriority.Normal)
        plugin.server.pluginManager.registerEvents(QrDisplayListener(service), plugin)
        return {
            service.hideAll()
            plugin.server.servicesManager.unregister(QrDisplayApi::class.java, service)
        }
    }
}
