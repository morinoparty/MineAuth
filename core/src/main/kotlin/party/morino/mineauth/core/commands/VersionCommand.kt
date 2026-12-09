package party.morino.mineauth.core.commands

import org.bukkit.Bukkit
import org.bukkit.command.CommandSender
import org.incendo.cloud.annotations.Command
import net.kyori.adventure.text.minimessage.translation.Argument
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import party.morino.mineauth.core.MineAuth
import party.morino.mineauth.core.i18n.Translations.sendTranslated
import party.morino.mineauth.core.plugin.dispatch.PluginEndpointDispatcher

/**
 * バージョン情報を表示するコマンド
 * MineAuth本体のバージョンと登録済みアドオンの一覧を表示する
 */
@Command("mineauth|ma|mauth")
class VersionCommand : KoinComponent {

    private val plugin: MineAuth by inject()
    private val dispatcher: PluginEndpointDispatcher by inject()

    /**
     * バージョン情報を表示する
     * 本体のバージョンと、登録済みアドオンの名前・バージョンを一覧で表示する
     */
    @Command("version")
    fun version(sender: CommandSender) {
        // MineAuth本体のバージョンを取得
        val coreVersion = plugin.pluginMeta.version

        sender.sendTranslated("mineauth.command.version.header", Argument.string("version", coreVersion))

        // 登録済みアドオンの一覧を取得
        val registeredPlugins = dispatcher.registeredPlugins()

        if (registeredPlugins.isEmpty()) {
            sender.sendTranslated("mineauth.command.version.no_addons")
            return
        }

        sender.sendTranslated("mineauth.command.version.addons_header")
        for (pluginName in registeredPlugins) {
            // Bukkit PluginManagerからプラグインのバージョンを取得
            val addonPlugin = Bukkit.getPluginManager().getPlugin(pluginName)
            val addonVersion = addonPlugin?.pluginMeta?.version ?: "unknown"
            sender.sendTranslated(
                "mineauth.command.version.addon_entry",
                Argument.string("name", pluginName),
                Argument.string("version", addonVersion)
            )
        }
    }
}
