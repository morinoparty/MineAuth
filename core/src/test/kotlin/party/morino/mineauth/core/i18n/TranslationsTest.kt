package party.morino.mineauth.core.i18n

import net.kyori.adventure.text.Component
import net.kyori.adventure.text.TextComponent
import net.kyori.adventure.text.minimessage.translation.Argument
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.util.Locale
import kotlin.test.assertEquals

/**
 * 翻訳の言語選択とフォールバック、引数の扱いのテスト
 */
class TranslationsTest {
    private val manager = TranslationManagerImpl()

    @BeforeEach
    fun setUp() = manager.load()

    @AfterEach
    fun tearDown() = manager.unload()

    // PlainTextComponentSerializerはクラスパス上のプロバイダーによって結果が変わりうるため、自前で連結する
    private fun Component.displayedText(): String =
        (this as? TextComponent)?.content().orEmpty() + children().joinToString("") { it.displayedText() }

    private fun text(locale: Locale, vararg args: net.kyori.adventure.text.ComponentLike): String =
        Translations.render(locale, "mineauth.command.approve.confirm.success", *args).displayedText()

    @Test
    @DisplayName("Japanese is used for ja_JP and unsupported locales fall back to en_US")
    fun localeFallback() {
        val client = Argument.string("client", "App")
        assertEquals(text(Locale.US, client), text(Locale.FRANCE, client))
        assertEquals(
            "承認しました。ブラウザに戻って App へのサインインを続けてください。",
            text(Locale.JAPAN, client)
        )
    }

    @Test
    @DisplayName("String arguments are inserted as plain text, not parsed as MiniMessage")
    fun stringArgumentIsNotParsed() {
        val rendered = text(Locale.US, Argument.string("client", "<red>Evil</red>"))
        assertEquals(
            "Approved. Return to the browser and continue signing in to <red>Evil</red>.",
            rendered
        )
    }
}
