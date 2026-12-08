import { TriangleAlert } from "lucide-react";
import { useCallback, useEffect, useRef, useState } from "react";
import { css } from "styled-system/css";
import { Button } from "../chlorophyll";
import type { Messages } from "../i18n";
import type { ApprovalView, AuthorizeModel } from "../model";
import { ApprovalStartForm } from "./ApprovalStartForm";
import { AuthorizeHiddenFields } from "./AuthorizeHiddenFields";
import { CommandCopy } from "./CommandCopy";

interface ApprovalPanelProps {
  model: AuthorizeModel;
  approval: ApprovalView;
  /** 「このブラウザでログインしたままにする」の現在の値 */
  remember: boolean;
  messages: Messages;
}

/** 承認されたかを確かめに行く間隔。送信のたびに画面ごと読み直すので、読み込みのたびに 1 回だけ予約する */
const POLL_DELAY_MS = 5000;

/** タブが見える状態に戻ったときは、待たせずに少しだけ置いて確かめる */
const RESUME_DELAY_MS = 1000;

/** 残り時間を m:ss で表す */
const formatRemaining = (ms: number): string => {
  const totalSeconds = Math.max(0, Math.ceil(ms / 1000));
  const minutes = Math.floor(totalSeconds / 60);
  const seconds = totalSeconds % 60;
  return `${minutes}:${String(seconds).padStart(2, "0")}`;
};

/**
 * ゲーム内で承認するログインのコード表示。
 * コードと /ma approve のコマンド、残り時間を表示し、承認されたかを approval_complete の送信で確かめる。
 * 承認されていればサーバーが redirect_uri へ 302 で返し、まだなら同じコードを表示した画面が返る
 */
export const ApprovalPanel = ({ model, approval, remember, messages }: ApprovalPanelProps) => {
  const formRef = useRef<HTMLFormElement>(null);
  // 自動送信と手での送信が重ならないよう、一度送ったら二度と送らない
  const submittedRef = useRef(false);
  const [submitting, setSubmitting] = useState(false);
  const [now, setNow] = useState(() => Date.now());
  const expired = now >= approval.expiresAt;

  // 残り時間の表示を 1 秒ごとに更新する。期限が過ぎたら止める
  useEffect(() => {
    if (expired) return;
    const timer = setInterval(() => setNow(Date.now()), 1000);
    return () => clearInterval(timer);
  }, [expired]);

  /** approval_complete を送る。期限切れのコードは必ず無効なので送らない */
  const submit = useCallback(() => {
    if (submittedRef.current || Date.now() >= approval.expiresAt) return;
    submittedRef.current = true;
    setSubmitting(true);
    // submit() は submit イベントを発火しないので、二重送信の判定はここだけで行う
    formRef.current?.submit();
  }, [approval.expiresAt]);

  // タブが見えている間だけ、少し待ってから自動で確かめる。裏にある間は送らず、見える状態に戻ったら確かめる
  useEffect(() => {
    if (expired) return;
    let timer: ReturnType<typeof setTimeout> | undefined;
    const schedule = (delay: number) => {
      clearTimeout(timer);
      if (document.visibilityState === "visible") timer = setTimeout(submit, delay);
    };
    const onVisibilityChange = () => schedule(RESUME_DELAY_MS);
    schedule(POLL_DELAY_MS);
    document.addEventListener("visibilitychange", onVisibilityChange);
    return () => {
      clearTimeout(timer);
      document.removeEventListener("visibilitychange", onVisibilityChange);
    };
  }, [expired, submit]);

  return (
    <div
      className={css({
        display: "flex",
        flexDirection: "column",
        gap: "4",
        p: "5",
        borderWidth: "1px",
        borderColor: "colorPalette.border.subtle",
        borderRadius: "l3",
        bg: "colorPalette.2",
      })}
    >
      <p className={css({ textStyle: "xl", fontWeight: "bold", color: "colorPalette.12" })}>{messages.approvalTitle}</p>

      {expired ? (
        <>
          <p role="alert" className={css({ textStyle: "md", color: "fg.error" })}>
            {messages.approvalExpired}
          </p>
          <ApprovalStartForm model={model}>{messages.approvalRestart}</ApprovalStartForm>
        </>
      ) : (
        <>
          {/* コードは読み間違えないよう大きく等幅で表示する */}
          <p
            className={css({
              fontFamily: "mono",
              fontWeight: "bold",
              textStyle: { base: "4xl", md: "5xl" },
              letterSpacing: "wider",
              textAlign: "center",
              color: "colorPalette.12",
            })}
          >
            {approval.code}
          </p>
          <p className={css({ textStyle: "md", color: "fg.muted" })}>{messages.approvalInstructions}</p>
          <CommandCopy command={`/ma approve ${approval.code}`} messages={messages} />
          <p className={css({ display: "flex", justifyContent: "space-between", gap: "3", textStyle: "sm", color: "fg.muted" })}>
            <span aria-live="polite">{messages.approvalWaiting}</span>
            {/* 毎秒変わるので読み上げの対象にしない */}
            <span className={css({ fontVariantNumeric: "tabular-nums", flexShrink: "0" })}>
              {messages.approvalExpiresIn(formatRemaining(approval.expiresAt - now))}
            </span>
          </p>

          {/* 自動送信と同じ submit() を通すため、ボタンは type="button" にして form.submit() で送る */}
          <form ref={formRef} method="post">
            <AuthorizeHiddenFields model={model} />
            <input type="hidden" name="mineauth_action" value="approval_complete" />
            <input type="hidden" name="approval_code" value={approval.code} />
            {remember && <input type="hidden" name="remember" value="on" />}
            {model.csrfToken != null && <input type="hidden" name="csrf_token" value={model.csrfToken} />}
            <Button type="button" intent="primary" size="lg" disabled={submitting} onClick={submit} className={css({ width: "full", height: "14", textStyle: "lg" })}>
              {messages.approvalContinue}
            </Button>
          </form>
        </>
      )}

      {/* 他人が用意したコードを承認させる攻撃への注意 */}
      <p className={css({ display: "flex", alignItems: "flex-start", gap: "2", textStyle: "sm", color: "fg" })}>
        <TriangleAlert aria-hidden size={18} className={css({ flexShrink: "0", mt: "0.5" })} />
        {messages.approvalWarning}
      </p>
    </div>
  );
};
