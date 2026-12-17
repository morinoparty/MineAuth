package party.morino.mineauth.core.qr

import org.bukkit.Bukkit
import org.bukkit.entity.Player
import org.bukkit.plugin.Plugin
import org.bukkit.scheduler.BukkitTask
import party.morino.mineauth.api.qr.QrDisplayApi
import party.morino.mineauth.api.qr.QrDisplayMode
import java.time.Duration
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * QrDisplayApi の実装
 *
 * 表示方式ごとの描画は [QrRenderer] に任せ、ここではプレイヤーごとに 1 つの表示と自動で消すタイマーを管理する
 *
 * @param plugin タイマーとメインスレッドでの実行に使うプラグイン
 * @param renderers 表示方式ごとの描画
 */
class QrDisplayService(
    private val plugin: Plugin,
    private val renderers: Map<QrDisplayMode, QrRenderer>,
) : QrDisplayApi {

    /**
     * 表示中の QR コード
     *
     * @property render 描画を消すハンドル
     * @property expiry 自動で消すタイマー（期限が無ければ null）
     */
    private class Shown(val render: QrRenderSession, val expiry: BukkitTask?)

    // 表示中のプレイヤー。メインスレッドでだけ書き換えるが、isShowing は他のスレッドからも読む
    private val shown = ConcurrentHashMap<UUID, Shown>()

    override fun show(player: Player, content: String, mode: QrDisplayMode, duration: Duration?) {
        // 呼び出し元のスレッドで検証し、不正な引数はすぐに例外にする
        val matrix = QrEncoder.encode(content).fold(
            { error ->
                throw IllegalArgumentException(
                    when (error) {
                        QrEncodeError.Empty -> "content must not be empty"
                        QrEncodeError.TooLong -> "content is too long for a QR code"
                    },
                )
            },
            { it },
        )
        val renderer = requireNotNull(renderers[mode]) { "QR display mode $mode is not available" }
        onMainThread {
            if (!player.isOnline) return@onMainThread
            // 前の表示を消してから描く（同時に 2 つは出さない）
            hideNow(player.uniqueId)
            val render = renderer.show(player, matrix)
            val expiry = duration?.let {
                // Bukkit のタイマーは 20 tick で 1 秒。最低でも 1 tick 待つ
                val ticks = (it.toMillis() / MILLIS_PER_TICK).coerceAtLeast(1)
                Bukkit.getScheduler().runTaskLater(plugin, Runnable { hideIfSame(player.uniqueId, render) }, ticks)
            }
            shown[player.uniqueId] = Shown(render, expiry)
        }
    }

    override fun hide(player: Player) {
        onMainThread { hideNow(player.uniqueId) }
    }

    override fun isShowing(player: Player): Boolean = shown.containsKey(player.uniqueId)

    /**
     * プレイヤーの表示を記録から消す（ログアウトなどでクライアントの表示がすでに消えている場合に使う）
     *
     * @param player プレイヤーの UUID
     * @param sendPackets クライアントに表示を消すパケットを送るなら true
     */
    fun forget(player: UUID, sendPackets: Boolean) {
        val removed = shown.remove(player) ?: return
        removed.expiry?.cancel()
        if (sendPackets) removed.render.hide()
    }

    /**
     * すべての表示を消す（プラグインの無効化時）
     */
    fun hideAll() {
        shown.keys.toList().forEach { hideNow(it) }
    }

    // 表示を消す。メインスレッドから呼ぶ
    private fun hideNow(player: UUID) = forget(player, sendPackets = true)

    // 期限のタイマーが、その後に表示し直した別の QR コードを消さないようにする
    private fun hideIfSame(player: UUID, render: QrRenderSession) {
        if (shown[player]?.render === render) hideNow(player)
    }

    // Bukkit のエンティティを読むため、描画はメインスレッドで行う
    private fun onMainThread(action: () -> Unit) {
        if (Bukkit.isPrimaryThread()) action() else Bukkit.getScheduler().runTask(plugin, Runnable(action))
    }

    private companion object {
        const val MILLIS_PER_TICK = 50L
    }
}
