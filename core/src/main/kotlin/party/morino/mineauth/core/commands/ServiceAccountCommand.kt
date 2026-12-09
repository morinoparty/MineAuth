package party.morino.mineauth.core.commands

import arrow.core.Either
import net.kyori.adventure.text.event.ClickEvent
import net.kyori.adventure.text.minimessage.tag.Tag
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player
import org.incendo.cloud.annotations.Argument
import org.incendo.cloud.annotations.Command
import org.koin.core.component.KoinComponent
import org.koin.core.component.get
import org.incendo.cloud.annotations.Permission
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.minimessage.translation.Argument as TranslationArgument
import party.morino.mineauth.core.dialog.ServiceAccountCreateDialog
import party.morino.mineauth.core.file.data.JWTConfigData
import party.morino.mineauth.core.file.utils.JwtProvider
import party.morino.mineauth.core.i18n.Translations.sendTranslated
import party.morino.mineauth.core.i18n.Translations.translate
import party.morino.mineauth.core.model.ServiceName
import party.morino.mineauth.core.model.TokenKind
import party.morino.mineauth.core.repository.AccountError
import party.morino.mineauth.core.repository.AccountRepository
import party.morino.mineauth.core.repository.AccountType
import party.morino.mineauth.core.repository.ServiceAccountTokenRepository
import java.security.MessageDigest
import java.util.*

/**
 * サービスアカウント管理コマンド
 * サービスアカウントの作成・一覧表示・削除・トークン発行を行う
 */
@Command("mineauth|ma")
class ServiceAccountCommand : KoinComponent {

    // サービスアカウントトークンの有効期間（1年）
    private val TOKEN_LIFETIME_MS = 365L * 24 * 3600 * 1000

    /**
     * サービスアカウント作成ダイアログを表示するコマンド
     * プレイヤーのみ実行可能
     */
    @Command("service create")
    @Permission("mineauth.service.create")
    fun createService(sender: CommandSender) {
        // プレイヤーチェック
        if (sender !is Player) {
            sender.sendTranslated("mineauth.common.player_only")
            return
        }

        // ダイアログを表示
        ServiceAccountCreateDialog.show(sender)
    }

    /**
     * 登録されているサービスアカウント一覧を表示する
     */
    @Command("service list")
    @Permission("mineauth.service.list")
    suspend fun listServices(sender: CommandSender) {
        val result = AccountRepository.findAllServiceAccounts()

        when (result) {
            is Either.Left -> {
                sender.sendTranslated("mineauth.command.service_account.list.failed")
            }
            is Either.Right -> {
                val accounts = result.value
                if (accounts.isEmpty()) {
                    sender.sendTranslated("mineauth.command.service_account.list.empty")
                    return
                }

                sender.sendTranslated("mineauth.command.service_account.list.header")
                sender.sendTranslated("mineauth.command.service_account.list.total", TranslationArgument.numeric("count", accounts.size))
                sender.sendMessage(Component.empty())

                accounts.forEach { account ->
                    // 識別子はユーザー入力のため文字列として渡す
                    sender.sendTranslated(
                        "mineauth.command.service_account.list.entry",
                        TranslationArgument.string("identifier", account.identifier),
                        TranslationArgument.string("id", account.accountId.toString())
                    )
                }
            }
        }
    }

    /**
     * 指定されたサービスアカウントの詳細情報を表示する
     */
    @Command("service info <name>")
    @Permission("mineauth.service.info")
    suspend fun serviceInfo(
        sender: CommandSender,
        @Argument("name") name: ServiceName
    ) {
        val result = AccountRepository.findByIdentifier(AccountType.SERVICE, name.value)

        when (result) {
            is Either.Left -> {
                when (result.value) {
                    is AccountError.NotFound ->
                        sender.sendTranslated("mineauth.command.service_account.info.not_found", TranslationArgument.string("name", name.value))
                    else ->
                        sender.sendTranslated("mineauth.command.service_account.info.failed")
                }
            }
            is Either.Right -> {
                val account = result.value
                sender.sendTranslated("mineauth.command.service_account.info.header")
                sender.sendMessage(Component.empty())
                sender.sendTranslated("mineauth.command.service_account.info.name", TranslationArgument.string("name", account.identifier))
                // クリックでアカウントIDをコピーする装飾（値を含むためタグとして渡す）
                sender.sendTranslated(
                    "mineauth.command.service_account.info.account_id",
                    TranslationArgument.string("id", account.accountId.toString()),
                    TranslationArgument.tag("copy", Tag.styling(ClickEvent.copyToClipboard(account.accountId.toString())))
                )

                // トークン情報を取得
                val tokensResult = ServiceAccountTokenRepository.findByAccountId(account.accountId)
                if (tokensResult is Either.Right) {
                    val tokens = tokensResult.value
                    val activeTokens = tokens.filter { !it.revoked }
                    sender.sendTranslated("mineauth.command.service_account.info.token_count", TranslationArgument.numeric("count", activeTokens.size))
                    activeTokens.forEach { token ->
                        val lastUsed = token.lastUsedAt?.toString()?.let(Component::text)
                            ?: sender.translate("mineauth.command.service_account.info.never_used")
                        sender.sendTranslated("mineauth.command.service_account.info.token_id", TranslationArgument.string("id", token.tokenId.toString()))
                        sender.sendTranslated("mineauth.command.service_account.info.token_last_used", TranslationArgument.component("last_used", lastUsed))
                    }
                }
            }
        }
    }

    /**
     * 指定されたサービスアカウントを削除する
     * 関連する全トークンも失効させる
     */
    @Command("service delete <name>")
    @Permission("mineauth.service.delete")
    suspend fun deleteService(
        sender: CommandSender,
        @Argument("name") name: ServiceName
    ) {
        // まずアカウントを取得してIDを確認
        val accountResult = AccountRepository.findByIdentifier(AccountType.SERVICE, name.value)
        when (accountResult) {
            is Either.Left -> {
                sender.sendTranslated("mineauth.command.service_account.delete.not_found", TranslationArgument.string("name", name.value))
                return
            }
            is Either.Right -> {
                val account = accountResult.value

                // 関連する全トークン行を物理削除（FK制約違反を回避）
                ServiceAccountTokenRepository.deleteByAccountId(account.accountId)

                // アカウントを削除
                val deleteResult = AccountRepository.deleteByIdentifier(AccountType.SERVICE, name.value)
                when (deleteResult) {
                    is Either.Left -> {
                        sender.sendTranslated("mineauth.command.service_account.delete.failed")
                    }
                    is Either.Right -> {
                        sender.sendTranslated("mineauth.command.service_account.delete.success", TranslationArgument.string("name", name.value))
                    }
                }
            }
        }
    }

    /**
     * サービスアカウントのトークンを生成・再生成する
     * 既存のトークンがあれば失効させ、新しいトークンを発行する
     */
    @Command("service token <name>")
    @Permission("mineauth.service.token")
    suspend fun generateToken(
        sender: CommandSender,
        @Argument("name") name: ServiceName
    ) {
        // アカウントを取得
        val accountResult = AccountRepository.findByIdentifier(AccountType.SERVICE, name.value)
        val account = when (accountResult) {
            is Either.Left -> {
                sender.sendTranslated("mineauth.command.service_account.token.not_found", TranslationArgument.string("name", name.value))
                return
            }
            is Either.Right -> accountResult.value
        }

        // 新しいトークンを生成
        val jwtConfigData: JWTConfigData = get()
        val tokenId = UUID.randomUUID().toString()
        val now = Date()

        // JwtProviderのキャッシュ済みアルゴリズムを使用して署名
        val token = JwtProvider.newToken(TokenKind.SERVICE)
            .withIssuer(jwtConfigData.issuer)
            .withExpiresAt(Date(now.time + TOKEN_LIFETIME_MS))
            .withIssuedAt(now)
            .withJWTId(tokenId)
            .withClaim("account_id", account.accountId)
            .withClaim("account_type", "service")
            .withClaim("identifier", account.identifier)
            .sign(JwtProvider.algorithm)

        // トークンハッシュを計算してDBに保存
        val tokenHash = sha256(token)
        val createdBy = if (sender is Player) sender.uniqueId.toString() else "console"

        // 既存トークンの失効と新規トークンの保存を一括で行う
        // create失敗時に既存トークンだけ失効する事態を防ぐ
        val saveResult = ServiceAccountTokenRepository.revokeAndCreate(
            accountId = account.accountId,
            tokenId = tokenId,
            tokenHash = tokenHash,
            createdBy = createdBy
        )

        when (saveResult) {
            is Either.Left -> {
                sender.sendTranslated("mineauth.command.service_account.token.save_failed")
            }
            is Either.Right -> {
                sender.sendTranslated("mineauth.command.service_account.token.issued")
                sender.sendMessage(Component.empty())
                sender.sendTranslated("mineauth.command.service_account.token.warning")
                // クリックでトークン全体をコピーする装飾（表示は先頭20文字のみ）
                sender.sendTranslated(
                    "mineauth.command.service_account.token.value",
                    TranslationArgument.string("token", "${token.take(20)}..."),
                    TranslationArgument.tag("copy", Tag.styling(ClickEvent.copyToClipboard(token)))
                )
            }
        }
    }

    /**
     * 文字列のSHA-256ハッシュを計算する
     */
    private fun sha256(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val hash = digest.digest(input.toByteArray(Charsets.UTF_8))
        return hash.joinToString("") { "%02x".format(it) }
    }
}
