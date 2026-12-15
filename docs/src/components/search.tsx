import { experimental_useSearch as useSearch } from "fumadocs-core/search/client";
import {
    SearchDialog,
    SearchDialogClose,
    SearchDialogContent,
    SearchDialogHeader,
    SearchDialogIcon,
    SearchDialogInput,
    SearchDialogList,
    SearchDialogOverlay,
    type SharedProps,
} from "fumadocs-ui/components/dialog/search";

import { searchDocs, toKeywords } from "@/lib/search";

// 静的サイトとして配信するため、ビルド時に書き出した検索インデックスをブラウザで読み込んで検索する
export default function DefaultSearchDialog(props: SharedProps) {
    const search = useSearch(searchDocs);
    // 一致箇所の強調は空白区切りの語ごとに行われるため、助詞を除いた検索語を渡す
    const data = search.data && { ...search.data, query: toKeywords(search.data.query) };

    return (
        <SearchDialog {...search} data={data} {...props}>
            <SearchDialogOverlay />
            <SearchDialogContent>
                <SearchDialogHeader>
                    <SearchDialogIcon />
                    <SearchDialogInput />
                    <SearchDialogClose />
                </SearchDialogHeader>
                <SearchDialogList />
            </SearchDialogContent>
        </SearchDialog>
    );
}
