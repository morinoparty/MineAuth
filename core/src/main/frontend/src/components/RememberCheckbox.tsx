import { css } from "styled-system/css";
import type { Messages } from "../i18n";

interface RememberCheckboxProps {
  checked: boolean;
  onChange: (checked: boolean) => void;
  messages: Messages;
}

/**
 * 「このブラウザでログインしたままにする」のチェックボックス。
 * passkey とゲーム内承認の 2 つのフォームで同じ値を送るため、ここでは name を持たせず、
 * 各フォームが hidden の remember=on を付ける
 */
export const RememberCheckbox = ({ checked, onChange, messages }: RememberCheckboxProps) => (
  <label className={css({ display: "flex", alignItems: "flex-start", gap: "3", cursor: "pointer" })}>
    <input
      type="checkbox"
      checked={checked}
      onChange={(event) => onChange(event.target.checked)}
      className={css({ width: "5", height: "5", mt: "0.5", flexShrink: "0", accentColor: "colorPalette.solid", cursor: "pointer" })}
    />
    <span className={css({ display: "flex", flexDirection: "column", gap: "0.5" })}>
      <span className={css({ textStyle: "md", color: "colorPalette.fg" })}>{messages.rememberMe}</span>
      <span className={css({ textStyle: "sm", color: "fg.muted" })}>{messages.rememberMeHint}</span>
    </span>
  </label>
);
