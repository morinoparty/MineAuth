package party.morino.mineauth.core.i18n

import net.kyori.adventure.key.Key
import net.kyori.adventure.text.minimessage.translation.MiniMessageTranslationStore
import net.kyori.adventure.translation.GlobalTranslator
import net.kyori.adventure.translation.Translator
import party.morino.mineauth.core.file.data.TranslationConfig
import java.io.File
import java.io.IOException
import java.util.Locale
import java.util.Properties
import java.util.logging.Logger

/**
 * 翻訳ファイルを読み込む翻訳管理の実装
 *
 * JARに同梱した翻訳（translate/<locale>.properties）を土台にし、運営者が overrideDirectory に置いた
 * 同名のファイルに書いたキーだけを上書きする。ファイルを丸ごと置き換えないので、
 * 後の版で増えたキーが古い上書きファイルに無くても、同梱の翻訳で表示される。
 * 同梱していない言語のファイルを置いた場合は、書かれていないキーを en_US の翻訳で補う。
 *
 * テストでKoinを起動せずに作れるよう、依存はコンストラクタで受け取る。
 *
 * @param overrideDirectory 運営者の翻訳ファイルを置くディレクトリ（nullなら同梱の翻訳のみ）
 * @param configuredDefaultLocale config.json の translation.defaultLocale を返す関数（未読み込みならnull）
 * @param logger 上書きファイルの問題を知らせるロガー（nullなら知らせない）
 */
class TranslationManagerImpl(
    private val overrideDirectory: File? = null,
    private val configuredDefaultLocale: () -> String? = { null },
    private val logger: Logger? = null,
) : TranslationManager {
    // 現在GlobalTranslatorに登録しているストア（未読み込みならnull）
    private var store: MiniMessageTranslationStore? = null

    @Volatile
    override var defaultLocale: Locale = Translations.BUILTIN_DEFAULT_LOCALE
        private set

    override fun load() {
        // 二重登録を避けるため、既存のストアがあれば先に外す
        unload()
        val baseline = readBundled(Translations.BUILTIN_DEFAULT_LOCALE)
        val translations = (Translations.BUNDLED_LOCALES + overrideLocales()).distinct()
            .associateWith { locale -> merge(locale, baseline) }

        val newStore = MiniMessageTranslationStore.create(STORE_KEY)
        defaultLocale = resolveDefaultLocale(translations.keys)
        // 翻訳の無い言語のプレイヤーやキーには、この言語の翻訳を表示する
        newStore.defaultLocale(defaultLocale)
        translations.forEach { (locale, properties) ->
            properties.forEach { (key, value) -> newStore.register(key.toString(), locale, value.toString()) }
        }
        GlobalTranslator.translator().addSource(newStore)
        store = newStore
    }

    override fun unload() {
        store?.let { GlobalTranslator.translator().removeSource(it) }
        store = null
    }

    /**
     * MiniMessageTranslationStoreは同じキーの再登録で例外になるため、ストアごと作り直す
     */
    override fun reload() = load()

    /**
     * 1つの言語の翻訳を、同梱の翻訳（無ければ en_US）に上書きファイルを重ねて作る
     *
     * @param locale 対象の言語
     * @param baseline en_US の同梱の翻訳
     * @return 登録する翻訳
     */
    private fun merge(locale: Locale, baseline: Properties): Properties {
        val merged = Properties()
        // 同梱していない言語は en_US を土台にし、訳されていないキーを英語で表示する
        merged.putAll(if (locale in Translations.BUNDLED_LOCALES) readBundled(locale) else baseline)
        val overrides = readOverride(locale)
        // 存在しないキーは表示に使われないので、打ち間違いに気付けるよう知らせる
        val unknownKeys = overrides.keys.map { it.toString() }.filterNot { baseline.containsKey(it) }
        if (unknownKeys.isNotEmpty()) {
            logger?.warning("translate/$locale.properties has unknown keys, which are ignored by MineAuth: ${unknownKeys.sorted()}")
        }
        merged.putAll(overrides)
        return merged
    }

    /**
     * 設定された既定の言語を、翻訳のある言語に限って採用する
     *
     * 翻訳の無い言語を既定にすると、どの言語にも無いキーが生のまま表示されるため en_US に戻す
     *
     * @param available 翻訳のある言語
     * @return 既定の言語
     */
    private fun resolveDefaultLocale(available: Set<Locale>): Locale {
        val configured = configuredDefaultLocale() ?: return Translations.BUILTIN_DEFAULT_LOCALE
        val locale = Translator.parseLocale(configured)
        if (locale == null || locale !in available) {
            logger?.warning(
                "translation.defaultLocale \"$configured\" has no translations, so ${Translations.BUILTIN_DEFAULT_LOCALE} is used. " +
                    "Available: ${available.map { it.toString() }.sorted()}"
            )
            return Translations.BUILTIN_DEFAULT_LOCALE
        }
        return locale
    }

    /**
     * 上書きディレクトリに翻訳ファイルが置かれている言語を返す
     */
    private fun overrideLocales(): List<Locale> =
        overrideDirectory?.listFiles { file -> file.isFile && file.name.endsWith(PROPERTIES_SUFFIX) }
            .orEmpty()
            .map { it.name.removeSuffix(PROPERTIES_SUFFIX) }
            // ファイル名を言語として扱うため、設定と同じ形式の名前だけを読む
            .filter { TranslationConfig.LOCALE_PATTERN.matches(it) }
            .mapNotNull { Translator.parseLocale(it) }

    /**
     * 同梱の翻訳ファイルを読む（無ければ空）
     */
    private fun readBundled(locale: Locale): Properties {
        val properties = Properties()
        javaClass.getResourceAsStream("/translate/$locale$PROPERTIES_SUFFIX")?.use { input ->
            // Properties.load(InputStream)はISO-8859-1扱いのため、UTF-8のReaderで読む
            properties.load(input.reader(Charsets.UTF_8))
        }
        return properties
    }

    /**
     * 運営者の翻訳ファイルを読む（無い、または読めなければ空）
     *
     * 壊れたファイルで全ての翻訳を失わないよう、読めない場合は知らせてそのファイルだけを無視する
     */
    private fun readOverride(locale: Locale): Properties {
        val properties = Properties()
        val file = overrideDirectory?.resolve("$locale$PROPERTIES_SUFFIX") ?: return properties
        if (!file.isFile) return properties
        try {
            file.reader(Charsets.UTF_8).use { properties.load(it) }
        } catch (e: IOException) {
            logger?.warning("Failed to read ${file.path}, so it is ignored: ${e.message}")
            return Properties()
        } catch (e: IllegalArgumentException) {
            // 不正な \\u エスケープなど
            logger?.warning("Failed to read ${file.path}, so it is ignored: ${e.message}")
            return Properties()
        }
        return properties
    }

    private companion object {
        // GlobalTranslatorのソースを識別するキー
        val STORE_KEY: Key = Key.key("mineauth", "translations")

        // 翻訳ファイルの拡張子
        const val PROPERTIES_SUFFIX = ".properties"
    }
}
