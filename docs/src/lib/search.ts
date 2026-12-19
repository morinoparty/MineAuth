import { useStaticSearch } from "fumadocs-core/search/client";
import { useState } from "react";

import { searchIndexUrl } from "./shared";

// 検索語としては意味を持たず、ほぼすべての文に一致してしまう助詞
const particles = new Set(["の", "を", "に", "は", "が", "で", "と", "も", "へ", "や"]);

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

/**
 * 条件の違う検索を並べ、厳しい条件から順に、最初に見つかった結果を返す
 *
 * インデックスは URL ごとにキャッシュされるため、検索を並べても読み込みは 1 回で済む
 */
export function useDocsSearch() {
    // 入力欄には助詞を含む入力をそのまま表示し、検索には助詞を除いた語を渡す
    const [search, setSearch] = useState("");
    const stages = [
        // すべての語を含むもの
        useStaticSearch({ from: searchIndexUrl, search: { threshold: 0 } }),
        // いずれかの語を含むもの (「ページを追加したい」のような文での検索)
        useStaticSearch({ from: searchIndexUrl }),
        // 1 文字違いまで許すもの (basepath → BASE_PATH)。短い日本語の語では無関係な語にも一致するため、最後に試す
        useStaticSearch({ from: searchIndexUrl, search: { threshold: 0, tolerance: 1 } }),
    ];
    const isLoading = stages.some((stage) => stage.isLoading);
    const found = stages.find((stage) => stage.data?.items.length);

    return {
        search,
        onSearchChange: (value: string) => {
            setSearch(value);
            const keywords = toKeywords(value);
            for (const stage of stages) stage.onSearchChange(keywords);
        },
        isLoading,
        // 「見つかりませんでした」は、すべての検索が終わってから表示する
        data: (found ?? (isLoading ? undefined : stages[0]))?.data,
        error: stages.find((stage) => stage.error)?.error,
    };
}
