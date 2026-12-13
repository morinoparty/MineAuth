package party.morino.mineauth.core.web.telemetry

import arrow.core.left
import arrow.core.right
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import party.morino.mineauth.core.file.data.OtlpExporterConfig
import party.morino.mineauth.core.file.data.OtlpExporterProtocol

/**
 * OtlpExporterResolverのテスト
 * HTTPエンドポイントの導出とヘッダー値の環境変数展開を検証する
 */
class OtlpExporterResolverTest {

    @Test
    @DisplayName("Base URL gets the signal path appended")
    fun baseUrlGetsSignalPathAppended() {
        val endpoint = "https://otel.example.com:4318/"

        assertEquals("https://otel.example.com:4318/v1/traces", OtlpExporterResolver.httpSignalEndpoint(endpoint, OtlpExporterResolver.TRACES_PATH))
        assertEquals("https://otel.example.com:4318/v1/metrics", OtlpExporterResolver.httpSignalEndpoint(endpoint, OtlpExporterResolver.METRICS_PATH))
    }

    @Test
    @DisplayName("Legacy signal path is replaced for the other signal")
    fun legacySignalPathIsReplaced() {
        // 旧形式の/v1/traces付き設定でも、トレースはそのまま、メトリクスはベースURLから導出される
        val endpoint = "https://otel.example.com/v1/traces"

        assertEquals(endpoint, OtlpExporterResolver.httpSignalEndpoint(endpoint, OtlpExporterResolver.TRACES_PATH))
        assertEquals("https://otel.example.com/v1/metrics", OtlpExporterResolver.httpSignalEndpoint(endpoint, OtlpExporterResolver.METRICS_PATH))
    }

    @Test
    @DisplayName("Env references are substituted or reported as missing")
    fun envReferencesAreSubstitutedOrReportedMissing() {
        val env = mapOf("MINEAUTH_OTLP_TOKEN" to "secret")::get

        assertEquals("Bearer secret".right(), OtlpExporterResolver.resolveHeaderValue("Bearer \${env:MINEAUTH_OTLP_TOKEN}", env))
        assertEquals(listOf("UNSET_TOKEN").left(), OtlpExporterResolver.resolveHeaderValue("Bearer \${env:UNSET_TOKEN}", env))
    }

    @Test
    @DisplayName("Legacy per-signal HTTP entries are merged into one")
    fun legacyPerSignalHttpEntriesAreMerged() {
        // 旧形式で/v1/tracesと/v1/metricsを別エントリにした設定は、同じベースURLとして1つにまとめる
        val traces = OtlpExporterConfig(OtlpExporterProtocol.HTTP, "https://otel.example.com/v1/traces")
        val metrics = OtlpExporterConfig(OtlpExporterProtocol.HTTP, "https://otel.example.com/v1/metrics")
        val other = OtlpExporterConfig(OtlpExporterProtocol.HTTP, "https://other.example.com")

        assertEquals(listOf(traces, other), OtlpExporterResolver.distinctHttpExporters(listOf(traces, metrics, other)))
    }
}
