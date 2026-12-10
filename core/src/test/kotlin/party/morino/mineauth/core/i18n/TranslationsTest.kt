package party.morino.mineauth.core.i18n

import net.kyori.adventure.text.Component
import net.kyori.adventure.text.TextComponent
import net.kyori.adventure.text.minimessage.translation.Argument
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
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
    @DisplayName("Override files replace only their keys, and a configured new language falls back to en_US")
    fun overridesAndConfiguredDefault(@TempDir directory: File) {
        directory.resolve("ja_JP.properties").writeText("mineauth.command.approve.disabled=上書き\n")
        directory.resolve("fr_FR.properties").writeText("mineauth.command.approve.disabled=Désactivé\n")
        val custom = TranslationManagerImpl(directory, { "fr_FR" })
        // setUp で登録した同梱のみのストアと区別するため、先に外してから読み込む
        manager.unload()
        custom.load()
        try {
            fun disabled(locale: Locale) = Translations.render(locale, "mineauth.command.approve.disabled").displayedText()
            assertEquals("上書き", disabled(Locale.JAPAN))
            // 上書きしていないキーは同梱の翻訳のまま
            assertEquals("承認しました。ブラウザに戻って App へのサインインを続けてください。", text(Locale.JAPAN, Argument.string("client", "App")))
            // 設定した既定の言語が、翻訳の無い言語にも使われる
            assertEquals(Locale.FRANCE, custom.defaultLocale)
            assertEquals("Désactivé", disabled(Locale.GERMANY))
            // 同梱していない言語の訳していないキーは英語で補う
            assertEquals(text(Locale.US, Argument.string("client", "App")), text(Locale.FRANCE, Argument.string("client", "App")))
        } finally {
            custom.unload()
        }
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
