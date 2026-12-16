import { createRouter as createTanStackRouter } from "@tanstack/react-router";

import { NotFound } from "@/components/not-found";
import { notFoundPathname } from "@/lib/not-found";

import { routeTree } from "./routeTree.gen";

// 末尾のスラッシュの有無を区別せずにパス名を比べる
const trimSlash = (pathname: string) => pathname.replace(/\/+$/, "");

export function getRouter() {
    // 404.html を開いた URL (存在しないページ) は、サーバーで描画した /404 ルートとして解釈する
    // こうしないとブラウザではドキュメントの splat ルートに一致し、サーバーの HTML と食い違ってハイドレーションに失敗する
    const notFound = notFoundPathname();

    return createTanStackRouter({
        routeTree,
        defaultPreload: "intent",
        scrollRestoration: true,
        defaultNotFoundComponent: NotFound,
        // 静的ホスティングで dir/index.html に解決されるよう、URL は末尾スラッシュ付きにそろえる
        trailingSlash: "always",
        // PR コメントなどから dir/index.html を直接開いた場合も、dir/ と同じルートとして解釈する
        // url には base (BASE_PATH) を外したパスが渡る
        rewrite: {
            input: ({ url }) => {
                // アドレスバーの URL はそのままに、ルートの一致だけを /404 にする
                if (notFound !== undefined && trimSlash(url.pathname) === trimSlash(notFound)) {
                    url.pathname = "/404/";
                    return url;
                }
                if (!url.pathname.endsWith("/index.html")) return undefined;
                url.pathname = url.pathname.slice(0, -"index.html".length);
                return url;
            },
            // ルーターが URL を組み立て直すとき (BASE_PATH があると読み込み直後に行われる) は、/404 を開いた URL に戻す
            output: ({ url }) => {
                if (notFound === undefined || url.pathname !== "/404/") return undefined;
                url.pathname = notFound;
                return url;
            },
        },
    });
}
