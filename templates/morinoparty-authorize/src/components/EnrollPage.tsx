import { css } from "styled-system/css";
import logo from "../assets/logo.svg";
import type { Messages } from "../i18n";
import type { EnrollModel } from "../model";
import { CoverPanel } from "./CoverPanel";
import { EnrollCreate } from "./EnrollCreate";
import { EnrollDone } from "./EnrollDone";
import { EnrollStart } from "./EnrollStart";
import { NoticeBanner } from "./NoticeBanner";

interface EnrollPageProps {
  model: EnrollModel;
  messages: Messages;
}

/**
 * 森のパーティの passkey 登録画面（/passkey/enroll）。
 * 認可画面と同じく左に内容、右にカバー画像を並べ、段階（start / create / done）ごとの内容を表示する
 */
export const EnrollPage = ({ model, messages }: EnrollPageProps) => (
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

        {model.notice != null && <NoticeBanner text={messages.enrollNotices[model.notice]} />}

        {model.step === "create" ? (
          <EnrollCreate model={model} messages={messages} />
        ) : model.step === "done" ? (
          <EnrollDone model={model} messages={messages} />
        ) : (
          // 未知の段階は最初からやり直せるよう start として表示する
          <EnrollStart messages={messages} />
        )}
      </div>
    </main>

    {/* カバーは装飾なので支援技術からは隠し、スクロールしても画面に留める */}
    <aside aria-hidden className={css({ display: { base: "none", lg: "block" }, position: "sticky", top: "0", height: "100dvh" })}>
      <CoverPanel />
    </aside>
  </div>
);
