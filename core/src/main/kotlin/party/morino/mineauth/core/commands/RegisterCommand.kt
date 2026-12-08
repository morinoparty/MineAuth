package party.morino.mineauth.core.commands

import net.kyori.adventure.text.minimessage.MiniMessage
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player
import org.incendo.cloud.annotations.Command
import org.koin.core.component.KoinComponent
import org.koin.core.component.get
import party.morino.mineauth.core.file.data.MineAuthConfig
import party.morino.mineauth.core.repository.PasskeyEnrollmentRepository
import party.morino.mineauth.core.repository.PasskeyRepository
import party.morino.mineauth.core.web.passkey.HumanCode
import party.morino.mineauth.core.web.session.SessionSecrets

/**
 * passkeyを登録するためのリンクとコードを発行するコマンド
 *
 * ゲームにログインしていることを本人の証明にする。リンクとコードは使い捨てで、最後に発行したものだけが使える。
 * リンクのトークンはURLのフラグメントに入れ、サーバーやプロキシのアクセスログに残らないようにする
 */
@Command("mineauth|ma|mauth")
class RegisterCommand : KoinComponent {

    @Command("register")
    suspend fun register(sender: CommandSender) {
        if (sender !is Player) {
            sender.sendRichMessage("<red>You must be a player to use this command</red>")
            return
        }
        val now = System.currentTimeMillis()
        val token = SessionSecrets.newToken()
        val code = HumanCode.generate()
        // ユーザーを先に作っておき、登録画面ではプレイヤー名とハンドルを読むだけにする
        val issued = PasskeyRepository.ensureUser(sender.uniqueId, sender.name, now).fold(
            { false },
            {
                PasskeyEnrollmentRepository.issue(
                    playerUuid = sender.uniqueId,
                    playerName = sender.name,
                    tokenHash = SessionSecrets.sha256Hex(token),
                    codeHash = SessionSecrets.sha256Hex(code),
                    expiresAt = now + ENROLLMENT_LIFETIME_MS,
                    now = now,
                ).isRight()
            },
        )
        if (!issued) {
            sender.sendRichMessage("<red>Could not start passkey registration. Please try again later.</red>")
            return
        }

        val enrollUrl = "${get<MineAuthConfig>().server.baseUrl.trimEnd('/')}/passkey/enroll"
        val link = "$enrollUrl#token=$token"
        val escapedEnrollUrl = MiniMessage.miniMessage().escapeTags(enrollUrl)
        sender.sendRichMessage(
            "<green>Open this link to register a passkey:</green> " +
                "<yellow><click:open_url:'$link'><hover:show_text:'Open the registration page'>[Register passkey]</hover></click></yellow>"
        )
        sender.sendRichMessage(
            "<gray>On another device, open $escapedEnrollUrl and enter your name and the code </gray>" +
                "<yellow><click:copy_to_clipboard:'${HumanCode.display(code)}'>${HumanCode.display(code)}</click></yellow>"
        )
        sender.sendRichMessage(
            "<gray>The link and code expire in ${ENROLLMENT_LIFETIME_MS / 60_000} minutes. Never share them with anyone.</gray>"
        )
    }

    private companion object {
        // リンクとコードの有効期間
        const val ENROLLMENT_LIFETIME_MS = 15 * 60 * 1000L
    }
}
