import { KeyRound } from "lucide-react";
import { type FormEvent, useRef, useState } from "react";
import { css } from "styled-system/css";
import { Button, Field } from "../chlorophyll";
import type { Messages } from "../i18n";
import type { EnrollModel } from "../model";
import { createPasskey, isWebAuthnSupported, type WebAuthnFailure } from "../webauthn";
import { largeInput, largeLabel } from "./fieldSize";

interface EnrollCreateProps {
  model: EnrollModel;
  messages: Messages;
}

/** passkey の名前の上限（サーバーの PasskeyService.NICKNAME_MAX_LENGTH と同じ） */
const NICKNAME_MAX_LENGTH = 64;

/** passkey の名前の初期値。/ma passkey list で見分けやすいよう、端末の種類を推測する */
const guessDeviceName = (): string => {
  const ua = navigator.userAgent;
  if (/iPhone/.test(ua)) return "iPhone";
  if (/iPad/.test(ua)) return "iPad";
  if (/Android/.test(ua)) return "Android";
  if (/Macintosh|Mac OS X/.test(ua)) return "Mac";
  if (/Windows/.test(ua)) return "Windows";
  if (/CrOS/.test(ua)) return "Chromebook";
  if (/Linux/.test(ua)) return "Linux";
  return "Passkey";
};

/**
 * passkey を作る段階。
 * ボタンで navigator.credentials.create() を呼び、結果を enroll_finish で送る。
 * 取り消した場合は送信せず、同じオプションでやり直せるようにする
 */
export const EnrollCreate = ({ model, messages }: EnrollCreateProps) => {
  const formRef = useRef<HTMLFormElement>(null);
  const credentialRef = useRef<HTMLInputElement>(null);
  const [busy, setBusy] = useState(false);
  const [failure, setFailure] = useState<WebAuthnFailure | null>(null);
  const [defaultNickname] = useState(guessDeviceName);
  const options = model.creationOptions;
  const supported = isWebAuthnSupported() && options != null;

  /**
   * passkey を作る。Enter キーでの送信もここを通す（結果の無い enroll_finish を送らないため）。
   * Safari はクリックから同期的に呼ばれないと WebAuthn を拒否するので、createPasskey の前に await を挟まない
   */
  const create = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    if (options == null || busy) return;
    setBusy(true);
    setFailure(null);
    void createPasskey(options).then((result) => {
      if (!result.ok) {
        setFailure(result.failure);
        setBusy(false);
        return;
      }
      if (credentialRef.current && formRef.current) {
        credentialRef.current.value = result.credential;
        // submit() は submit イベントを発火しないので、この onSubmit を再び通らずにそのまま送られる
        formRef.current.submit();
      }
    });
  };

  /** 失敗の種類ごとの文言 */
  const failureMessage = (value: WebAuthnFailure): string =>
    value === "cancelled" ? messages.enrollCancelled : value === "already_registered" ? messages.enrollAlreadyRegistered : messages.enrollError;

  return (
    <form ref={formRef} method="post" onSubmit={create} className={css({ display: "flex", flexDirection: "column", gap: "6" })}>
      <div className={css({ display: "flex", flexDirection: "column", gap: "2" })}>
        <h1 className={css({ textStyle: { base: "3xl", md: "4xl" }, fontWeight: "bold", color: "colorPalette.12" })}>
          {messages.enrollCreateTitle(model.playerName ?? "")}
        </h1>
        <p className={css({ textStyle: "lg", color: "fg.muted" })}>{messages.enrollCreateDescription}</p>
      </div>

      <input type="hidden" name="mineauth_action" value="enroll_finish" />
      {/* navigator.credentials.create() の結果（toJSON() の JSON）を入れてから送信する */}
      <input ref={credentialRef} type="hidden" name="credential" value="" />
      <Field.Root>
        <Field.Label className={largeLabel}>{messages.nicknameLabel}</Field.Label>
        <Field.Input name="nickname" type="text" autoComplete="off" maxLength={NICKNAME_MAX_LENGTH} defaultValue={defaultNickname} className={largeInput} />
        <Field.HelperText>{messages.nicknameHint}</Field.HelperText>
      </Field.Root>

      {supported ? (
        <Button type="submit" intent="primary" size="lg" disabled={busy} className={css({ width: "full", height: "14", textStyle: "lg" })}>
          <KeyRound aria-hidden size={20} />
          {messages.createPasskey}
        </Button>
      ) : (
        <p role="alert" className={css({ textStyle: "md", color: "fg.error" })}>
          {messages.enrollUnsupported}
        </p>
      )}
      {failure != null && (
        <p role="alert" className={css({ textStyle: "md", color: "fg.error" })}>
          {failureMessage(failure)}
        </p>
      )}
    </form>
  );
};
