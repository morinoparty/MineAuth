package party.morino.mineauth.core.dialog

import io.papermc.paper.dialog.Dialog
import io.papermc.paper.registry.data.dialog.ActionButton
import io.papermc.paper.registry.data.dialog.DialogBase
import io.papermc.paper.registry.data.dialog.action.DialogAction
import io.papermc.paper.registry.data.dialog.body.DialogBody
import io.papermc.paper.registry.data.dialog.input.DialogInput
import io.papermc.paper.registry.data.dialog.input.SingleOptionDialogInput
import io.papermc.paper.registry.data.dialog.input.TextDialogInput
import io.papermc.paper.registry.data.dialog.type.DialogType
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.event.ClickCallback
import org.bukkit.entity.Player
import party.morino.mineauth.core.i18n.Translations.translate
import party.morino.mineauth.core.model.SigningAlgorithm

/**
 * OAuthクライアント作成ダイアログ
 * プレイヤーにフォームを表示し、入力を受け付ける
 */

object OAuthClientCreateDialog {
    // 入力フィールドのキー定数
    private const val KEY_CLIENT_NAME = "client_name"
    private const val KEY_CLIENT_TYPE = "client_type"
    private const val KEY_REDIRECT_URI = "redirect_uri"
    private const val KEY_INTROSPECTION_ALLOWED = "introspection_allowed"
    private const val KEY_ID_TOKEN_ALG = "id_token_signed_response_alg"

    // 入力フィールドの幅
    private const val INPUT_WIDTH_NAME = 300
    private const val INPUT_WIDTH_TYPE = 300
    private const val INPUT_WIDTH_URI = 300

    // 入力フィールドの最大長
    private const val MAX_LENGTH_NAME = 64
    // 複数URIを改行区切りで入力するため、1件分より長くしておく
    private const val MAX_LENGTH_URI = 2048

    // リダイレクトURI入力欄の行数と高さ（複数URIを1行に1つずつ入力する）
    private const val MAX_LINES_URI = 8
    private const val HEIGHT_URI = 96

    /**
     * ダイアログを表示する
     * @param player 表示対象のプレイヤー
     */
    fun show(player: Player) {
        val dialog = Dialog.create { factory ->
            factory.empty()
                .base(
                    DialogBase.builder(player.translate("mineauth.dialog.oauth_client_create.title"))
                        .canCloseWithEscape(true)
                        .body(
                            listOf(
                                DialogBody.plainMessage(
                                        player.translate("mineauth.dialog.oauth_client_create.body")
                                )
                            )
                        )
                        .inputs(buildInputs(player))
                        .build()
                )
                .type(
                    DialogType.confirmation(
                        // 作成ボタン
                        buildCreateButton(player),
                        // キャンセルボタン
                        buildCancelButton(player)
                    )
                )
        }

        player.showDialog(dialog)
    }

    /**
     * 入力フィールドを構築する
     *
     * @param player 表示対象のプレイヤー（権限に応じて表示する入力を変える）
     */
    private fun buildInputs(player: Player): List<DialogInput> {
        val commonInputs = listOf<DialogInput>(
            // クライアント名（テキスト入力）
            DialogInput.text(KEY_CLIENT_NAME, player.translate("mineauth.dialog.oauth_client_create.input.client_name"))
                .width(INPUT_WIDTH_NAME)
                .initial("")
                .maxLength(MAX_LENGTH_NAME)
                .build(),

            // クライアント種別（単一選択）
            DialogInput.singleOption(
                KEY_CLIENT_TYPE,
                player.translate("mineauth.dialog.oauth_client_create.input.client_type"),
                listOf(
                    SingleOptionDialogInput.OptionEntry.create(
                        "public",
                        player.translate("mineauth.dialog.oauth_client_create.input.client_type_public"),
                        true // 初期選択
                    ),
                    SingleOptionDialogInput.OptionEntry.create(
                        "confidential",
                        player.translate("mineauth.dialog.oauth_client_create.input.client_type_confidential"),
                        false
                    )
                )
            ).width(INPUT_WIDTH_TYPE).build(),

            // リダイレクトURI（テキスト入力）
            // 複数登録できるよう複数行入力にし、1行に1つのURIを書いてもらう
            DialogInput.text(KEY_REDIRECT_URI, player.translate("mineauth.dialog.oauth_client_create.input.redirect_uri"))
                .width(INPUT_WIDTH_URI)
                .initial("http://localhost:8080/callback")
                .maxLength(MAX_LENGTH_URI)
                .multiline(TextDialogInput.MultilineOptions.create(MAX_LINES_URI, HEIGHT_URI))
                .build(),

            // ID Tokenの署名アルゴリズム（単一選択、既定はRPとの互換性が高いRS256）
            // アルゴリズム名は翻訳しないため、選択肢の表示にはそのまま使う
            DialogInput.singleOption(
                KEY_ID_TOKEN_ALG,
                player.translate("mineauth.dialog.oauth_client_create.input.id_token_alg"),
                SigningAlgorithm.entries.map { algorithm ->
                    SingleOptionDialogInput.OptionEntry.create(
                        algorithm.name,
                        Component.text(algorithm.name),
                        algorithm == SigningAlgorithm.DEFAULT
                    )
                }
            ).width(INPUT_WIDTH_TYPE).build()
        )

        // 許可する権限を持たないプレイヤーには選択肢を見せない（応答に含まれていてもハンドラーが拒否する）
        if (!player.hasPermission(OAuthClientCreateHandler.INTROSPECTION_PERMISSION)) {
            return commonInputs
        }

        // トークンイントロスペクションの許可（既定はオフ。Publicクライアントで選択すると作成時の検証で拒否する）
        return commonInputs + DialogInput.bool(
            KEY_INTROSPECTION_ALLOWED,
            player.translate("mineauth.dialog.oauth_client_create.input.introspection_allowed")
        )
            .initial(false)
            .build()
    }

    /**
     * 作成ボタンを構築する
     */
    private fun buildCreateButton(player: Player): ActionButton {
        return ActionButton.builder(player.translate("mineauth.dialog.oauth_client_create.button.create"))
            .action(
                DialogAction.customClick(
                    { view, _ ->
                        // コールバック内で入力値を取得して処理
                        val clientName = view.getText(KEY_CLIENT_NAME)
                        val clientType = view.getText(KEY_CLIENT_TYPE)
                        val redirectUris = view.getText(KEY_REDIRECT_URI)
                        val introspectionAllowed = view.getBoolean(KEY_INTROSPECTION_ALLOWED)
                        val idTokenSignedResponseAlg = view.getText(KEY_ID_TOKEN_ALG)

                        // 非同期で作成処理を実行
                        OAuthClientCreateHandler.handleCreate(
                            player,
                            clientName ?: "",
                            clientType ?: "public",
                            redirectUris ?: "",
                            introspectionAllowed ?: false,
                            idTokenSignedResponseAlg ?: SigningAlgorithm.DEFAULT.name
                        )
                    },
                    ClickCallback.Options.builder()
                        .uses(1) // 1回のみ使用可能
                        .lifetime(ClickCallback.DEFAULT_LIFETIME)
                        .build()
                )
            )
            .build()
    }

    /**
     * キャンセルボタンを構築する
     */
    private fun buildCancelButton(player: Player): ActionButton {
        return ActionButton.builder(player.translate("mineauth.dialog.oauth_client_create.button.cancel"))
            .build()
    }
}
