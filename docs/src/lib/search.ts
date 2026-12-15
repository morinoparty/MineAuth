import { staticClient } from "fumadocs-core/search/client/orama-static";

import { searchIndexUrl } from "./shared";

// 検索語としては意味を持たず、ほぼすべての文に一致してしまう助詞
const particles = new Set(["の", "を", "に", "は", "が", "で", "と", "も", "へ", "や"]);

// インデックスは URL ごとにキャッシュされるため、条件の違うクライアントを並べても読み込みは 1 回で済む
// 上から順に試し、最初に見つかった結果を使う
const clients = [
    // すべての語を含むもの
    staticClient({ from: searchIndexUrl, search: { threshold: 0 } }),
    // いずれかの語を含むもの (「ページを追加したい」のような文での検索)
    staticClient({ from: searchIndexUrl }),
    // 1 文字違いまで許すもの (basepath → BASE_PATH)。短い日本語の語では無関係な語にも一致するため、最後に試す
    staticClient({ from: searchIndexUrl, search: { threshold: 0, tolerance: 1 } }),
];

/**
 * 検索語から助詞を取り除き、空白区切りにする (開発サーバーの起動 → 開発サーバー 起動)
 *
 * 助詞だけの検索語や、Intl.Segmenter のないブラウザでは、入力をそのまま返す
 */
export function toKeywords(query: string): string {
    if (typeof Intl.Segmenter !== "function") return query;

    const segments = new Intl.Segmenter("ja", { granularity: "word" }).segment(query);
    const keywords = Array.from(segments, ({ segment }) => (particles.has(segment) ? " " : segment))
        .join("")
        .trim();
    return keywords || query;
}

/** 厳しい条件から順に検索し、最初に見つかった結果を返す */
export async function searchDocs(query: string) {
    const keywords = toKeywords(query);
    for (const client of clients) {
        const results = await client.search(keywords);
        if (results.length > 0) return results;
    }
    return [];
}
