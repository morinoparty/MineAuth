package party.morino.mineauth.core.file.data

import kotlinx.serialization.Serializable

/**
 * ゲーム内メッセージの翻訳の設定
 */
@Serializable
data class TranslationConfig(
    // 翻訳が無い言語のプレイヤーとコンソールに使う言語（例: en_US, ja_JP）
    // 同梱の言語か、plugins/MineAuth/translate/ に翻訳ファイルを置いた言語を指定できる
    val defaultLocale: String = DEFAULT_LOCALE,
) {
    companion object {
        // 既定の言語
        const val DEFAULT_LOCALE = "en_US"

        // 言語_国 の形式（国は省略可）。翻訳ファイル名と同じ形式に限る
        val LOCALE_PATTERN = Regex("^[a-z]{2,3}(_[A-Z]{2})?$")
    }

    /**
     * 設定値を検証する
     *
     * @return 問題の説明。問題が無ければ空
     */
    fun validate(): List<String> = buildList {
        if (!LOCALE_PATTERN.matches(defaultLocale)) {
            add("translation.defaultLocale must look like en_US or ja_JP")
        }
    }
}
