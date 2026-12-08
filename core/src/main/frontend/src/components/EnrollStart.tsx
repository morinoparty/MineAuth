import { useEffect, useRef, useState } from "react";
import { css } from "styled-system/css";
import { Button, Field } from "../chlorophyll";
import type { Messages } from "../i18n";
import { largeInput, largeLabel } from "./fieldSize";

interface EnrollStartProps {
  messages: Messages;
}

/** /ma register のリンクのトークン（base64url で 43 文字）。サーバーの SessionSecrets.isWellFormedToken と同じ形 */
const TOKEN_PATTERN = /^[A-Za-z0-9_-]{43}$/;

/**
 * URL のフラグメント（#token=...）からトークンを読む。
 * フラグメントはサーバーへ送られずアクセスログにも残らないので、リンクのトークンはここに入っている
 */
const readFragmentToken = (): string | null => {
  const token = new URLSearchParams(location.hash.slice(1)).get("token");
  return token != null && TOKEN_PATTERN.test(token) ? token : null;
};

/**
 * 登録の最初の段階。
 * リンクから開いた場合はトークンを自動で送り、そうでなければプレイヤー名とコードの入力欄を表示する
 */
export const EnrollStart = ({ messages }: EnrollStartProps) => {
  const tokenFormRef = useRef<HTMLFormElement>(null);
  // StrictMode では effect が 2 回走るので、トークンを 2 回送らないようにする（トークンは使い捨て）
  const sentRef = useRef(false);
  const [token] = useState(readFragmentToken);
  const [submitting, setSubmitting] = useState(false);

  useEffect(() => {
    // トークンが不正でも、フラグメントは履歴やブックマークに残さないよう消す
    if (location.hash.includes("token=")) {
      history.replaceState(null, "", location.pathname + location.search);
    }
    if (token == null || sentRef.current) return;
    sentRef.current = true;
    // フラグメントを消した後に送るので、送信先の URL にもトークンは残らない
    tokenFormRef.current?.submit();
  }, [token]);

  if (token != null) {
    return (
      <form ref={tokenFormRef} method="post">
        <input type="hidden" name="mineauth_action" value="enroll_start" />
        <input type="hidden" name="token" value={token} />
        <p role="status" className={css({ textStyle: "lg", color: "fg.muted" })}>
          {messages.enrollChecking}
        </p>
      </form>
    );
  }

  return (
    <form method="post" onSubmit={() => setSubmitting(true)} className={css({ display: "flex", flexDirection: "column", gap: "6" })}>
      <div className={css({ display: "flex", flexDirection: "column", gap: "2" })}>
        <h1 className={css({ textStyle: { base: "3xl", md: "4xl" }, fontWeight: "bold", color: "colorPalette.12" })}>{messages.enrollTitle}</h1>
        <p className={css({ textStyle: "lg", color: "fg.muted" })}>
          {messages.enrollStartDescription} <code className={css({ fontFamily: "mono", color: "colorPalette.fg" })}>/ma register</code>
        </p>
        <p className={css({ textStyle: "lg", color: "fg.muted" })}>{messages.enrollStartCommandAfter}</p>
      </div>

      <input type="hidden" name="mineauth_action" value="enroll_start" />
      <Field.Root required>
        <Field.Label className={largeLabel}>{messages.playerNameLabel}</Field.Label>
        <Field.Input name="player_name" type="text" autoComplete="username" placeholder="Steve" className={largeInput} />
      </Field.Root>
      <Field.Root required>
        <Field.Label className={largeLabel}>{messages.enrollCodeLabel}</Field.Label>
        {/* コードは区切りや小文字があってもサーバーが正規化するので、形式は緩く受け付ける */}
        <Field.Input
          name="code"
          type="text"
          autoComplete="one-time-code"
          autoCapitalize="characters"
          spellCheck={false}
          placeholder="XXXX-XXXX"
          maxLength={12}
          className={css({ height: "14", px: "4", textStyle: "lg", fontFamily: "mono", letterSpacing: "wider" })}
        />
      </Field.Root>

      <Button type="submit" intent="primary" size="lg" disabled={submitting} className={css({ width: "full", height: "14", textStyle: "lg" })}>
        {messages.enrollStartSubmit}
      </Button>
    </form>
  );
};
