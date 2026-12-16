// 静的ホスティングが存在しない URL で返す 404.html (src/routes/404.tsx から書き出す) に付ける目印
// ブラウザでは、この目印があるかどうかで 404.html を開いたことを判定する (src/router.tsx)
export const notFoundMeta = { name: "docs-page", content: "not-found" } as const;

/**
 * 404.html を開いたときの、base (BASE_PATH) を除いたパス名を返す。404.html でなければ undefined を返す
 *
 * 404.html は /404 ルートから書き出すが、ブラウザでは存在しない URL (例: /foo/) のまま開かれる
 * そのまま解釈するとドキュメントの splat ルートに一致してサーバーの HTML と食い違い、ハイドレーションに失敗する (React #418)
 */
export function notFoundPathname(): string | undefined {
    // プリレンダー (サーバー) では判定しない
    if (typeof document === "undefined") return undefined;
    const meta = document.querySelector(`meta[name="${notFoundMeta.name}"]`);
    if (meta?.getAttribute("content") !== notFoundMeta.content) return undefined;

    // ルーターの rewrite.input には base を外したパスが渡るため、ここでも外しておく
    const base = import.meta.env.BASE_URL.replace(/\/+$/, "");
    const { pathname } = window.location;
    return base && pathname.toLowerCase().startsWith(`${base.toLowerCase()}/`) ? pathname.slice(base.length) : pathname;
}
