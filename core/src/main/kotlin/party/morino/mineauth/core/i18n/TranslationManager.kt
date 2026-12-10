package party.morino.mineauth.core.i18n

import java.util.Locale

/**
 * ゲーム内メッセージの翻訳データを管理するインターフェース
 *
 * 翻訳はAdventureのGlobalTranslatorに登録し、Component.translatableのキーから各言語のMiniMessageへ解決させる。
 */
interface TranslationManager {
    /**
     * 翻訳が無い言語のプレイヤーとコンソールに使う言語（読み込み前は en_US）
     */
    val defaultLocale: Locale

    /**
     * 同梱の翻訳と運営者の上書きを読み込み、GlobalTranslatorへ登録する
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
