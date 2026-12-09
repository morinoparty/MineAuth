package party.morino.mineauth.core.i18n

import net.kyori.adventure.key.Key
import net.kyori.adventure.text.minimessage.translation.MiniMessageTranslationStore
import net.kyori.adventure.translation.GlobalTranslator
import java.util.Properties

/**
 * JARに同梱した翻訳ファイル（translate/<locale>.properties）を読み込む翻訳管理の実装
 *
 * 運営者が上書きできるファイルはまだ用意しない。データフォルダへ書き出すと、
 * 後の版で増えたキーが古いファイルに無く、生のキーがチャットに出てしまうため。
 */
class TranslationManagerImpl : TranslationManager {
    // 現在GlobalTranslatorに登録しているストア（未読み込みならnull）
    private var store: MiniMessageTranslationStore? = null

    override fun load() {
        // 二重登録を避けるため、既存のストアがあれば先に外す
        unload()
        val newStore = MiniMessageTranslationStore.create(STORE_KEY)
        // 対応していない言語のプレイヤーには英語を表示する
        newStore.defaultLocale(Translations.FALLBACK_LOCALE)
        Translations.SUPPORTED_LOCALES.forEach { locale ->
            readBundled("$locale").forEach { (key, value) ->
                newStore.register(key.toString(), locale, value.toString())
            }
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
     * 同梱の翻訳ファイルをUTF-8で読む（Properties.load(InputStream)はISO-8859-1扱いのため使わない）
     *
     * @param localeName ファイル名に使うロケール（例: ja_JP）
     * @return 読み込んだ翻訳（ファイルが無ければ空）
     */
    private fun readBundled(localeName: String): Properties {
        val properties = Properties()
        javaClass.getResourceAsStream("/translate/$localeName.properties")?.use { input ->
            properties.load(input.reader(Charsets.UTF_8))
        }
        return properties
    }

    private companion object {
        // GlobalTranslatorのソースを識別するキー
        val STORE_KEY: Key = Key.key("mineauth", "translations")
    }
}
