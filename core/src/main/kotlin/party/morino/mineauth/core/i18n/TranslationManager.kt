package party.morino.mineauth.core.i18n

/**
 * ゲーム内メッセージの翻訳データを管理するインターフェース
 *
 * 翻訳はAdventureのGlobalTranslatorに登録し、Component.translatableのキーから各言語のMiniMessageへ解決させる。
 */
interface TranslationManager {
    /**
     * 同梱の翻訳ファイルを読み込み、GlobalTranslatorへ登録する
     */
    fun load()

    /**
     * GlobalTranslatorから登録を外す（プラグイン無効化時に呼ぶ）
     */
    fun unload()

    /**
     * 翻訳データを作り直して再登録する
     */
    fun reload()
}
