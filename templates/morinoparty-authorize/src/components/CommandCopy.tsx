import { Check, Copy } from "lucide-react";
import { useRef, useState } from "react";
import { css } from "styled-system/css";
import type { Messages } from "../i18n";

interface CommandCopyProps {
  /** 表示してコピーさせるコマンド */
  command: string;
  messages: Messages;
}

/**
 * ゲーム内で実行するコマンドとコピーボタン。
 * navigator.clipboard は安全なページ（https か localhost）でしか使えないため、
 * 使えない場合はコマンドの文字列を選択して、利用者が手でコピーできるようにする
 */
export const CommandCopy = ({ command, messages }: CommandCopyProps) => {
  const codeRef = useRef<HTMLElement>(null);
  const [copied, setCopied] = useState(false);

  /** コマンドの文字列を選択状態にする（クリップボードが使えない場合の代わり） */
  const selectCommand = () => {
    const element = codeRef.current;
    const selection = window.getSelection();
    if (!element || !selection) return;
    const range = document.createRange();
    range.selectNodeContents(element);
    selection.removeAllRanges();
    selection.addRange(range);
  };

  const copy = () => {
    if (navigator.clipboard === undefined) {
      selectCommand();
      return;
    }
    navigator.clipboard.writeText(command).then(
      () => {
        setCopied(true);
        // 少し経ったら元の表示に戻し、もう一度押せることを示す
        setTimeout(() => setCopied(false), 2000);
      },
      selectCommand,
    );
  };

  return (
    <div
      className={css({
        display: "flex",
        alignItems: "center",
        gap: "2",
        pl: "3",
        pr: "1.5",
        py: "1.5",
        borderWidth: "1px",
        borderColor: "border.subtle",
        borderRadius: "l2",
        bg: "bg.panel",
      })}
    >
      <code ref={codeRef} className={css({ flex: "1", minWidth: "0", fontFamily: "mono", textStyle: "md", color: "colorPalette.12", wordBreak: "break-all" })}>
        {command}
      </code>
      <button
        type="button"
        onClick={copy}
        className={css({
          display: "flex",
          alignItems: "center",
          gap: "1.5",
          flexShrink: "0",
          px: "3",
          py: "2",
          borderRadius: "l2",
          textStyle: "sm",
          color: "colorPalette.fg",
          cursor: "pointer",
          _hover: { bg: "colorPalette.surface" },
          _focusVisible: { outlineStyle: "solid", outlineWidth: "focus.ring", outlineColor: "colorPalette.focus.ring" },
        })}
      >
        {copied ? <Check aria-hidden size={16} /> : <Copy aria-hidden size={16} />}
        {/* コピーできたことを読み上げで伝える */}
        <span aria-live="polite">{copied ? messages.copied : messages.copy}</span>
      </button>
    </div>
  );
};
