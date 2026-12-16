import { createFileRoute, Outlet } from "@tanstack/react-router";
import { useFumadocsLoader } from "fumadocs-core/source/client";
import { DocsLayout } from "fumadocs-ui/layouts/docs";

import { loadDocsIndex } from "@/lib/docs-index";
import { baseOptions } from "@/lib/layout.shared";

// ドキュメントのページに共通するレイアウト (パスを持たないルート)
// ページツリーはすべてのページで同じなので、索引 (api/docs.json) から一度だけ読み、ページ遷移では読み直さない
export const Route = createFileRoute("/_docs")({
    component: Layout,
    loader: async () => ({ tree: (await loadDocsIndex()).tree }),
    staleTime: Infinity,
});

function Layout() {
    const { tree } = useFumadocsLoader(Route.useLoaderData());

    return (
        <DocsLayout {...baseOptions()} tree={tree}>
            <Outlet />
        </DocsLayout>
    );
}
