import { useState } from "react";
import { css } from "styled-system/css";
import type { Messages } from "../i18n";
import type { AuthorizeModel, AuthorizeNotice } from "../model";
import { AccountChooser } from "./AccountChooser";
import { ClientInfo } from "./ClientInfo";
import { LoginForm } from "./LoginForm";
import { NoticeBanner } from "./NoticeBanner";
import { PageShell } from "./PageShell";

interface AuthorizePageProps {
  model: AuthorizeModel;
  messages: Messages;
}

/** フォーム欄の表示。記憶したアカウントの選択か、passkey・ゲーム内承認のログインフォームか */
type FormMode = "chooser" | "login";

/** ログインし直しやログインの途中経過を伝えるお知らせ。アカウント選択ではなくログインフォームから始める */
const loginNotices: ReadonlySet<AuthorizeNotice> = new Set<AuthorizeNotice>([
  "session_expired",
  "reauth_required",
  "password_disabled",
  "passkey_failed",
  "approval_pending",
  "approval_expired",
]);

/**
 * OAuth2 認可画面。
 * 左の色付きパネルにクライアントと要求スコープ、右にログインフォームを並べる（狭い画面では縦に積む）。
 * 記憶したアカウントがある場合は、右側だけをアカウント選択に切り替え、同意の内容は常に表示したままにする
 */
export const AuthorizePage = ({ model, messages }: AuthorizePageProps) => {
  const accounts = model.accounts ?? [];
  // ゲーム内承認の待機中や、ログインし直しを求められた場合は、ログインフォームから始める
  const loginFirst = model.approval != null || (model.notice != null && loginNotices.has(model.notice));
  const [mode, setMode] = useState<FormMode>(() => (accounts.length > 0 && !loginFirst ? "chooser" : "login"));
  // 記憶したアカウントがあれば、ログインフォームからアカウント選択へ戻れるようにする
  const backToAccounts = accounts.length > 0 ? () => setMode("chooser") : undefined;

  return (
    <PageShell>
      <div className={css({ display: "grid", gridTemplateColumns: { base: "1fr", md: "1fr 1fr" } })}>
        <section
          className={css({
            bg: "colorPalette.2",
            borderBottomWidth: { base: "1px", md: "0" },
            borderEndWidth: { base: "0", md: "1px" },
            borderColor: "border.subtle",
            p: { base: "6", md: "14" },
          })}
        >
          <ClientInfo model={model} messages={messages} />
        </section>
        <section className={css({ p: { base: "6", md: "14" }, display: "flex", flexDirection: "column", justifyContent: "center", gap: "6" })}>
          {model.notice != null && <NoticeBanner text={messages.notices[model.notice]} />}
          {mode === "chooser" ? (
            <AccountChooser
              model={model}
              accounts={accounts}
              messages={messages}
              onReauth={() => setMode("login")}
              onUseAnotherAccount={() => setMode("login")}
            />
          ) : (
            <LoginForm model={model} messages={messages} onBackToAccounts={backToAccounts} />
          )}
        </section>
      </div>
    </PageShell>
  );
};
