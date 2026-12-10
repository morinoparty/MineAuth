import { KeyRound } from "lucide-react";
import { useRef, useState } from "react";
import { css } from "styled-system/css";
import { Button } from "../chlorophyll";
import type { Messages } from "../i18n";
import type { AuthorizeModel } from "../model";
import { getPasskey, isWebAuthnSupported, type WebAuthnFailure } from "../webauthn";
import { AuthorizeHiddenFields } from "./AuthorizeHiddenFields";
import { RememberCheckbox } from "./RememberCheckbox";

interface LoginFormProps {
  model: AuthorizeModel;
  messages: Messages;
  /** 記憶したアカウントがある場合に、アカウント選択へ戻る */
  onBackToAccounts?: () => void;
}

/**
 * passkey でログインして認可するフォーム。
 * POST /authorize が redirect_uri へ 302 で返すことで OAuth のフローが進むため、
 * fetch ではなくブラウザのネイティブなフォーム送信で現在の URL へ POST する
 */
export const LoginForm = ({ model, messages, onBackToAccounts }: LoginFormProps) => {
  const passkeyFormRef = useRef<HTMLFormElement>(null);
  const credentialRef = useRef<HTMLInputElement>(null);
  // passkey の確認中と送信後はボタンを無効にする
  const [passkeyBusy, setPasskeyBusy] = useState(false);
  const [passkeyFailure, setPasskeyFailure] = useState<WebAuthnFailure | null>(null);
  const [remember, setRemember] = useState(model.rememberDefault === true);
  const rememberAvailable = model.rememberAvailable === true;
  // サーバーが記憶を許可していない場合は remember を送らない
  const sendRemember = rememberAvailable && remember;
  const passkeyOptions = model.passkeyOptions;
  const passkeySupported = isWebAuthnSupported();

  /**
   * passkey でログインする。
   * Safari はクリックから同期的に呼ばれないと WebAuthn を拒否するので、getPasskey の前に await を挟まない
   */
  const signInWithPasskey = () => {
    if (passkeyOptions == null || passkeyBusy) return;
    setPasskeyBusy(true);
    setPasskeyFailure(null);
    void getPasskey(passkeyOptions).then((result) => {
      if (!result.ok) {
        // 取り消した場合も同じチャレンジでやり直せるので、送信せずにボタンを戻す
        setPasskeyFailure(result.failure);
        setPasskeyBusy(false);
        return;
      }
      if (credentialRef.current && passkeyFormRef.current) {
        credentialRef.current.value = result.credential;
        passkeyFormRef.current.submit();
      }
    });
  };

  return (
    <div className={css({ width: "full", display: "flex", flexDirection: "column", gap: "6" })}>
      <div className={css({ display: "flex", flexDirection: "column", gap: "2", mb: "2" })}>
        <h2 className={css({ textStyle: { base: "3xl", md: "4xl" }, fontWeight: "bold", color: "colorPalette.12" })}>{messages.signIn}</h2>
        <p className={css({ textStyle: "lg", color: "fg.muted" })}>{messages.signInDescription}</p>
      </div>

      {/* サーバーが記憶を許可している場合だけ表示する */}
      {rememberAvailable && <RememberCheckbox checked={remember} onChange={setRemember} messages={messages} />}

      {passkeySupported && passkeyOptions != null ? (
        <form ref={passkeyFormRef} method="post" className={css({ display: "flex", flexDirection: "column", gap: "3" })}>
          <AuthorizeHiddenFields model={model} />
          <input type="hidden" name="mineauth_action" value="passkey" />
          {/* navigator.credentials.get() の結果（toJSON() の JSON）を入れてから送信する */}
          <input ref={credentialRef} type="hidden" name="credential" value="" />
          {sendRemember && <input type="hidden" name="remember" value="on" />}
          {/* 記憶済みのブラウザでは、サーバーがこのトークンで既存のセッションにアカウントを追加する */}
          {model.csrfToken != null && <input type="hidden" name="csrf_token" value={model.csrfToken} />}
          <Button
            type="button"
            intent="primary"
            size="lg"
            disabled={passkeyBusy}
            onClick={signInWithPasskey}
            className={css({ width: "full", height: "14", textStyle: "lg" })}
          >
            <KeyRound aria-hidden size={20} />
            {messages.signInWithPasskey}
          </Button>
          {passkeyFailure != null && (
            <p role="alert" className={css({ textStyle: "md", color: "fg.error" })}>
              {passkeyFailure === "cancelled" ? messages.passkeyCancelled : messages.passkeyError}
            </p>
          )}
        </form>
      ) : (
        // http の IP アドレスなど、passkey を使えないページでは、対応した環境を使うよう案内する
        <p className={css({ textStyle: "md", color: "fg.muted" })}>{messages.passkeyUnsupported}</p>
      )}

      {onBackToAccounts && (
        <Button type="button" intent="plain" size="lg" disabled={passkeyBusy} onClick={onBackToAccounts} className={css({ width: "full" })}>
          {messages.backToAccounts}
        </Button>
      )}

      {/* passkey はゲーム内のコマンドで作るため、未登録のプレイヤー向けに案内する */}
      <div className={css({ display: "flex", flexDirection: "column", gap: "1", textStyle: "md", color: "fg.muted", textAlign: "center" })}>
        <p>
          {messages.noPasskey} <code className={css({ fontFamily: "mono", color: "colorPalette.fg" })}>/ma register</code> {messages.noPasskeyAfter}
        </p>
        {/* 認可画面は <baseUrl>/oauth2/authorize にあるので、登録画面 <baseUrl>/passkey/enroll は相対パスで指せる */}
        <a href="../passkey/enroll" className={css({ color: "colorPalette.fg", textDecoration: "underline", _hover: { color: "colorPalette.12" } })}>
          {messages.registerPasskeyLink}
        </a>
      </div>
    </div>
  );
};
