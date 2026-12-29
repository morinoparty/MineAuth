package party.morino.mineauth.addons.griefprevention.routes

import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import me.ryanhamshire.GriefPrevention.Claim
import me.ryanhamshire.GriefPrevention.DataStore
import net.milkbowl.vault.economy.Economy
import org.bukkit.Bukkit
import org.bukkit.Location
import org.bukkit.World
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import party.morino.mineauth.addons.griefprevention.config.GriefPreventionConfig
import party.morino.mineauth.addons.griefprevention.utils.coroutines.DispatcherContainer
import kotlin.test.assertEquals

/**
 * GET /claims/nearby の検索のテスト
 * クレームは実際のGriefPreventionと同じく、触れているすべてのチャンクに登録する
 */
class NearbyClaimsTest {
    private val overworld = mockk<World> {
        every { name } returns "world"
        every { maxHeight } returns 320
    }
    private val nether = mockk<World> { every { name } returns "world_nether" }
    private val chunkIndex = mutableMapOf<Pair<Int, Int>, MutableList<Claim>>()
    private val dataStore = mockk<DataStore> {
        every { getClaims(any<Int>(), any<Int>()) } answers {
            chunkIndex[firstArg<Int>() to secondArg<Int>()].orEmpty()
        }
    }

    @BeforeEach
    fun setUp() {
        mockkStatic(Bukkit::class)
        every { Bukkit.getWorld("world") } returns overworld
        // サーバーが無いので、メインスレッドの代わりに呼び出し元のスレッドで実行する
        mockkObject(DispatcherContainer)
        every { DispatcherContainer.sync } returns Dispatchers.Unconfined
        startKoin {
            modules(
                module {
                    single<DataStore> { dataStore }
                    single<Economy> { mockk() }
                    single { GriefPreventionConfig() }
                }
            )
        }
    }

    @AfterEach
    fun tearDown() {
        stopKoin()
        unmockkAll()
    }

    /** クレームを作り、触れているチャンクすべてに登録する */
    private fun addClaim(claimId: Long, x: IntRange, z: IntRange, world: World = overworld, stored: Boolean = true) {
        val claim = mockk<Claim> {
            every { id } returns claimId
            every { lesserBoundaryCorner } returns Location(world, x.first.toDouble(), 0.0, z.first.toDouble())
            every { greaterBoundaryCorner } returns Location(world, x.last.toDouble(), 100.0, z.last.toDouble())
            every { area } returns x.count() * z.count()
        }
        claim.inDataStore = stored
        for (chunkX in (x.first shr 4)..(x.last shr 4)) {
            for (chunkZ in (z.first shr 4)..(z.last shr 4)) {
                chunkIndex.getOrPut(chunkX to chunkZ) { mutableListOf() } += claim
            }
        }
    }

    /** 半径10で検索し、見つかったクレームのIDと距離を返す */
    private fun search(x: Double, z: Double, y: Double = 64.0) = runBlocking {
        ClaimHandler().getNearbyClaims("world", x, y, z, 10).claims.map { it.claim.claimId to it.distance }
    }

    @Test
    @DisplayName("Returns a claim crossing chunk borders only once")
    fun returnsClaimCrossingChunkBordersOnce() {
        // 原点をまたぎ、4チャンクに登録される
        addClaim(1, x = -5..5, z = -5..5)

        assertEquals(listOf(1L to 0.0), search(0.0, 0.0))
    }

    @Test
    @DisplayName("Finds claims in neighbouring chunks up to the radius, nearest first")
    fun excludesClaimsJustOutsideRadius() {
        // 検索の中心 (-8, 8) はチャンク (-1, 0)。東西の隣のチャンクにあるクレームを、半径の内外で1ブロックずらす
        addClaim(1, x = -30..-18, z = 8..8) // 距離ちょうど10
        addClaim(2, x = -30..-19, z = 8..8) // 距離11
        addClaim(3, x = 0..10, z = 8..8) // 距離8
        addClaim(4, x = 0..10, z = 16..20) // 直方体には入るが、角までの距離が半径を超える

        assertEquals(listOf(3L to 8.0, 1L to 10.0), search(-8.0, 8.0))
    }

    @Test
    @DisplayName("Ignores claims in other worlds and claims removed from the data store")
    fun ignoresOtherWorldsAndRemovedClaims() {
        addClaim(1, x = 0..5, z = 0..5, world = nether)
        addClaim(2, x = 0..5, z = 0..5, stored = false)

        assertEquals(emptyList(), search(0.0, 0.0))
    }

    @Test
    @DisplayName("Treats a claim as reaching the world height, not the stored upper corner")
    fun extendsClaimToWorldHeight() {
        addClaim(1, x = 0..5, z = 0..5) // 保存されている上側の角のYは100

        assertEquals(listOf(1L to 0.0), search(3.0, 3.0, y = 200.0)) // クレームの内部
        assertEquals(listOf(1L to 4.0), search(9.0, 3.0, y = 200.0)) // クレームの隣は水平距離だけになる
    }

    @Test
    @DisplayName("Measures the distance to the lower bound when below the claim")
    fun measuresDistanceBelowLowerBound() {
        addClaim(1, x = 0..5, z = 0..5) // 下側の角のYは0

        assertEquals(listOf(1L to 4.0), search(3.0, 3.0, y = -4.0))
        assertEquals(emptyList(), search(3.0, 3.0, y = -11.0))
    }
}
