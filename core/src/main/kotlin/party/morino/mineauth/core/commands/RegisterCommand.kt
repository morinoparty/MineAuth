package party.morino.mineauth.core.commands

import net.kyori.adventure.text.event.ClickEvent
import net.kyori.adventure.text.event.HoverEvent
import net.kyori.adventure.text.minimessage.tag.Tag
import net.kyori.adventure.text.minimessage.translation.Argument
import org.bukkit.Bukkit
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player
import org.incendo.cloud.annotations.Command
import org.koin.core.component.KoinComponent
import org.koin.core.component.get
import party.morino.mineauth.api.qr.QrDisplayApi
import party.morino.mineauth.api.qr.QrDisplayMode
import party.morino.mineauth.core.file.data.MineAuthConfig
import party.morino.mineauth.core.i18n.Translations.sendTranslated
import party.morino.mineauth.core.i18n.Translations.translate
import party.morino.mineauth.core.repository.PasskeyEnrollmentRepository
import party.morino.mineauth.core.repository.PasskeyRepository
import party.morino.mineauth.core.web.passkey.HumanCode
import party.morino.mineauth.core.web.session.SessionSecrets
import java.time.Duration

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
            sender.sendTranslated("mineauth.common.player_only")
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
            sender.sendTranslated("mineauth.command.register.start_failed")
            return
        }

        val enrollUrl = "${get<MineAuthConfig>().server.baseUrl.trimEnd('/')}/passkey/enroll"
        // トークンを含むリンクは動的な値なので、タグ引数ではなくTagとして渡す
        val link = "$enrollUrl#token=$token"
        val displayCode = HumanCode.display(code)
        sender.sendTranslated(
            "mineauth.command.register.link",
            Argument.tag(
                "open",
                Tag.styling(
                    ClickEvent.openUrl(link),
                    HoverEvent.showText(sender.translate("mineauth.command.register.link_hover")),
                ),
            ),
        )
        sender.sendTranslated(
            "mineauth.command.register.other_device",
            Argument.string("url", enrollUrl),
            Argument.string("code", displayCode),
            Argument.tag("copy", Tag.styling(ClickEvent.copyToClipboard(displayCode))),
        )
        showQrCode(sender, link)
        sender.sendTranslated(
            "mineauth.command.register.expiry",
            Argument.numeric("minutes", ENROLLMENT_LIFETIME_MS / 60_000),
        )
    }

    /**
     * 登録リンクを QR コードにして画面の端に表示する（スマートフォンのカメラで読み取って登録できる）
     *
     * PacketEvents が無いサーバーでは表示しない。リンクと同じ期限で消え、登録画面でリンクを使ったときにも消える
     *
     * @param player 表示するプレイヤー
     * @param link トークンを含む登録リンク
     */
    private fun showQrCode(player: Player, link: String) {
        val api = QrDisplayApi.get(Bukkit.getServer()) ?: return
        api.show(player, link, QR_DISPLAY_MODE, Duration.ofMillis(ENROLLMENT_LIFETIME_MS))
        player.sendTranslated("mineauth.command.register.qr")
    }

    private companion object {
        // リンクとコードの有効期間
        const val ENROLLMENT_LIFETIME_MS = 15 * 60 * 1000L

        // 登録リンクの QR コードの表示方式
        val QR_DISPLAY_MODE = QrDisplayMode.MAP
    }
}
