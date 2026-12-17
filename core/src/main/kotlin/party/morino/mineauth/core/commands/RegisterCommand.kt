package party.morino.mineauth.core.commands

import net.kyori.adventure.text.event.ClickCallback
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
        offerQrCode(sender, link)
        sender.sendTranslated(
            "mineauth.command.register.expiry",
            Argument.numeric("minutes", ENROLLMENT_LIFETIME_MS / 60_000),
        )
    }

    /**
     * 登録リンクを QR コードで表示するボタンを送る（スマートフォンのカメラで読み取って登録できる）
     *
     * 画面に映った QR コードは周りの人や配信の視聴者にも読み取れるので、自動では表示せず、プレイヤーが押したときだけ表示する。
     * トークンをコマンドの文字列に載せないよう、ボタンはクリックのコールバックにする。
     * PacketEvents が無いサーバーではボタンを出さない。QR コードは押してから [QR_DISPLAY_DURATION] か、リンクの期限のどちらか早いほうで消え、
     * 登録画面でリンクを使ったときにも消える
     *
     * @param player 表示するプレイヤー
     * @param link トークンを含む登録リンク
     */
    private fun offerQrCode(player: Player, link: String) {
        if (QrDisplayApi.get(Bukkit.getServer()) == null) return
        val expiresAt = System.currentTimeMillis() + ENROLLMENT_LIFETIME_MS
        val lifetime = Duration.ofMillis(ENROLLMENT_LIFETIME_MS)
        val callback = ClickEvent.callback(
            {
                val remaining = Duration.ofMillis(expiresAt - System.currentTimeMillis())
                if (!remaining.isNegative) {
                    // 周りの人や配信の視聴者に読まれる時間を減らすため、表示は短くする。消えたらボタンでもう一度出せる
                    val shown = minOf(remaining, QR_DISPLAY_DURATION)
                    QrDisplayApi.get(Bukkit.getServer())?.show(player, link, shown)
                }
            },
            // 消した後にもう一度表示できるよう、回数は制限せず、リンクと同じ期限で無効にする
            ClickCallback.Options.builder().uses(ClickCallback.UNLIMITED_USES).lifetime(lifetime).build(),
        )
        player.sendTranslated(
            "mineauth.command.register.qr",
            Argument.tag(
                "show",
                Tag.styling(callback, HoverEvent.showText(player.translate("mineauth.command.register.qr_hover"))),
            ),
        )
    }

    private companion object {
        // リンクとコードの有効期間
        const val ENROLLMENT_LIFETIME_MS = 15 * 60 * 1000L

        // QR コードを画面に出しておく時間
        val QR_DISPLAY_DURATION: Duration = Duration.ofSeconds(30)
    }
}
