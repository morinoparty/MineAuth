import type { SerializedPageTree } from "fumadocs-core/source/client";

import { docsIndexUrl } from "./shared";
import { source } from "./source";

export interface DocsIndexPage {
    path: string;
    title?: string;
    description?: string;
}

// ページツリーと、スラッグ (`/` 区切り) からページへの対応
export interface DocsIndex {
    tree: SerializedPageTree;
    pages: Record<string, DocsIndexPage>;
}

// fumadocs-mdx の meta ファイルとページ一覧はサーバー (プリレンダー) でしか読めず、ブラウザの source は空になる
// そのためサーバーで組み立てた索引を api/docs.json として書き出し、ブラウザではそれを読む
let built: Promise<DocsIndex> | undefined;
let fetched: Promise<DocsIndex> | undefined;

export function buildDocsIndex(): Promise<DocsIndex> {
    built ??= (async () => ({
        tree: await source.serializePageTree(source.getPageTree()),
        pages: Object.fromEntries(
            source
                .getPages()
                .map((page) => [
                    page.slugs.join("/"),
                    { path: page.path, title: page.data.title, description: page.data.description },
                ]),
        ),
    }))();
    return built;
}

export function loadDocsIndex(): Promise<DocsIndex> {
    if (import.meta.env.SSR) return buildDocsIndex();

    fetched ??= fetch(docsIndexUrl)
        .then((res) => {
            if (!res.ok) throw new Error(`failed to fetch ${docsIndexUrl}: ${res.status}`);
            return res.json() as Promise<DocsIndex>;
        })
        .catch((error: unknown) => {
            // 失敗した結果は残さず、次の遷移で取り直す
            fetched = undefined;
            throw error;
        });
    return fetched;
}
