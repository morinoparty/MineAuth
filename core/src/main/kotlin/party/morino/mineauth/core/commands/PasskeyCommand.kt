package party.morino.mineauth.core.commands

import net.kyori.adventure.text.minimessage.MiniMessage
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player
import org.incendo.cloud.annotations.Argument
import org.incendo.cloud.annotations.Command
import org.koin.core.component.KoinComponent
import party.morino.mineauth.core.repository.PasskeyRepository
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * 自分のpasskeyを確認・削除するコマンド
 *
 * passkeyを削除すると、そのプレイヤーをブラウザに記憶したアカウントも全て使えなくなる
 */
@Command("mineauth|ma|mauth")
class PasskeyCommand : KoinComponent {
    private val dateFormat = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneId.systemDefault())

    @Command("passkey list")
    suspend fun list(sender: CommandSender) {
        val player = sender as? Player ?: return notPlayer(sender)
        val credentials = PasskeyRepository.listCredentials(player.uniqueId).getOrNull() ?: return unavailable(player)
        if (credentials.isEmpty()) {
            player.sendRichMessage(
                "<gray>You have no passkeys. Register one with </gray>" +
                    "<yellow><click:suggest_command:'/ma register'>/ma register</click></yellow>"
            )
            return
        }
        player.sendRichMessage("<green>Your passkeys (${credentials.size}):</green>")
        credentials.forEach { credential ->
            // 名前は利用者が登録画面で入力した値なので、MiniMessageのタグとして解釈させない
            val nickname = MiniMessage.miniMessage().escapeTags(credential.nickname)
            val lastUsed = credential.lastUsedAt?.let { dateFormat.format(Instant.ofEpochMilli(it)) } ?: "never"
            player.sendRichMessage(
                "<white>- $nickname</white> <gray>(added ${dateFormat.format(Instant.ofEpochMilli(credential.createdAt))}, " +
                    "last used $lastUsed)</gray> " +
                    "<red><click:suggest_command:'/ma passkey remove ${credential.credentialIdHash.take(ID_LENGTH)}'>[Remove]</click></red>"
            )
        }
    }

    @Command("passkey remove <id>")
    suspend fun remove(sender: CommandSender, @Argument("id") id: String) {
        val player = sender as? Player ?: return notPlayer(sender)
        val credentials = PasskeyRepository.listCredentials(player.uniqueId).getOrNull() ?: return unavailable(player)
        // 一覧に表示した先頭の文字で、自分のpasskeyの中から1つを選ぶ
        val matched = credentials.filter { id.length >= ID_LENGTH && it.credentialIdHash.startsWith(id.lowercase()) }
        if (matched.size != 1) {
            player.sendRichMessage("<red>No passkey matches that id. Check </red><yellow><click:run_command:'/ma passkey list'>/ma passkey list</click></yellow>")
            return
        }
        val removed = PasskeyRepository.revokeCredentials(player.uniqueId, matched.single().credentialIdHash, System.currentTimeMillis())
            .getOrNull() ?: return unavailable(player)
        if (removed > 0) {
            player.sendRichMessage("<green>Removed the passkey. You have been signed out of browsers that remembered you.</green>")
        }
    }

    @Command("passkey reset")
    suspend fun reset(sender: CommandSender) {
        val player = sender as? Player ?: return notPlayer(sender)
        player.sendRichMessage(
            "<yellow>This removes all of your passkeys and signs you out of every browser.</yellow> " +
                "<red><click:run_command:'/ma passkey reset confirm'>[Confirm]</click></red>"
        )
    }

    @Command("passkey reset confirm")
    suspend fun resetConfirm(sender: CommandSender) {
        val player = sender as? Player ?: return notPlayer(sender)
        val removed = PasskeyRepository.revokeCredentials(player.uniqueId, null, System.currentTimeMillis())
            .getOrNull() ?: return unavailable(player)
        player.sendRichMessage(
            "<green>Removed $removed passkey(s). Register a new one with </green>" +
                "<yellow><click:suggest_command:'/ma register'>/ma register</click></yellow>"
        )
    }

    private fun notPlayer(sender: CommandSender) {
        sender.sendRichMessage("<red>You must be a player to use this command</red>")
    }

    private fun unavailable(player: Player) {
        player.sendRichMessage("<red>Could not access passkeys. Please try again later.</red>")
    }

    private companion object {
        // 一覧に表示するIDの長さ（クレデンシャルIDのハッシュの先頭）
        const val ID_LENGTH = 8
    }
}
