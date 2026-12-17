package party.morino.mineauth.core.commands

import org.bukkit.Bukkit
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player
import org.incendo.cloud.annotation.specifier.Greedy
import org.incendo.cloud.annotations.Argument
import org.incendo.cloud.annotations.Command
import org.incendo.cloud.annotations.Permission
import party.morino.mineauth.api.qr.QrDisplayApi
import party.morino.mineauth.core.i18n.Translations.sendTranslated

/**
 * QR コードの表示を自分の画面で試すコマンド
 *
 * 見え方の確認や、ゲームテストでの読み取りに使う。表示するのは実行したプレイヤー本人だけ
 */
@Command("mineauth|ma|mauth")
class QrCommand {

    /**
     * 実行したプレイヤーに QR コードを表示する
     *
     * @param sender 実行者（プレイヤーのみ）
     * @param content QR コードにする文字列
     */
    @Command("qr show <content>")
    @Permission("mineauth.qr.preview")
    fun show(
        sender: CommandSender,
        @Argument("content") @Greedy content: String,
    ) {
        val player = sender as? Player ?: return sender.sendTranslated("mineauth.common.player_only")
        val api = QrDisplayApi.get(Bukkit.getServer())
            ?: return sender.sendTranslated("mineauth.command.qr.unavailable")
        try {
            api.show(player, content)
        } catch (_: IllegalArgumentException) {
            // 文字列が長すぎて QR コードにできない
            return sender.sendTranslated("mineauth.command.qr.invalid")
        }
        sender.sendTranslated("mineauth.command.qr.shown")
    }

    /**
     * 実行したプレイヤーの QR コードを消す
     *
     * @param sender 実行者（プレイヤーのみ）
     */
    @Command("qr hide")
    @Permission("mineauth.qr.preview")
    fun hide(sender: CommandSender) {
        val player = sender as? Player ?: return sender.sendTranslated("mineauth.common.player_only")
        val api = QrDisplayApi.get(Bukkit.getServer())
            ?: return sender.sendTranslated("mineauth.command.qr.unavailable")
        api.hide(player)
        sender.sendTranslated("mineauth.command.qr.hidden")
    }
}
