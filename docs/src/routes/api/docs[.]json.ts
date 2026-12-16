import { createFileRoute } from "@tanstack/react-router";

import { buildDocsIndex } from "@/lib/docs-index";

// プリレンダー時にページツリーとページの索引を api/docs.json として書き出す
// ブラウザでのページ遷移は、この索引からページを探してサイドバーを描画する
export const Route = createFileRoute("/api/docs.json")({
    server: {
        handlers: {
            GET: async () => Response.json(await buildDocsIndex()),
        },
    },
});
