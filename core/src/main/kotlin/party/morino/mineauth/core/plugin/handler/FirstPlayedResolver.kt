package party.morino.mineauth.core.plugin.handler

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import java.nio.file.Files
import java.nio.file.Path
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.UUID

/**
 * プレイヤーが初めてサーバーに参加した日時を求める
 *
 * Paperの`OfflinePlayer.getFirstPlayed()`は次の場合に実際より新しい値を返すため、そのままでは使えない。
 * - playerdataに`bukkit.firstPlayed`が無いと、オンライン中はそのログイン時刻が初参加として保存される
 * - オフライン中に`bukkit.firstPlayed`が無いと、playerdataファイルの更新日時（最後の保存時刻）を返す
 *
 * そこで、バニラが記録する進捗の各条件の達成日時（初参加で解除されるレシピなどを含む）の最古の値と、
 * 信用できるBukkitの値のうち古いほうを初参加の日時とする。
 */
object FirstPlayedResolver {
    // 進捗ファイルの達成日時の書式（例: 2024-03-01 18:12:44 +0900）
    private val ADVANCEMENT_DATE_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss Z")

    private val json = Json { ignoreUnknownKeys = true }

    /**
     * 進捗ファイルの置き場所の候補
     * 26.1でプレイヤーのデータは`players/`配下に移ったため新しい場所を先に、移行前の場所を後に探す
     */
    internal fun advancementFileCandidates(levelDirectory: Path, uuid: UUID): List<Path> = listOf(
        levelDirectory.resolve("players").resolve("advancements").resolve("$uuid.json"),
        levelDirectory.resolve("advancements").resolve("$uuid.json"),
    )

    /** playerdataファイルの置き場所の候補（進捗ファイルと同じく新しい場所を先に探す） */
    internal fun playerDataFileCandidates(levelDirectory: Path, uuid: UUID): List<Path> = listOf(
        levelDirectory.resolve("players").resolve("data").resolve("$uuid.dat"),
        levelDirectory.resolve("playerdata").resolve("$uuid.dat"),
    )

    /**
     * 進捗ファイル（JSON）の中で最も古い達成日時をエポックミリ秒で返す
     * 形が読めない・日時が1つも無い場合はnull
     */
    internal fun earliestAdvancementMillis(advancementJson: String): Long? {
        val root = runCatching { json.parseToJsonElement(advancementJson).jsonObject }.getOrNull() ?: return null
        return root.values
            // DataVersionなどの数値は飛ばし、進捗ごとの{criteria: {条件名: 日時}}だけを見る
            .mapNotNull { (it as? JsonObject)?.get("criteria") as? JsonObject }
            .flatMap { criteria -> criteria.values }
            .mapNotNull { (it as? JsonPrimitive)?.takeIf { value -> value.isString }?.content?.let(::parseAdvancementDate) }
            .minOrNull()
    }

    /** 進捗の達成日時をエポックミリ秒にする。書式が違えばnull */
    internal fun parseAdvancementDate(value: String): Long? = try {
        OffsetDateTime.parse(value, ADVANCEMENT_DATE_FORMAT).toInstant().toEpochMilli()
    } catch (_: DateTimeParseException) {
        null
    }

    /**
     * Bukkitの値と進捗の最古の日時から初参加の日時を決める
     *
     * @param bukkitFirstPlayed `getFirstPlayed()`の値（記録なしは0）
     * @param bukkitIsFallback Bukkitの値がplayerdataファイルの更新日時へのフォールバックか（初参加の日時ではない）
     * @param earliestAdvancement 進捗の最古の達成日時（無ければnull）
     * @return 初参加の日時（エポックミリ秒）。どちらも分からなければ0
     */
    internal fun resolve(bukkitFirstPlayed: Long, bukkitIsFallback: Boolean, earliestAdvancement: Long?): Long {
        val bukkit = bukkitFirstPlayed.takeIf { it > 0L && !bukkitIsFallback }
        // Bukkitの値は誤っていても新しい側にずれるため、古いほうが真の初参加に近い
        return listOfNotNull(bukkit, earliestAdvancement).minOrNull() ?: 0L
    }

    /** 候補のうち最初に見つかった進捗ファイルから最古の達成日時を読む（ファイルI/Oを伴う） */
    fun readEarliestAdvancement(levelDirectory: Path, uuid: UUID): Long? =
        advancementFileCandidates(levelDirectory, uuid)
            .firstOrNull { Files.isRegularFile(it) }
            ?.let { file -> runCatching { Files.readString(file) }.getOrNull() }
            ?.let(::earliestAdvancementMillis)

    /** playerdataファイルの更新日時（ファイルI/Oを伴う）。見つからなければnull */
    fun readPlayerDataModified(levelDirectory: Path, uuid: UUID): Long? =
        playerDataFileCandidates(levelDirectory, uuid)
            .firstOrNull { Files.isRegularFile(it) }
            ?.let { file -> runCatching { Files.getLastModifiedTime(file).toMillis() }.getOrNull() }
}
