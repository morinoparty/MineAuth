package party.morino.mineauth.core.web.telemetry

import io.ktor.client.request.get
import io.ktor.server.application.install
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import io.ktor.server.testing.testApplication
import io.opentelemetry.api.common.Attributes
import io.opentelemetry.api.trace.SpanContext
import io.opentelemetry.api.trace.SpanKind
import io.opentelemetry.api.trace.TraceFlags
import io.opentelemetry.api.trace.TraceState
import io.opentelemetry.api.trace.Span
import io.opentelemetry.context.Context
import io.opentelemetry.instrumentation.ktor.v3_0.KtorServerTelemetry
import io.opentelemetry.sdk.OpenTelemetrySdk
import io.opentelemetry.sdk.testing.exporter.InMemorySpanExporter
import io.opentelemetry.sdk.trace.SdkTracerProvider
import io.opentelemetry.sdk.trace.export.SimpleSpanProcessor
import io.opentelemetry.sdk.trace.samplers.Sampler
import io.opentelemetry.sdk.trace.samplers.SamplingDecision
import io.opentelemetry.semconv.UrlAttributes
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.util.concurrent.TimeUnit

/**
 * PathExcludingSamplerのテスト
 * 除外パスのサーバースパンだけが落ち、それ以外はdelegateの判定になることを検証する
 */
class PathExcludingSamplerTest {

    // 本番と同じくparentBased(alwaysOn)に委譲する
    private val sampler = PathExcludingSampler(
        listOf("/api/v1/commons/server/players"),
        Sampler.parentBased(Sampler.alwaysOn()),
    )

    // テスト用の固定トレースID
    private val traceId = "0af7651916cd43dd8448eb211c80319c"

    /**
     * 指定した種類とパスでサンプリング判定を行う
     */
    private fun decide(kind: SpanKind, path: String, parent: Context = Context.root()): SamplingDecision =
        sampler.shouldSample(
            parent,
            traceId,
            "GET",
            kind,
            Attributes.of(UrlAttributes.URL_PATH, path),
            emptyList(),
        ).decision

    @Test
    @DisplayName("Drops server spans for an excluded path, even with a sampled remote parent")
    fun dropsExcludedServerSpan() {
        assertEquals(SamplingDecision.DROP, decide(SpanKind.SERVER, "/api/v1/commons/server/players"))
        assertEquals(SamplingDecision.DROP, decide(SpanKind.SERVER, "/api/v1/commons/server/players/"))

        // traceparentでサンプリング済みの親が渡されても除外する
        val remoteParent = Context.root().with(
            Span.wrap(
                SpanContext.createFromRemoteParent(traceId, "b7ad6b7169203331", TraceFlags.getSampled(), TraceState.getDefault())
            )
        )
        assertEquals(SamplingDecision.DROP, decide(SpanKind.SERVER, "/api/v1/commons/server/players", remoteParent))
    }

    @Test
    @DisplayName("Drops only excluded paths in a real Ktor server")
    fun dropsExcludedPathInKtor() = testApplication {
        // 本番と同じSamplerを設定したSDKをKtorServerTelemetryに渡す
        val exporter = InMemorySpanExporter.create()
        val tracerProvider = SdkTracerProvider.builder()
            .setSampler(sampler)
            .addSpanProcessor(SimpleSpanProcessor.create(exporter))
            .build()
        val openTelemetry = OpenTelemetrySdk.builder().setTracerProvider(tracerProvider).build()

        application {
            install(KtorServerTelemetry) { setOpenTelemetry(openTelemetry) }
            routing {
                get("/api/v1/commons/server/players") { call.respondText("[]") }
                get("/api/v1/other") { call.respondText("ok") }
            }
        }

        client.get("/api/v1/commons/server/players")
        client.get("/api/v1/other")
        tracerProvider.forceFlush().join(5, TimeUnit.SECONDS)

        // 除外パスのスパンは出力されず、それ以外のパスだけが残る
        val paths = exporter.finishedSpanItems
            .filter { it.kind == SpanKind.SERVER }
            .map { it.attributes.get(UrlAttributes.URL_PATH) }
        assertEquals(listOf("/api/v1/other"), paths)
        tracerProvider.shutdown()
    }
}
