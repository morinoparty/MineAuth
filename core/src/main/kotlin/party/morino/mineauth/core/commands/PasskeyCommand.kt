package party.morino.mineauth.core.commands

import net.kyori.adventure.text.Component
import net.kyori.adventure.text.event.ClickEvent
import net.kyori.adventure.text.minimessage.tag.Tag
import net.kyori.adventure.text.minimessage.translation.Argument as TranslationArgument
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player
import org.incendo.cloud.annotations.Argument
import org.incendo.cloud.annotations.Command
import org.koin.core.component.KoinComponent
import party.morino.mineauth.core.i18n.Translations.sendTranslated
import party.morino.mineauth.core.i18n.Translations.translate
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
            player.sendTranslated("mineauth.command.passkey.list.empty")
            return
        }
        player.sendTranslated(
            "mineauth.command.passkey.list.header",
            TranslationArgument.numeric("count", credentials.size)
        )
        credentials.forEach { credential ->
            // 最後に使った日時が無い場合は翻訳した「never」を表示する
            val lastUsed = credential.lastUsedAt
                ?.let { Component.text(dateFormat.format(Instant.ofEpochMilli(it))) }
                ?: player.translate("mineauth.command.passkey.list.never")
            // クリック先に一覧のIDを含むため、プレースホルダーではなくタグとして渡す
            val removeTag = Tag.styling(
                ClickEvent.suggestCommand("/ma passkey remove ${credential.credentialIdHash.take(ID_LENGTH)}")
            )
            player.sendTranslated(
                "mineauth.command.passkey.list.entry",
                // 名前は利用者が登録画面で入力した値なので、プレーンテキストとして渡す
                TranslationArgument.string("nickname", credential.nickname),
                TranslationArgument.string("created", dateFormat.format(Instant.ofEpochMilli(credential.createdAt))),
                TranslationArgument.component("last_used", lastUsed),
                TranslationArgument.tag("remove", removeTag)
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
            player.sendTranslated("mineauth.command.passkey.remove.not_found")
            return
        }
        val removed = PasskeyRepository.revokeCredentials(player.uniqueId, matched.single().credentialIdHash, System.currentTimeMillis())
            .getOrNull() ?: return unavailable(player)
        if (removed > 0) {
            player.sendTranslated("mineauth.command.passkey.remove.success")
        }
    }

    @Command("passkey reset")
    suspend fun reset(sender: CommandSender) {
        val player = sender as? Player ?: return notPlayer(sender)
        player.sendTranslated("mineauth.command.passkey.reset.prompt")
    }

    @Command("passkey reset confirm")
    suspend fun resetConfirm(sender: CommandSender) {
        val player = sender as? Player ?: return notPlayer(sender)
        val removed = PasskeyRepository.revokeCredentials(player.uniqueId, null, System.currentTimeMillis())
            .getOrNull() ?: return unavailable(player)
        player.sendTranslated(
            "mineauth.command.passkey.reset.success",
            TranslationArgument.numeric("count", removed)
        )
    }

    private fun notPlayer(sender: CommandSender) {
        sender.sendTranslated("mineauth.common.player_only")
    }

    private fun unavailable(player: Player) {
        player.sendTranslated("mineauth.command.passkey.unavailable")
    }

    private companion object {
        // 一覧に表示するIDの長さ（クレデンシャルIDのハッシュの先頭）
        const val ID_LENGTH = 8
    }
}
