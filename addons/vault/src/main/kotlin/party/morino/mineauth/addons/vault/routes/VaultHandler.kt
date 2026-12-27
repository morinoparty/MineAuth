package party.morino.mineauth.addons.vault.routes

import kotlinx.serialization.Serializable
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer
import net.milkbowl.vault.economy.Economy
import org.bukkit.OfflinePlayer
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import party.morino.mineauth.addons.vault.config.VaultConfig
import party.morino.mineauth.addons.vault.data.RemittanceData
import party.morino.mineauth.api.CallerType
import party.morino.mineauth.api.annotations.Authenticated
import party.morino.mineauth.api.annotations.Body
import party.morino.mineauth.api.annotations.Caller
import party.morino.mineauth.api.annotations.Get
import party.morino.mineauth.api.annotations.PlayerParam
import party.morino.mineauth.api.annotations.Post
import party.morino.mineauth.api.auth.Principal
import party.morino.mineauth.api.http.HttpError
import party.morino.mineauth.api.http.HttpStatus
import java.util.logging.Logger

/**
 * 残高取得のレスポンス
 */
@Serializable
data class BalanceResponse(
    val balance: Double
)

/**
 * 送金結果のレスポンス
 */
@Serializable
data class TransferResponse(
    val message: String,
    val balance: Double,
    val recipient: String,
    val amount: Double
)

/**
 * Vaultの経済機能を提供するハンドラー
 * /api/v1/plugins/vault/ 配下にエンドポイントを提供する
 */
class VaultHandler : KoinComponent {
    private val economy: Economy by inject()
    private val config: VaultConfig by inject()

    companion object {
        private val logger: Logger = Logger.getLogger(VaultHandler::class.java.name)
    }

    /**
     * プレイヤーの残高を取得する
     * GET /balance/{player}
     *
     * ユーザートークンは自分自身のみ、サービストークンは任意のプレイヤーの残高を取得できる
     * （旧TargetPlayerの挙動を維持）
     *
     * @param player 対象プレイヤー（me/UUID/名前で指定）
     * @return 残高を含むレスポンス
     */
    @Get("/balance/{player}")
    @Authenticated(callers = [CallerType.USER, CallerType.SERVICE])
    suspend fun getMyBalance(@PlayerParam("player") player: OfflinePlayer): BalanceResponse {
        val balance = economy.getBalance(player)
        return BalanceResponse(balance = balance)
    }

    /**
     * 他のプレイヤーに送金する
     * POST /send
     *
     * 自分自身の口座からの送金のみを許可するため、ユーザートークンでの呼び出しのみ許可する
     *
     * @param caller 認証済み呼び出し元（送金元プレイヤー）
     * @param data 送金データ（送金先と金額）
     * @return 送金結果のレスポンス
     */
    @Post("/send")
    @Authenticated
    suspend fun sendMoney(
        @Caller caller: Principal.User,
        @Body data: RemittanceData
    ): TransferResponse {
        val player = caller.offlinePlayer
        val target = data.target
        val amount = data.amount

        // セキュリティ: 入力検証を強化
        validateTransferRequest(player, target, amount)

        // 残高チェック（エラーメッセージに残高を含めない）
        val senderBalance = economy.getBalance(player)
        if (senderBalance < amount) {
            throw HttpError(HttpStatus.BAD_REQUEST, "Insufficient balance")
        }

        // 送金処理を実行
        executeTransfer(player, target, amount)
        notifyRecipient(player, target, amount)

        val newBalance = economy.getBalance(player)
        val targetName = target.name ?: target.uniqueId.toString()

        return TransferResponse(
            message = "Successfully sent $amount to $targetName",
            balance = newBalance,
            recipient = targetName,
            amount = amount
        )
    }

    /**
     * 送金リクエストのバリデーション
     * セキュリティ上の検証を一箇所にまとめる
     */
    private fun validateTransferRequest(sender: OfflinePlayer, target: OfflinePlayer, amount: Double) {
        // 金額が有限値であることを確認（NaN/Infinityを拒否）
        if (!amount.isFinite()) {
            throw HttpError(HttpStatus.BAD_REQUEST, "Invalid amount: must be a finite number")
        }

        // 金額が正の値であることを確認
        if (amount <= 0) {
            throw HttpError(HttpStatus.BAD_REQUEST, "Amount must be greater than 0")
        }

        // 金額の上限チェック
        if (amount > config.maxTransferAmount) {
            throw HttpError(
                HttpStatus.BAD_REQUEST,
                "Amount exceeds maximum transfer limit"
            )
        }

        // 自分自身への送金を禁止
        if (sender.uniqueId == target.uniqueId) {
            throw HttpError(HttpStatus.BAD_REQUEST, "Cannot send money to yourself")
        }

        // 送金元の口座存在チェック
        if (!economy.hasAccount(sender)) {
            throw HttpError(HttpStatus.BAD_REQUEST, "Sender account not found")
        }

        // 送金先の口座存在チェック
        if (!economy.hasAccount(target)) {
            throw HttpError(HttpStatus.NOT_FOUND, "Target account not found")
        }
    }

    /**
     * 送金処理を実行する
     * 出金→入金の順で実行し、入金失敗時は返金を試みる
     */
    private fun executeTransfer(sender: OfflinePlayer, target: OfflinePlayer, amount: Double) {
        // 出金処理
        val withdrawResult = economy.withdrawPlayer(sender, amount)
        if (!withdrawResult.transactionSuccess()) {
            logger.warning(
                "Withdraw failed for ${sender.toLogName()}: ${withdrawResult.errorMessage}"
            )
            throw HttpError(HttpStatus.INTERNAL_SERVER_ERROR, "Transaction failed")
        }

        // 入金処理
        val depositResult = economy.depositPlayer(target, amount)
        if (!depositResult.transactionSuccess()) {
            // 入金失敗時は返金を試みる
            logger.severe(
                "Deposit failed for ${target.toLogName()} after successful withdraw from ${sender.toLogName()}. " +
                    "Amount: $amount. Error: ${depositResult.errorMessage}"
            )

            val refundResult = economy.depositPlayer(sender, amount)
            if (!refundResult.transactionSuccess()) {
                // 返金も失敗した場合は重大エラーとしてログに記録
                logger.severe(
                    "CRITICAL: Refund failed for ${sender.toLogName()}. " +
                        "Amount: $amount. Manual intervention required!"
                )
            } else {
                logger.info("Refund successful for ${sender.toLogName()}. Amount: $amount")
            }

            throw HttpError(HttpStatus.INTERNAL_SERVER_ERROR, "Transaction failed")
        }

        logger.info(
            "Transfer successful: ${sender.toLogName()} -> ${target.toLogName()}, Amount: $amount"
        )
    }

    /**
     * 送金を受け取ったプレイヤーにゲーム内メッセージで通知する
     * オフラインの場合は何もしない
     */
    private fun notifyRecipient(sender: OfflinePlayer, target: OfflinePlayer, amount: Double) {
        val recipient = target.player ?: return

        // 送金は完了しているため、通知の失敗でリクエストをエラーにしない（再送による二重送金を防ぐ）
        runCatching {
            recipient.sendRichMessage(
                config.receivedMessage,
                Placeholder.unparsed("sender", sender.name ?: sender.uniqueId.toString()),
                // 経済プラグインによっては金額の書式に§の装飾コードが含まれる
                Placeholder.component(
                    "amount",
                    LegacyComponentSerializer.legacySection().deserialize(economy.format(amount))
                )
            )
        }.onFailure { e ->
            logger.warning("Failed to notify ${target.toLogName()} of a received transfer: ${e.message}")
        }
    }

    /**
     * ログ出力用に「プレイヤー名(UUID)」の形式へ変換する
     * サーバーに参加したことがないなどで名前が不明な場合は unknown とする
     */
    private fun OfflinePlayer.toLogName(): String = "${name ?: "unknown"}($uniqueId)"
}
