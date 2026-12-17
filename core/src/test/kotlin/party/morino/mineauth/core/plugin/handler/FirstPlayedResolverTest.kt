package party.morino.mineauth.core.plugin.handler

import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * FirstPlayedResolverのテスト
 * 進捗ファイルの読み取りと、Bukkitの値との組み合わせ方を確かめる
 */
class FirstPlayedResolverTest {

    private val uuid = UUID.fromString("389b1a68-f647-4dd0-a421-61b6c22fdebe")

    // 2024-03-01 09:12:44 UTC
    private val firstJoin = 1709284364000L

    private val advancementJson = """
        {
          "minecraft:recipes/decorations/crafting_table": {
            "criteria": { "unlock_right_away": "2024-03-01 18:12:44 +0900" },
            "done": true
          },
          "minecraft:story/mine_stone": {
            "criteria": { "get_stone": "2024-03-02 10:00:00 +0900" },
            "done": true
          },
          "DataVersion": 4671
        }
    """.trimIndent()

    @Test
    @DisplayName("Finds the earliest criterion date in an advancement file")
    fun findsEarliestCriterionDate() {
        assertEquals(firstJoin, FirstPlayedResolver.earliestAdvancementMillis(advancementJson))
    }

    @Test
    @DisplayName("Returns null for unreadable or empty advancement files")
    fun returnsNullForUnreadableAdvancements() {
        assertNull(FirstPlayedResolver.earliestAdvancementMillis("not json"))
        assertNull(FirstPlayedResolver.earliestAdvancementMillis("""{"DataVersion": 4671}"""))
    }

    @Test
    @DisplayName("Ignores criterion dates in an unknown format")
    fun ignoresUnknownDateFormat() {
        assertNull(FirstPlayedResolver.parseAdvancementDate("2024-03-01T09:12:44Z"))
    }

    @Test
    @DisplayName("Prefers the advancement date when Bukkit reports a later first join")
    fun prefersEarlierAdvancementDate() {
        // playerdataにbukkit.firstPlayedが無く、最近のログイン時刻が保存されている場合
        assertEquals(firstJoin, FirstPlayedResolver.resolve(firstJoin + 86_400_000L, false, firstJoin))
    }

    @Test
    @DisplayName("Keeps the Bukkit value when it is older than any advancement")
    fun keepsOlderBukkitValue() {
        assertEquals(1_000L, FirstPlayedResolver.resolve(1_000L, false, firstJoin))
    }

    @Test
    @DisplayName("Ignores the playerdata modification time fallback")
    fun ignoresModificationTimeFallback() {
        assertEquals(0L, FirstPlayedResolver.resolve(firstJoin, true, null))
        assertEquals(firstJoin, FirstPlayedResolver.resolve(firstJoin + 1_000L, true, firstJoin))
    }

    @Test
    @DisplayName("Returns zero when nothing is known")
    fun returnsZeroWhenUnknown() {
        assertEquals(0L, FirstPlayedResolver.resolve(0L, false, null))
    }

    @Test
    @DisplayName("Reads advancements from players/advancements before the legacy folder")
    fun readsNewAdvancementLocationFirst(@TempDir level: Path) {
        val legacy = level.resolve("advancements").also { Files.createDirectories(it) }
        Files.writeString(legacy.resolve("$uuid.json"), """{"a":{"criteria":{"c":"2020-01-01 00:00:00 +0000"}}}""")
        val current = level.resolve("players/advancements").also { Files.createDirectories(it) }
        Files.writeString(current.resolve("$uuid.json"), advancementJson)

        assertEquals(firstJoin, FirstPlayedResolver.readEarliestAdvancement(level, uuid))
    }

    @Test
    @DisplayName("Falls back to the legacy advancements folder")
    fun fallsBackToLegacyAdvancementLocation(@TempDir level: Path) {
        val legacy = level.resolve("advancements").also { Files.createDirectories(it) }
        Files.writeString(legacy.resolve("$uuid.json"), advancementJson)

        assertEquals(firstJoin, FirstPlayedResolver.readEarliestAdvancement(level, uuid))
        assertNull(FirstPlayedResolver.readPlayerDataModified(level, uuid))
    }
}
