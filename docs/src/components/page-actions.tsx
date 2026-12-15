import { buttonVariants } from "fumadocs-ui/components/ui/button";
import { Popover, PopoverContent, PopoverTrigger } from "fumadocs-ui/components/ui/popover";
import { MarkdownCopyButton } from "fumadocs-ui/layouts/docs/page";
import { ChevronDown, ExternalLink, FileText } from "lucide-react";
import type { ReactNode } from "react";

import { gitConfig, llmsFullPath } from "@/lib/shared";

import { BrandIcon } from "./brand-icon";

interface PageActionsProps {
    /** content/docs からの相対パス */
    path: string;
    title: string;
}

/** ドキュメントの全文をコピーするボタンと、表示中のページについて AI に質問するメニュー */
export function PageActions(props: PageActionsProps) {
    return (
        <div className="not-prose flex flex-row flex-wrap items-center gap-2 border-b pb-6">
            <MarkdownCopyButton markdownUrl={llmsFullPath} />
            <Popover>
                <PopoverTrigger className={buttonVariants({ variant: "secondary", size: "sm", className: "gap-2" })}>
                    AI に質問
                    <ChevronDown className="size-3.5 text-fd-muted-foreground" />
                </PopoverTrigger>
                <PopoverContent className="flex flex-col">
                    <AskAiMenu {...props} />
                </PopoverContent>
            </Popover>
        </div>
    );
}

/** メニューの中身。開いたときにブラウザでだけ描画されるため、window を参照してよい */
function AskAiMenu({ path, title }: PageActionsProps) {
    const { origin, pathname } = window.location;
    const llmsFullUrl = `${import.meta.env.BASE_URL}${llmsFullPath.slice(1)}`;
    // ほかのページの内容も踏まえて答えられるよう全文を渡し、そのうえで表示中のページを示す
    const prompt = `${origin}${llmsFullUrl} を読んでください。特に「${title}」のページ (${origin}${pathname}) について質問があります。`;

    return (
        <>
            <MenuLink
                href={`https://chatgpt.com/?${new URLSearchParams({ prompt, hints: "search" })}`}
                icon={<BrandIcon name="ChatGPT" />}
            >
                ChatGPT で質問
            </MenuLink>
            <MenuLink
                href={`https://claude.ai/new?${new URLSearchParams({ q: prompt })}`}
                icon={<BrandIcon name="Claude" />}
            >
                Claude で質問
            </MenuLink>
            {/* Gemini は URL で質問文を渡せないため、貼り付けてもらう */}
            <MenuLink
                href="https://gemini.google.com/app"
                icon={<BrandIcon name="Gemini" />}
                onClick={() => void navigator.clipboard.writeText(prompt)}
            >
                質問文をコピーして Gemini を開く
            </MenuLink>
            <MenuLink
                href={`https://cursor.com/link/prompt?${new URLSearchParams({ text: prompt })}`}
                icon={<BrandIcon name="Cursor" />}
            >
                Cursor で質問
            </MenuLink>
            <MenuLink href={llmsFullUrl} icon={<FileText />}>
                全文を Markdown で表示
            </MenuLink>
            <MenuLink
                href={`https://github.com/${gitConfig.user}/${gitConfig.repo}/blob/${gitConfig.branch}/docs/content/docs/${path}`}
                icon={<BrandIcon name="GitHub" />}
            >
                GitHub でこのページを開く
            </MenuLink>
        </>
    );
}

function MenuLink(props: { href: string; icon: ReactNode; onClick?: () => void; children: ReactNode }) {
    return (
        <a
            href={props.href}
            target="_blank"
            rel="noreferrer noopener"
            onClick={props.onClick}
            className="inline-flex items-center gap-2 rounded-lg p-2 text-sm hover:bg-fd-accent hover:text-fd-accent-foreground [&_svg]:size-4"
        >
            {props.icon}
            {props.children}
            <ExternalLink className="ms-auto text-fd-muted-foreground" />
        </a>
    );
}
