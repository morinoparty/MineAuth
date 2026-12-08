package party.morino.mineauth.core.repository

import kotlinx.coroutines.test.runTest
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import party.morino.mineauth.core.database.BrowserSessionAccounts
import party.morino.mineauth.core.database.DatabaseMigrator
import party.morino.mineauth.core.model.session.RememberedAccount
import java.nio.file.Path
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * ブラウザに記憶したアカウントのリポジトリのテスト
 * SQLiteでは外部キーの連鎖削除が効かないので、行が残らないことも実際のSQLiteで確認する
 */
class BrowserSessionRepositoryTest {

    @TempDir
    lateinit var tempDir: Path

    private val playerId: UUID = UUID.fromString("00000000-0000-0000-0000-000000000001")
    private val now = 1_000_000L

    @BeforeEach
    fun setUp() {
        Database.connect(url = "jdbc:sqlite:${tempDir.resolve("test.db")}", driver = "org.sqlite.JDBC")
        DatabaseMigrator.migrate()
    }

    private fun account(authTime: Long) = RememberedAccount("", playerId, "Steve", authTime, listOf("hwk", "user"))

    @Test
    @DisplayName("Logging in again rotates the handle but keeps the slot id")
    fun reloginRotatesHandleAndKeepsSlot() = runTest {
        val first = BrowserSessionRepository.remember(null, "hash-1", now + 1000, account(now), 5, now).getOrNull()
        assertNotNull(first)
        val slot = BrowserSessionRepository.listAccounts(first.id).getOrNull()!!.single().slotId

        val second = BrowserSessionRepository.remember(first to "hash-1", "hash-2", now + 2000, account(now + 10), 5, now + 10)
            .getOrNull()

        assertEquals(first.id, second?.id)
        // 古いハンドルでは見つからず、新しいハンドルでだけ見つかる
        assertNull(BrowserSessionRepository.findSession("hash-1", now).getOrNull())
        assertNotNull(BrowserSessionRepository.findSession("hash-2", now).getOrNull())
        val accounts = BrowserSessionRepository.listAccounts(first.id).getOrNull()!!
        assertEquals(slot, accounts.single().slotId)
        assertEquals(now + 10, accounts.single().authTime)
    }

    @Test
    @DisplayName("A handle rotated by another login creates a separate session")
    fun concurrentRotationCreatesNewSession() = runTest {
        val first = BrowserSessionRepository.remember(null, "hash-1", now + 1000, account(now), 5, now).getOrNull()!!

        // 別のタブが先にハンドルを交換していると、元のハンドルを条件にした更新は失敗する
        BrowserSessionRepository.remember(first to "hash-1", "hash-2", now + 1000, account(now), 5, now)
        val third = BrowserSessionRepository.remember(first to "hash-1", "hash-3", now + 1000, account(now), 5, now)
            .getOrNull()

        assertNotEquals(first.id, third?.id)
    }

    @Test
    @DisplayName("Revoking a player and cleanup leave no usable or orphan account rows")
    fun revokeAndCleanup() = runTest {
        val session = BrowserSessionRepository.remember(null, "hash-1", now + 1000, account(now), 5, now).getOrNull()!!

        transaction { BrowserSessionRepository.revokeAllForPlayerInTransaction(playerId, now) }
        assertTrue(BrowserSessionRepository.listAccounts(session.id).getOrNull()!!.isEmpty())

        // 期限切れのログイン状態は、属するアカウントの行ごと削除する
        BrowserSessionRepository.cleanupExpired(now + 1000)
        assertNull(BrowserSessionRepository.findSession("hash-1", now).getOrNull())
        assertEquals(0L, transaction { BrowserSessionAccounts.selectAll().count() })
    }
}
