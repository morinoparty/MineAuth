import type { ReactNode } from "react";
import { useState } from "react";
import { css } from "styled-system/css";
import { Button } from "../chlorophyll";
import type { AuthorizeModel } from "../model";
import { AuthorizeHiddenFields } from "./AuthorizeHiddenFields";

interface ApprovalStartFormProps {
  model: AuthorizeModel;
  /** ボタンの文言（最初の開始と、期限切れ後の再発行で変える） */
  children: ReactNode;
  disabled?: boolean;
}

/**
 * ゲーム内で承認するログインを始めるフォーム。
 * サーバーはコードを発行して、コードを表示した認可画面を返す（remember はここでは使われないので送らない）
 */
export const ApprovalStartForm = ({ model, children, disabled }: ApprovalStartFormProps) => {
  // 二重送信でコードを 2 つ発行しないよう、送信後はボタンを無効にする
  const [submitting, setSubmitting] = useState(false);

  return (
    <form method="post" onSubmit={() => setSubmitting(true)} className={css({ width: "full" })}>
      <AuthorizeHiddenFields model={model} />
      <input type="hidden" name="mineauth_action" value="approval_start" />
      <Button type="submit" intent="secondary" size="lg" disabled={disabled || submitting} className={css({ width: "full", height: "14", textStyle: "lg" })}>
        {children}
      </Button>
    </form>
  );
};
