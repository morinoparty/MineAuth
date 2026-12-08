import { Info } from "lucide-react";
import { css } from "styled-system/css";

interface NoticeBannerProps {
  /** 表示する文言。未知のお知らせで文言が無い場合は undefined */
  text: string | undefined;
}

/** サーバーから渡されたお知らせ（ログインの期限切れ、アカウントの削除など）をフォームの上に表示する */
export const NoticeBanner = ({ text }: NoticeBannerProps) => (
  // 画面を開いた直後に読み上げられるよう status にする。未知の種類は文言が無いので表示しない
  text ? (
    <p
      role="status"
      className={css({
        display: "flex",
        alignItems: "flex-start",
        gap: "3",
        p: "3",
        borderWidth: "1px",
        borderColor: "border.subtle",
        borderRadius: "l3",
        bg: "colorPalette.surface",
        textStyle: "sm",
        color: "colorPalette.fg",
      })}
    >
      <Info aria-hidden size={18} className={css({ flexShrink: "0", mt: "0.5" })} />
      {text}
    </p>
  ) : null
);
