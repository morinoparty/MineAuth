package party.morino.mineauth.core.i18n

import net.kyori.adventure.text.Component
import net.kyori.adventure.text.ComponentLike
import net.kyori.adventure.text.TranslatableComponent
import net.kyori.adventure.translation.GlobalTranslator
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player
import org.koin.core.context.GlobalContext
import java.util.Locale

/**
 * 翻訳キーからメッセージを作るための関数群
 *
 * 引数には net.kyori.adventure.text.minimessage.translation.Argument を使い、翻訳文では <名前> で参照する。
 * - 利用者が入力した値（クライアント名など）は Argument.string で渡し、MiniMessageのタグとして解釈させない
 * - クリックなど値を含む装飾は Argument.tag(名前, Tag.styling(...)) で渡し、翻訳文では <名前>…</名前> で囲む
 */
object Translations {
    // 設定が無いときに、翻訳の無い言語のプレイヤーとコンソールに使う言語
    val BUILTIN_DEFAULT_LOCALE: Locale = Locale.US

    // 翻訳ファイルを同梱している言語
    val BUNDLED_LOCALES: List<Locale> = listOf(Locale.JAPAN, Locale.US)

    /**
     * 翻訳キーを指定した言語で描画する
     *
     * @param locale 表示する言語（未対応の言語は英語にフォールバックする）
     * @param key 翻訳キー
     * @param args 翻訳文に渡す引数（Argumentで作ったもの）
     * @return 翻訳済みのコンポーネント
     */
    fun render(locale: Locale, key: String, vararg args: ComponentLike): Component =
        GlobalTranslator.render(Component.translatable(key, *args), locale)

    /**
     * 送信先の言語を返す（プレイヤー以外のコンソールなどは translation.defaultLocale）
     */
    fun CommandSender.messageLocale(): Locale = (this as? Player)?.locale() ?: defaultLocale()

    /**
     * 設定された既定の言語を返す（翻訳を読み込む前やテストでは en_US）
     */
    private fun defaultLocale(): Locale =
        GlobalContext.getOrNull()?.getOrNull<TranslationManager>()?.defaultLocale ?: BUILTIN_DEFAULT_LOCALE

    /**
     * 送信先の言語で翻訳キーを描画する（ダイアログのタイトルやボタンなどに使う）
     *
     * @param key 翻訳キー
     * @param args 翻訳文に渡す引数
     * @return 翻訳済みのコンポーネント
     */
    fun CommandSender.translate(key: String, vararg args: ComponentLike): Component =
        render(messageLocale(), key, *args)

    /**
     * 送信先の言語で翻訳したメッセージを送る
     *
     * Paperの自動翻訳に任せず明示的に描画するため、コンソールやテストでも結果が決まる。
     *
     * @param key 翻訳キー
     * @param args 翻訳文に渡す引数
     */
    fun CommandSender.sendTranslated(key: String, vararg args: ComponentLike) {
        sendMessage(translate(key, *args))
    }

    /**
     * 組み立て済みの翻訳コンポーネントを送信先の言語で描画して送る
     *
     * 検証処理などが送信先を知らずにメッセージを返す場合に使う。
     *
     * @param message 翻訳キーと引数を持つコンポーネント
     */
    fun CommandSender.sendTranslated(message: TranslatableComponent) {
        sendMessage(translate(message))
    }

    /**
     * 組み立て済みの翻訳コンポーネントを送信先の言語で描画する
     *
     * @param message 翻訳キーと引数を持つコンポーネント
     * @return 翻訳済みのコンポーネント
     */
    fun CommandSender.translate(message: TranslatableComponent): Component =
        GlobalTranslator.render(message, messageLocale())
}
