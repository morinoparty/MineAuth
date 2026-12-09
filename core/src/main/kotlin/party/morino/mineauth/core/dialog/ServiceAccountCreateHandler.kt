package party.morino.mineauth.core.dialog

import arrow.core.Either
import com.github.shynixn.mccoroutine.bukkit.launch
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.event.ClickEvent
import net.kyori.adventure.text.minimessage.tag.Tag
import net.kyori.adventure.text.minimessage.translation.Argument
import org.bukkit.entity.Player
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import party.morino.mineauth.core.MineAuth
import party.morino.mineauth.core.i18n.Translations.sendTranslated
import party.morino.mineauth.core.repository.AccountError
import party.morino.mineauth.core.repository.AccountRepository
import party.morino.mineauth.core.repository.AccountType

/**
 * サービスアカウント作成処理を行うハンドラ
 * ダイアログからの入力を受け取り、サービスアカウント作成処理を実行する
 */
object ServiceAccountCreateHandler : KoinComponent {
    private const val KEY_PREFIX = "mineauth.dialog.service_account_handler."

    private val plugin: MineAuth by inject()

    // サービス名の許可パターン（英数字、ハイフン、アンダースコア）
    private val SERVICE_NAME_PATTERN = Regex("^[a-zA-Z0-9_-]+$")

    /**
     * サービスアカウント作成を処理する
     * @param player 実行したプレイヤー
     * @param serviceName サービス名
     */
    fun handleCreate(
        player: Player,
        serviceName: String
    ) {
        // コルーチンスコープで非同期処理を実行
        plugin.launch {
            // バリデーション
            val validationResult = validate(serviceName)
            if (validationResult is Either.Left) {
                // 値は翻訳キーなので、そのまま翻訳して表示する
                player.sendTranslated(validationResult.value)
                return@launch
            }

            // サービスアカウント作成
            val result = AccountRepository.create(AccountType.SERVICE, serviceName)

            // 結果の表示
            when (result) {
                is Either.Left -> handleError(player, result.value)
                is Either.Right -> handleSuccess(player, result.value.identifier)
            }
        }
    }

    /**
     * 入力値のバリデーション
     * @return 失敗時は表示する翻訳キー
     */
    private fun validate(serviceName: String): Either<String, Unit> {
        // サービス名のチェック
        if (serviceName.isBlank()) {
            return Either.Left(KEY_PREFIX + "validation.blank")
        }
        if (serviceName.length > 64) {
            return Either.Left(KEY_PREFIX + "validation.too_long")
        }
        if (!SERVICE_NAME_PATTERN.matches(serviceName)) {
            return Either.Left(KEY_PREFIX + "validation.invalid_characters")
        }

        return Either.Right(Unit)
    }

    /**
     * エラー時の処理
     */
    private fun handleError(player: Player, error: AccountError) {
        when (error) {
            is AccountError.AlreadyExists ->
                player.sendTranslated(KEY_PREFIX + "error.already_exists")
            is AccountError.DatabaseError ->
                // 例外メッセージは利用者入力を含みうるので文字列として渡す
                player.sendTranslated(KEY_PREFIX + "error.database", Argument.string("message", error.message))
            is AccountError.NotFound ->
                player.sendTranslated(KEY_PREFIX + "error.not_found")
        }
    }

    /**
     * 成功時の処理
     */
    private fun handleSuccess(player: Player, serviceName: String) {
        player.sendTranslated(KEY_PREFIX + "success.created")
        player.sendMessage(Component.empty())
        player.sendTranslated(KEY_PREFIX + "success.service_name", Argument.string("name", serviceName))
        player.sendMessage(Component.empty())
        // コマンド候補のクリックは値を含むためタグとして渡す
        player.sendTranslated(
            KEY_PREFIX + "success.token_hint",
            Argument.string("name", serviceName),
            Argument.tag("suggest", Tag.styling(ClickEvent.suggestCommand("/ma service token $serviceName")))
        )
    }
}
