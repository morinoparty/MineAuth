package party.morino.mineauth.core.commands

import arrow.core.Either
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.ComponentLike
import net.kyori.adventure.text.event.ClickEvent
import net.kyori.adventure.text.minimessage.tag.Tag
import net.kyori.adventure.text.minimessage.translation.Argument as MessageArgument
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player
import org.incendo.cloud.annotations.Argument
import org.incendo.cloud.annotations.Command
import org.incendo.cloud.annotations.Permission
import org.incendo.cloud.annotation.specifier.Greedy
import party.morino.mineauth.core.dialog.OAuthClientCreateDialog
import party.morino.mineauth.core.dialog.OAuthClientCreateHandler
import party.morino.mineauth.core.i18n.Translations.sendTranslated
import party.morino.mineauth.core.i18n.Translations.translate
import party.morino.mineauth.core.model.ClientId
import party.morino.mineauth.core.model.SigningAlgorithm
import party.morino.mineauth.core.repository.ClientType
import party.morino.mineauth.core.repository.OAuthClientData
import party.morino.mineauth.core.repository.OAuthClientError
import party.morino.mineauth.core.repository.OAuthClientRepository
import party.morino.mineauth.core.utils.RedirectUriValidator

/**
 * OAuthクライアント管理コマンド
 * クライアントの作成・一覧表示・削除などを行う
 */
@Command("mineauth|ma")
class OAuthClientCommand {

    /**
     * OAuthクライアント作成ダイアログを表示するコマンド
     * プレイヤーのみ実行可能
     */
    @Command("client create")
    @Permission("mineauth.client.create")
    fun createClient(sender: CommandSender) {
        // プレイヤーチェック
        if (sender !is Player) {
            sender.sendTranslated("mineauth.common.player_only")
            return
        }

        // ダイアログを表示
        OAuthClientCreateDialog.show(sender)
    }

    /**
     * 登録されているOAuthクライアント一覧を表示する
     */
    @Command("client list")
    @Permission("mineauth.client.list")
    suspend fun listClients(sender: CommandSender) {
        val result = OAuthClientRepository.findAll()

        when (result) {
            is Either.Left -> {
                sender.sendTranslated("mineauth.command.oauth_client.list.fetch_failed")
            }
            is Either.Right -> {
                val clients = result.value
                if (clients.isEmpty()) {
                    sender.sendTranslated("mineauth.command.oauth_client.list.empty")
                    return
                }

                sender.sendTranslated("mineauth.command.oauth_client.list.header")
                sender.sendTranslated("mineauth.command.oauth_client.list.total", MessageArgument.numeric("count", clients.size))
                sender.sendMessage(Component.empty())

                clients.forEach { client ->
                    // クライアントIDをクリックでコピー可能に
                    sender.sendTranslated(
                        "mineauth.command.oauth_client.list.entry",
                        MessageArgument.string("name", client.clientName),
                        MessageArgument.string("type", client.clientType.value)
                    )
                    sender.sendTranslated(
                        "mineauth.command.oauth_client.list.entry_id",
                        MessageArgument.string("id", client.clientId),
                        copyTag(client.clientId)
                    )
                }
            }
        }
    }

    /**
     * 指定されたOAuthクライアントの詳細情報を表示する
     */
    @Command("client info <clientId>")
    @Permission("mineauth.client.info")
    suspend fun clientInfo(
        sender: CommandSender,
        @Argument("clientId") clientId: ClientId
    ) {
        val result = OAuthClientRepository.findById(clientId.value)

        when (result) {
            is Either.Left -> {
                when (result.value) {
                    is OAuthClientError.NotFound ->
                        sender.sendTranslated("mineauth.command.oauth_client.not_found", MessageArgument.string("id", clientId.value))
                    else ->
                        sender.sendTranslated("mineauth.command.oauth_client.info.fetch_failed")
                }
            }
            is Either.Right -> {
                val client = result.value
                sender.sendTranslated("mineauth.command.oauth_client.info.header")
                sender.sendMessage(Component.empty())
                sender.sendTranslated("mineauth.command.oauth_client.info.name", MessageArgument.string("name", client.clientName))
                sender.sendTranslated(
                    "mineauth.command.oauth_client.info.id",
                    MessageArgument.string("id", client.clientId),
                    copyTag(client.clientId)
                )
                sender.sendTranslated("mineauth.command.oauth_client.info.type", MessageArgument.string("type", client.clientType.value))
                sender.sendTranslated("mineauth.command.oauth_client.info.redirect_uris")
                client.redirectUris.forEach { uri -> sendRedirectUriLine(sender, uri) }
                sender.sendTranslated(
                    "mineauth.command.oauth_client.info.introspection",
                    MessageArgument.component("state", introspectionStateLabel(sender, client))
                )
                sender.sendTranslated(
                    "mineauth.command.oauth_client.info.id_token_alg",
                    MessageArgument.string("alg", client.idTokenSignedResponseAlg.name)
                )
                sender.sendTranslated("mineauth.command.oauth_client.info.created_at", MessageArgument.string("time", client.createdAt.toString()))
                sender.sendTranslated("mineauth.command.oauth_client.info.updated_at", MessageArgument.string("time", client.updatedAt.toString()))
            }
        }
    }

    /**
     * 指定されたOAuthクライアントを削除する
     */
    @Command("client delete <clientId>")
    @Permission("mineauth.client.delete")
    suspend fun deleteClient(
        sender: CommandSender,
        @Argument("clientId") clientId: ClientId
    ) {
        // 削除前に存在確認と名前取得
        val existingResult = OAuthClientRepository.findById(clientId.value)
        val clientName = when (existingResult) {
            is Either.Right -> existingResult.value.clientName
            else -> clientId.value
        }

        val result = OAuthClientRepository.delete(clientId.value)

        when (result) {
            is Either.Left -> {
                when (result.value) {
                    is OAuthClientError.NotFound ->
                        sender.sendTranslated("mineauth.command.oauth_client.not_found", MessageArgument.string("id", clientId.value))
                    else ->
                        sender.sendTranslated("mineauth.command.oauth_client.delete.failed")
                }
            }
            is Either.Right -> {
                sender.sendTranslated("mineauth.command.oauth_client.delete.success", MessageArgument.string("name", clientName))
            }
        }
    }

    /**
     * Confidentialクライアントのシークレットを再生成する
     */
    @Command("client regenerate-secret <clientId>")
    @Permission("mineauth.client.regenerate")
    suspend fun regenerateSecret(
        sender: CommandSender,
        @Argument("clientId") clientId: ClientId
    ) {
        val result = OAuthClientRepository.resetClientSecret(clientId.value)

        when (result) {
            is Either.Left -> {
                when (result.value) {
                    is OAuthClientError.NotFound ->
                        sender.sendTranslated("mineauth.command.oauth_client.not_found", MessageArgument.string("id", clientId.value))
                    is OAuthClientError.InvalidCredentials ->
                        sender.sendTranslated("mineauth.command.oauth_client.regenerate_secret.public_client")
                    else ->
                        sender.sendTranslated("mineauth.command.oauth_client.regenerate_secret.failed")
                }
            }
            is Either.Right -> {
                val newSecret = result.value
                sender.sendTranslated("mineauth.command.oauth_client.regenerate_secret.success")
                sender.sendMessage(Component.empty())
                sender.sendTranslated("mineauth.command.oauth_client.regenerate_secret.warning")
                sender.sendTranslated(
                    "mineauth.command.oauth_client.regenerate_secret.new_secret",
                    MessageArgument.string("secret", newSecret),
                    copyTag(newSecret)
                )
            }
        }
    }

    /**
     * Confidentialクライアントにトークンイントロスペクションを許可する
     * 変更は次のリクエストから有効になる（クライアント認証のたびにDBから読み直すため）
     */
    @Command("client introspection allow <clientId>")
    @Permission(OAuthClientCreateHandler.INTROSPECTION_PERMISSION)
    suspend fun allowIntrospection(
        sender: CommandSender,
        @Argument("clientId") clientId: ClientId
    ) {
        updateIntrospectionAllowed(sender, clientId, allowed = true)
    }

    /**
     * Confidentialクライアントのトークンイントロスペクションを拒否する
     * 変更は次のリクエストから有効になる（クライアント認証のたびにDBから読み直すため）
     */
    @Command("client introspection deny <clientId>")
    @Permission(OAuthClientCreateHandler.INTROSPECTION_PERMISSION)
    suspend fun denyIntrospection(
        sender: CommandSender,
        @Argument("clientId") clientId: ClientId
    ) {
        updateIntrospectionAllowed(sender, clientId, allowed = false)
    }

    /**
     * ID Tokenの署名アルゴリズム（id_token_signed_response_alg）を変更する
     * アルゴリズムは列挙として解析するため、対応していない値はコマンドの解析時点で拒否される
     * 変更は次のトークン発行から有効になる（トークンエンドポイントがクライアントをDBから読み直すため）
     */
    @Command("client id-token-alg <clientId> <algorithm>")
    @Permission("mineauth.client.id_token_alg")
    suspend fun setIdTokenSignedResponseAlg(
        sender: CommandSender,
        @Argument("clientId") clientId: ClientId,
        @Argument("algorithm") algorithm: SigningAlgorithm
    ) {
        when (val result = OAuthClientRepository.setIdTokenSignedResponseAlg(clientId.value, algorithm)) {
            is Either.Left -> when (result.value) {
                is OAuthClientError.NotFound ->
                    sender.sendTranslated("mineauth.command.oauth_client.not_found", MessageArgument.string("id", clientId.value))
                else ->
                    sender.sendTranslated("mineauth.command.oauth_client.id_token_alg.update_failed")
            }
            is Either.Right -> sender.sendTranslated(
                "mineauth.command.oauth_client.id_token_alg.updated",
                MessageArgument.string("name", result.value.clientName),
                MessageArgument.string("alg", algorithm.name)
            )
        }
    }

    /**
     * トークンイントロスペクションの利用権限を更新し、結果を通知する共通処理
     *
     * @param sender 実行者（結果を通知する）
     * @param clientId 対象クライアント
     * @param allowed 許可する場合true
     */
    private suspend fun updateIntrospectionAllowed(
        sender: CommandSender,
        clientId: ClientId,
        allowed: Boolean
    ) {
        val result = OAuthClientRepository.setIntrospectionAllowed(clientId.value, allowed)

        when (result) {
            is Either.Left -> {
                when (result.value) {
                    is OAuthClientError.NotFound ->
                        sender.sendTranslated("mineauth.command.oauth_client.not_found", MessageArgument.string("id", clientId.value))
                    is OAuthClientError.InvalidCredentials ->
                        sender.sendTranslated("mineauth.command.oauth_client.introspection.public_client")
                    else ->
                        sender.sendTranslated("mineauth.command.oauth_client.introspection.update_failed")
                }
            }
            is Either.Right -> {
                val key = if (allowed) "mineauth.command.oauth_client.introspection.allowed" else "mineauth.command.oauth_client.introspection.denied"
                sender.sendTranslated(key, MessageArgument.string("name", result.value.clientName))
            }
        }
    }

    /**
     * client info に表示するトークンイントロスペクションの権限の状態を返す
     *
     * @param sender 表示先（言語の決定に使う）
     * @param client 対象クライアント
     * @return 表示用のコンポーネント
     */
    private fun introspectionStateLabel(sender: CommandSender, client: OAuthClientData): Component = when {
        // Publicクライアントはイントロスペクションエンドポイントで認証できないため、権限の対象にならない
        client.clientType != ClientType.CONFIDENTIAL -> sender.translate("mineauth.command.oauth_client.info.introspection_state.not_applicable")
        client.introspectionAllowed -> sender.translate("mineauth.command.oauth_client.info.introspection_state.allowed")
        else -> sender.translate("mineauth.command.oauth_client.info.introspection_state.denied")
    }

    /**
     * クリックでコピーできる装飾タグを作る（値を含むクリックは翻訳文中に直接書けないため）
     *
     * @param value コピーさせる値
     * @return 翻訳文の <copy>…</copy> で参照できる引数
     */
    private fun copyTag(value: String): ComponentLike =
        MessageArgument.tag("copy", Tag.styling(ClickEvent.copyToClipboard(value)))

    /**
     * リダイレクトURIを1行で表示する
     */
    private fun sendRedirectUriLine(sender: CommandSender, uri: String) {
        sender.sendTranslated("mineauth.command.oauth_client.redirect.item", MessageArgument.string("uri", uri))
    }

    /**
     * OAuthクライアントにリダイレクトURIを追加する
     * URIには : や / が含まれるため、残りの引数をまとめて1つのURIとして受け取る
     */
    @Command("client redirect add <clientId> <uri>")
    @Permission("mineauth.client.redirect")
    suspend fun addRedirectUri(
        sender: CommandSender,
        @Argument("clientId") clientId: ClientId,
        @Argument("uri") @Greedy uri: String
    ) {
        updateRedirectUris(sender, clientId) { current ->
            // 既に登録済みなら一覧を変えずにエラーにする
            if (uri in current) {
                Either.Left(sender.translate("mineauth.command.oauth_client.redirect.already_registered", MessageArgument.string("uri", uri)))
            } else {
                // 追加するURIだけを検証する（以前の規則で登録された値が残っていても追加できるようにする）
                RedirectUriValidator.validateAddition(current, uri.trim()).mapLeft {
                    // 拒否理由は翻訳キーで受け取り、実行者の言語で描画する
                    sender.translate(it.translatable())
                }
            }
        }
    }

    /**
     * OAuthクライアントからリダイレクトURIを削除する
     * 認可できないクライアントが生まれないよう、最後の1件は削除できない
     */
    @Command("client redirect remove <clientId> <uri>")
    @Permission("mineauth.client.redirect")
    suspend fun removeRedirectUri(
        sender: CommandSender,
        @Argument("clientId") clientId: ClientId,
        @Argument("uri") @Greedy uri: String
    ) {
        updateRedirectUris(sender, clientId) { current ->
            when {
                uri !in current -> Either.Left(sender.translate("mineauth.command.oauth_client.redirect.not_registered", MessageArgument.string("uri", uri)))
                current.size == 1 -> Either.Left(sender.translate("mineauth.command.oauth_client.redirect.last_uri"))
                else -> Either.Right(current - uri)
            }
        }
    }

    /**
     * リダイレクトURIの一覧を読み出し、変更して保存する共通処理
     *
     * @param sender 実行者（結果を通知する）
     * @param clientId 対象クライアント
     * @param transform 現在の一覧から新しい一覧を作る関数（失敗時は翻訳済みのエラーメッセージ）
     */
    private suspend fun updateRedirectUris(
        sender: CommandSender,
        clientId: ClientId,
        transform: (List<String>) -> Either<Component, List<String>>
    ) {
        val client = when (val found = OAuthClientRepository.findById(clientId.value)) {
            is Either.Left -> {
                sender.sendTranslated("mineauth.command.oauth_client.not_found", MessageArgument.string("id", clientId.value))
                return
            }
            is Either.Right -> found.value
        }

        val newUris = when (val transformed = transform(client.redirectUris)) {
            is Either.Left -> {
                // 拒否理由は翻訳済み（入力されたURIはArgument.stringで渡しているためタグとして解釈されない）
                sender.sendMessage(transformed.value)
                return
            }
            is Either.Right -> transformed.value
        }

        when (val updated = OAuthClientRepository.update(clientId.value, redirectUris = newUris)) {
            is Either.Left -> sender.sendTranslated("mineauth.command.oauth_client.redirect.update_failed")
            is Either.Right -> {
                sender.sendTranslated("mineauth.command.oauth_client.redirect.updated", MessageArgument.string("name", updated.value.clientName))
                updated.value.redirectUris.forEach { uri -> sendRedirectUriLine(sender, uri) }
            }
        }
    }
}
