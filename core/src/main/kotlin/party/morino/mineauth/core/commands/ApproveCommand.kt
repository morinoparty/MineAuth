package party.morino.mineauth.core.commands

import net.kyori.adventure.text.event.ClickEvent
import net.kyori.adventure.text.minimessage.tag.Tag
import net.kyori.adventure.text.minimessage.translation.Argument as TranslationArgument
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player
import org.incendo.cloud.annotations.Argument
import org.incendo.cloud.annotations.Command
import org.koin.core.component.KoinComponent
import party.morino.mineauth.core.i18n.Translations.sendTranslated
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
            player.sendTranslated("mineauth.command.approve.invalid_code")
            return
        }
        val normalized = HumanCode.normalize(code) ?: return
        // クライアント名はRPが登録した値なので、Argument.stringでタグとして解釈させない
        player.sendTranslated(
            "mineauth.command.approve.prompt.request",
            TranslationArgument.string("client", pending.clientName)
        )
        player.sendTranslated("mineauth.command.approve.prompt.warning")
        // クリック先にコードを含むため、翻訳文内ではなくタグ引数として渡す
        player.sendTranslated(
            "mineauth.command.approve.prompt.button",
            TranslationArgument.tag(
                "approve",
                Tag.styling(ClickEvent.runCommand("/ma approve ${HumanCode.display(normalized)} confirm"))
            )
        )
    }

    @Command("approve <code> confirm")
    suspend fun confirm(sender: CommandSender, @Argument("code") code: String) {
        val player = sender as? Player ?: return notPlayer(sender)
        if (!LoginApprovalService.enabled) return disabled(player)
        val clientName = LoginApprovalService.approve(player.uniqueId, player.name, code).getOrNull()
        if (clientName == null) {
            player.sendTranslated("mineauth.command.approve.confirm.invalid_code")
            return
        }
        player.sendTranslated(
            "mineauth.command.approve.confirm.success",
            TranslationArgument.string("client", clientName)
        )
    }

    private fun notPlayer(sender: CommandSender) {
        sender.sendTranslated("mineauth.common.player_only")
    }

    private fun disabled(player: Player) {
        player.sendTranslated("mineauth.command.approve.disabled")
    }
}
