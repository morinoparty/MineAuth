import { css } from "styled-system/css";
import type { Messages } from "../i18n";
import type { EnrollModel } from "../model";
import { EnrollCreate } from "./EnrollCreate";
import { EnrollDone } from "./EnrollDone";
import { EnrollStart } from "./EnrollStart";
import { NoticeBanner } from "./NoticeBanner";
import { PageShell } from "./PageShell";

interface EnrollPageProps {
  model: EnrollModel;
  messages: Messages;
}

/**
 * passkey の登録画面（/passkey/enroll）。
 * ゲーム内の /ma register で発行したリンクやコードを確認し（start）、passkey を作り（create）、完了を伝える（done）。
 * 認可画面と同じカードに、1 列で段階ごとの内容を表示する
 */
export const EnrollPage = ({ model, messages }: EnrollPageProps) => (
  <PageShell>
    <div className={css({ maxWidth: "xl", mx: "auto", p: { base: "6", md: "14" }, display: "flex", flexDirection: "column", gap: "8" })}>
      <header className={css({ display: "flex", alignItems: "center", gap: "3" })}>
        <img src={model.logoUrl} alt="" className={css({ width: "12", height: "12", borderRadius: "l3" })} />
        <span className={css({ textStyle: "2xl", fontWeight: "bold", color: "colorPalette.fg" })}>{model.applicationName}</span>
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
  </PageShell>
);
