package party.morino.mineauth.core.web.telemetry

import io.opentelemetry.api.common.Attributes
import io.opentelemetry.api.trace.SpanKind
import io.opentelemetry.context.Context
import io.opentelemetry.sdk.trace.data.LinkData
import io.opentelemetry.sdk.trace.samplers.Sampler
import io.opentelemetry.sdk.trace.samplers.SamplingResult
import io.opentelemetry.semconv.UrlAttributes

/**
 * 指定したパスへのHTTPリクエストのトレースを記録しないSampler。
 *
 * 背景:
 * 定期的にポーリングされるエンドポイント（オンラインプレイヤー一覧やJWKsなど）は
 * トレースの大半を占める一方で調査の役に立たず、バックエンドの容量と保持期間を圧迫する。
 *
 * サーバースパンの開始時属性url.path（テンプレート化前の実際のパス）が除外対象と一致した場合はDROPする。
 * 判定はdelegate（通常はparentBased）より先に行うので、クライアントがtraceparentを送ってきても除外される。
 * リクエスト内で作られる子スパン（DBなど）は、親がサンプリングされないためdelegateのparentBasedで落ちる。
 *
 * @param excludedPaths 除外するリクエストパス（完全一致。末尾の/は無視する）
 * @property delegate 除外対象でない場合に判定を任せるSampler
 */
class PathExcludingSampler(
    excludedPaths: Collection<String>,
    private val delegate: Sampler,
) : Sampler {
    // 比較のため末尾の/を取り除いて保持する（"/"だけのパスは空文字にしない）
    private val excludedPaths: Set<String> = excludedPaths.map { it.withoutTrailingSlash() }.toSet()

    override fun shouldSample(
        parentContext: Context,
        traceId: String,
        name: String,
        spanKind: SpanKind,
        attributes: Attributes,
        parentLinks: List<LinkData>,
    ): SamplingResult {
        // HTTPサーバースパン以外（DBやクライアント呼び出し）は除外判定の対象外
        if (spanKind == SpanKind.SERVER) {
            val path = attributes.get(UrlAttributes.URL_PATH)
            // 除外対象のパスならトレースごと記録しない
            if (path != null && path.withoutTrailingSlash() in excludedPaths) {
                return SamplingResult.drop()
            }
        }
        return delegate.shouldSample(parentContext, traceId, name, spanKind, attributes, parentLinks)
    }

    override fun getDescription(): String =
        "PathExcludingSampler{excludedPaths=$excludedPaths, delegate=${delegate.description}}"

    // 末尾の/を取り除く（ルートパス"/"はそのまま残す）
    private fun String.withoutTrailingSlash(): String = if (length > 1) removeSuffix("/") else this
}
