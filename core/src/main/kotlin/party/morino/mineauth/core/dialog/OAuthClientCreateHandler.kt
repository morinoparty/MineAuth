package party.morino.mineauth.core.dialog

import arrow.core.Either
import com.github.shynixn.mccoroutine.bukkit.launch
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.TranslatableComponent
import net.kyori.adventure.text.event.ClickEvent
import net.kyori.adventure.text.minimessage.tag.Tag
import net.kyori.adventure.text.minimessage.translation.Argument
import org.bukkit.entity.Player
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import party.morino.mineauth.core.MineAuth
import party.morino.mineauth.core.i18n.Translations.sendTranslated
import party.morino.mineauth.core.i18n.Translations.translate
import party.morino.mineauth.core.model.SigningAlgorithm
import party.morino.mineauth.core.repository.AccountRepository
import party.morino.mineauth.core.repository.ClientType
import party.morino.mineauth.core.repository.OAuthClientCreationResult
import party.morino.mineauth.core.repository.OAuthClientError
import party.morino.mineauth.core.repository.OAuthClientRepository
import party.morino.mineauth.core.utils.RedirectUriValidator

/**
 * OAuthクライアント作成処理を行うハンドラ
 * ダイアログからの入力を受け取り、クライアント作成処理を実行する
 */
object OAuthClientCreateHandler : KoinComponent {
    private val plugin: MineAuth by inject()

    // トークンイントロスペクションの権限を変更するための権限ノード
    // 作成時の選択にも同じノードを要求し、mineauth.client.create だけで権限を自己付与できないようにする
    internal const val INTROSPECTION_PERMISSION = "mineauth.client.introspection"

    // 入力値の拒否理由の翻訳キーの接頭辞
    internal const val VALIDATION_PREFIX = "mineauth.dialog.oauth_client_handler.validation."

    /**
     * クライアント作成を処理する
     * @param player 実行したプレイヤー
     * @param clientName クライアント名
     * @param clientType クライアント種別（"public" or "confidential"）
     * @param redirectUriInput リダイレクトURIの入力値（改行区切りで複数指定できる）
     * @param introspectionAllowed トークンイントロスペクションを許可するか（Confidentialクライアントのみ選択できる）
     * @param idTokenSignedResponseAlg ID Tokenの署名アルゴリズム（"RS256" or "ES256"）
     */
    fun handleCreate(
        player: Player,
        clientName: String,
        clientType: String,
        redirectUriInput: String,
        introspectionAllowed: Boolean,
        idTokenSignedResponseAlg: String
    ) {
        // コルーチンスコープで非同期処理を実行
        plugin.launch {
            // バリデーション（成功時は整形済みのリダイレクトURI一覧を得る）
            val redirectUris = when (
                val validationResult = validate(
                    clientName,
                    clientType,
                    redirectUriInput,
                    introspectionAllowed,
                    // ダイアログの応答はクライアントが組み立てるため、選択肢の表示制御だけに頼らずここで判定する
                    canGrantIntrospection = player.hasPermission(INTROSPECTION_PERMISSION),
                    idTokenSignedResponseAlg = idTokenSignedResponseAlg
                )
            ) {
                is Either.Left -> {
                    // 拒否理由は翻訳キーで返るので、プレイヤーの言語で描画して送る
                    player.sendTranslated(validationResult.value)
                    return@launch
                }
                is Either.Right -> validationResult.value
            }

            // プレイヤーのアカウントを取得または作成
            val accountResult = AccountRepository.getOrCreatePlayerAccount(player.uniqueId)
            val account = when (accountResult) {
                is Either.Left -> {
                    player.sendTranslated("mineauth.dialog.oauth_client_handler.account_fetch_failed")
                    return@launch
                }
                is Either.Right -> accountResult.value
            }

            // クライアントタイプの変換
            val type = ClientType.fromValue(clientType) ?: ClientType.PUBLIC

            // クライアント作成
            val result = OAuthClientRepository.create(
                clientName = clientName,
                clientType = type,
                redirectUris = redirectUris,
                issuerAccountId = account.accountId,
                introspectionAllowed = introspectionAllowed,
                // validateで対応するアルゴリズムであることを確認済み
                idTokenSignedResponseAlg = SigningAlgorithm.fromValue(idTokenSignedResponseAlg) ?: SigningAlgorithm.DEFAULT
            )

            // 結果の表示
            when (result) {
                is Either.Left -> handleError(player, result.value)
                is Either.Right -> handleSuccess(player, result.value)
            }
        }
    }

    /**
     * 入力値のバリデーション
     *
     * @param canGrantIntrospection 実行者がトークンイントロスペクションを許可できるか
     * @param idTokenSignedResponseAlg ID Tokenの署名アルゴリズム（設定済みの署名鍵があるものだけを受け付ける）
     * @return 成功時は整形済みのリダイレクトURI一覧、失敗時は拒否理由の翻訳キーと引数
     */
    internal fun validate(
        clientName: String,
        clientType: String,
        redirectUriInput: String,
        introspectionAllowed: Boolean,
        canGrantIntrospection: Boolean,
        idTokenSignedResponseAlg: String = SigningAlgorithm.DEFAULT.name
    ): Either<TranslatableComponent, List<String>> {
        // クライアント名のチェック
        if (clientName.isBlank()) {
            return Either.Left(Component.translatable(VALIDATION_PREFIX + "name_blank"))
        }
        if (clientName.length > 255) {
            return Either.Left(Component.translatable(VALIDATION_PREFIX + "name_too_long", Argument.numeric("max", 255)))
        }

        // クライアント種別のチェック
        if (ClientType.fromValue(clientType) == null) {
            return Either.Left(Component.translatable(VALIDATION_PREFIX + "invalid_type"))
        }

        // Publicクライアントはイントロスペクションエンドポイントで認証できないため、権限を持てない
        // 黙って無視すると許可したつもりになるので、作成せずに理由を伝える
        if (introspectionAllowed && ClientType.fromValue(clientType) != ClientType.CONFIDENTIAL) {
            return Either.Left(Component.translatable(VALIDATION_PREFIX + "introspection_public"))
        }

        // 許可するコマンドと同じ権限ノードを要求する（作成権限だけで個別認可を迂回させない）
        if (introspectionAllowed && !canGrantIntrospection) {
            return Either.Left(
                Component.translatable(
                    VALIDATION_PREFIX + "introspection_permission",
                    Argument.string("permission", INTROSPECTION_PERMISSION)
                )
            )
        }

        // ID Tokenの署名アルゴリズムのチェック（応答はクライアントが組み立てるため、選択肢以外の値も届き得る）
        if (SigningAlgorithm.fromValue(idTokenSignedResponseAlg) == null) {
            return Either.Left(Component.translatable(VALIDATION_PREFIX + "invalid_id_token_alg"))
        }

        // リダイレクトURIのチェック（1件ずつ検証し、拒否理由をそのまま表示する）
        return RedirectUriValidator.parseAndValidate(redirectUriInput).mapLeft { it.translatable() }
    }

    /**
     * エラー時の処理
     */
    private fun handleError(player: Player, error: OAuthClientError) {
        when (error) {
            is OAuthClientError.IssuerAccountNotFound ->
                player.sendTranslated("mineauth.dialog.oauth_client_handler.error.issuer_account_not_found")
            is OAuthClientError.DatabaseError ->
                player.sendTranslated("mineauth.dialog.oauth_client_handler.error.database", Argument.string("message", error.message))
            else -> player.sendTranslated("mineauth.dialog.oauth_client_handler.error.create_failed")
        }
    }

    /**
     * 成功時の処理
     */
    private fun handleSuccess(player: Player, result: OAuthClientCreationResult) {
        player.sendTranslated("mineauth.dialog.oauth_client_handler.success.title")
        player.sendMessage(Component.empty())
        player.sendTranslated("mineauth.dialog.oauth_client_handler.success.client_name", Argument.string("name", result.client.clientName))
        player.sendTranslated(
            "mineauth.dialog.oauth_client_handler.success.client_id",
            Argument.string("id", result.client.clientId),
            // クリックでクライアントIDをコピーさせる（値を含むためArgument.tagで渡す）
            Argument.tag("copy", Tag.styling(ClickEvent.copyToClipboard(result.client.clientId)))
        )

        // Confidentialクライアントの場合はシークレットも表示
        result.clientSecret?.let { secret ->
            player.sendMessage(Component.empty())
            player.sendTranslated("mineauth.dialog.oauth_client_handler.success.secret_warning")
            player.sendTranslated(
                "mineauth.dialog.oauth_client_handler.success.client_secret",
                Argument.string("secret", secret),
                Argument.tag("copy", Tag.styling(ClickEvent.copyToClipboard(secret)))
            )
        }

        player.sendMessage(Component.empty())
        player.sendTranslated("mineauth.dialog.oauth_client_handler.success.redirect_uris_header")
        result.client.redirectUris.forEach { uri ->
            player.sendTranslated("mineauth.dialog.oauth_client_handler.success.redirect_uri_line", Argument.string("uri", uri))
        }
        player.sendTranslated("mineauth.dialog.oauth_client_handler.success.client_type", Argument.string("type", result.client.clientType.value))

        // 権限を持てるのはConfidentialクライアントだけなので、Publicクライアントには表示しない
        if (result.client.clientType == ClientType.CONFIDENTIAL) {
            val stateKey = if (result.client.introspectionAllowed) "mineauth.dialog.oauth_client_handler.success.state_allowed" else "mineauth.dialog.oauth_client_handler.success.state_denied"
            player.sendTranslated(
                "mineauth.dialog.oauth_client_handler.success.introspection",
                Argument.component("state", player.translate(stateKey))
            )
        }
    }
}
