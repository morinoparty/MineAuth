package party.morino.mineauth.core.commands

import net.kyori.adventure.text.minimessage.MiniMessage
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player
import org.incendo.cloud.annotations.Argument
import org.incendo.cloud.annotations.Command
import org.koin.core.component.KoinComponent
import party.morino.mineauth.core.web.passkey.HumanCode
import party.morino.mineauth.core.web.passkey.LoginApprovalService

/**
 * 認可画面に表示されたコードで、ブラウザのログインをゲーム内から承認するコマンド
 *
 * 承認するとそのブラウザが自分としてログインするので、他人に言われたコードを入力させるフィッシングがありうる。
 * そのため、まずクライアント名と注意を表示し、確認を押してから承認する
 */
@Command("mineauth|ma|mauth")
class ApproveCommand : KoinComponent {

    @Command("approve <code>")
    suspend fun approve(sender: CommandSender, @Argument("code") code: String) {
        val player = sender as? Player ?: return notPlayer(sender)
        if (!LoginApprovalService.enabled) return disabled(player)
        val pending = LoginApprovalService.describe(player.uniqueId, code).getOrNull()
        if (pending == null) {
            player.sendRichMessage("<red>That code is invalid or has expired.</red>")
            return
        }
        // クライアント名はRPが登録した値なので、MiniMessageのタグとして解釈させない
        val clientName = MiniMessage.miniMessage().escapeTags(pending.clientName)
        val normalized = HumanCode.normalize(code) ?: return
        player.sendRichMessage("<yellow>A browser is asking to sign in to <white>$clientName</white> as you.</yellow>")
        player.sendRichMessage(
            "<red>Only approve if you started this sign-in yourself and see this code on your own screen. " +
                "Never approve a code someone else gave you.</red>"
        )
        player.sendRichMessage(
            "<green><click:run_command:'/ma approve ${HumanCode.display(normalized)} confirm'>[Approve]</click></green>"
        )
    }

    @Command("approve <code> confirm")
    suspend fun confirm(sender: CommandSender, @Argument("code") code: String) {
        val player = sender as? Player ?: return notPlayer(sender)
        if (!LoginApprovalService.enabled) return disabled(player)
        val clientName = LoginApprovalService.approve(player.uniqueId, player.name, code).getOrNull()
        if (clientName == null) {
            player.sendRichMessage("<red>That code is invalid, has expired, or was already approved.</red>")
            return
        }
        player.sendRichMessage(
            "<green>Approved. Return to the browser and continue signing in to " +
                "<white>${MiniMessage.miniMessage().escapeTags(clientName)}</white>.</green>"
        )
    }

    private fun notPlayer(sender: CommandSender) {
        sender.sendRichMessage("<red>You must be a player to use this command</red>")
    }

    private fun disabled(player: Player) {
        player.sendRichMessage("<red>In-game sign-in approval is disabled on this server.</red>")
    }
}
