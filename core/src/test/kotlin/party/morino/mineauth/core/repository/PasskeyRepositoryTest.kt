package party.morino.mineauth.core.repository

import arrow.core.right
import kotlinx.coroutines.test.runTest
import org.jetbrains.exposed.v1.jdbc.Database
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import party.morino.mineauth.core.database.DatabaseMigrator
import party.morino.mineauth.core.model.passkey.PasskeyCredential
import java.nio.file.Path
import java.util.UUID
import kotlin.test.assertEquals

/**
 * passkeyのリポジトリのテスト
 * passkeyの削除が、トークンを無効にする時刻の記録まで同じ操作で行うことを実際のSQLiteで確認する
 */
class PasskeyRepositoryTest {

    @TempDir
    lateinit var tempDir: Path

    private val playerId: UUID = UUID.fromString("00000000-0000-0000-0000-000000000001")
    private val now = 1_000_000L

    @BeforeEach
    fun setUp() {
        Database.connect(url = "jdbc:sqlite:${tempDir.resolve("test.db")}", driver = "org.sqlite.JDBC")
        DatabaseMigrator.migrate()
    }

    @Test
    @DisplayName("Removing a passkey records when the player's tokens become invalid")
    fun removingPasskeyRecordsTokensValidAfter() = runTest {
        val credential = PasskeyCredential(
            credentialIdHash = "a".repeat(64),
            credentialId = "credential",
            playerUuid = playerId,
            rpId = "example.com",
            attestedCredentialData = ByteArray(1),
            signCount = 0,
            uvInitialized = true,
            backupEligible = false,
            backupState = false,
            nickname = "Phone",
            createdAt = now,
            lastUsedAt = null,
        )
        PasskeyRepository.addCredential(credential, maxPerPlayer = 10)

        assertEquals(1.right(), PasskeyRepository.revokeCredentials(playerId, null, now + 1))
        assertEquals((now + 1).right(), PlayerCredentialStateRepository.findTokensValidAfter(playerId))
    }
}
