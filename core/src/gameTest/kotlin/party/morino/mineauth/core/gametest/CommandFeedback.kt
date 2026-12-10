package party.morino.mineauth.core.gametest

import net.kyori.adventure.text.Component
import net.kyori.adventure.text.ComponentIteratorType
import net.kyori.adventure.text.event.ClickEvent
import org.bukkit.Bukkit
import java.util.concurrent.CopyOnWriteArrayList

/**
 * コンソールの権限でコマンドを実行し、返ってきたメッセージを Component のまま受け取る
 *
 * server.run のブロックから使う（サーバー側の object なので、状態はサーバーが止まるまで残る）。
 * サービストークンの全体はクリックイベントにしか入らず、RCON の応答からもログからも読めないため必要になる。
 */
object CommandFeedback {
    // コマンドはコルーチンで非同期に実行されるので、応答は後から別のスレッドで届く
    private val messages = CopyOnWriteArrayList<Component>()

    /**
     * 前回の応答を捨ててコマンドを実行する
     *
     * @param command 先頭の / を除いたコマンド
     */
    fun dispatch(command: String) {
        messages.clear()
        Bukkit.dispatchCommand(Bukkit.createCommandSender { messages.add(it) }, command)
    }

    /**
     * クリックでコピーされる文字列を返す
     *
     * @return 最初に見つかったコピー用の文字列。まだ届いていなければ null
     */
    fun copyText(): String? = messages.asSequence()
        .flatMap { it.iterable(ComponentIteratorType.DEPTH_FIRST) }
        .mapNotNull { it.clickEvent() }
        .filter { it.action() == ClickEvent.Action.COPY_TO_CLIPBOARD }
        .mapNotNull { (it.payload() as? ClickEvent.Payload.Text)?.value() }
        .firstOrNull()
}
