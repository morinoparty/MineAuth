import { useState } from "react";
import { css } from "styled-system/css";
import logo from "../assets/logo.svg";
import type { Messages } from "../i18n";
import type { AuthorizeModel, AuthorizeNotice } from "../model";
import { AccountChooser } from "./AccountChooser";
import { CoverPanel } from "./CoverPanel";
import { LoginForm } from "./LoginForm";
import { NoticeBanner } from "./NoticeBanner";
import { ScopeList } from "./ScopeList";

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
 * 森のパーティの OAuth2 認可画面。
 * 左にログインフォーム、右にカバー画像を並べる（狭い画面ではカバーを出さない）。
 * 記憶したアカウントがある場合はフォーム欄だけをアカウント選択に切り替え、同意の内容は常に表示したままにする
 */
export const AuthorizePage = ({ model, messages }: AuthorizePageProps) => {
  const accounts = model.accounts ?? [];
  // ゲーム内承認の待機中や、ログインし直しを求められた場合は、ログインフォームから始める
  const loginFirst = model.approval != null || (model.notice != null && loginNotices.has(model.notice));
  const [mode, setMode] = useState<FormMode>(() => (accounts.length > 0 && !loginFirst ? "chooser" : "login"));
  // 記憶したアカウントがあれば、ログインフォームからアカウント選択へ戻れるようにする
  const backToAccounts = accounts.length > 0 ? () => setMode("chooser") : undefined;

  return (
    <div
      className={css({
        display: "grid",
        gridTemplateColumns: { base: "1fr", lg: "minmax(0, 1fr) minmax(0, 1fr)" },
        minHeight: "100dvh",
        bg: "bg.panel",
      })}
    >
      <main className={css({ display: "flex", alignItems: "center", justifyContent: "center", px: { base: "6", md: "12" }, py: { base: "10", md: "12" } })}>
        <div className={css({ width: "full", maxWidth: "md", display: "flex", flexDirection: "column", gap: "8" })}>
          <header className={css({ display: "flex", alignItems: "center", gap: "2.5" })}>
            <img src={logo} alt="" className={css({ height: "9", width: "auto" })} />
            <span className={css({ textStyle: "lg", fontWeight: "bold", color: "colorPalette.fg" })}>{model.applicationName}</span>
          </header>

          <div className={css({ display: "flex", flexDirection: "column", gap: "3" })}>
            <h1 className={css({ textStyle: "3xl", fontWeight: "bold", color: "colorPalette.12" })}>{messages.signIn}</h1>
            <p className={css({ textStyle: "md", color: "fg.muted" })}>
              <span className={css({ fontWeight: "bold", color: "colorPalette.fg" })}>{model.clientName}</span> {messages.requestingAccess}
            </p>
            <ScopeList scopes={model.scopeList} messages={messages} />
          </div>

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
        </div>
      </main>

      {/* カバーは装飾なので支援技術からは隠し、スクロールしても画面に留める */}
      <aside aria-hidden className={css({ display: { base: "none", lg: "block" }, position: "sticky", top: "0", height: "100dvh" })}>
        <CoverPanel />
      </aside>
    </div>
  );
};
