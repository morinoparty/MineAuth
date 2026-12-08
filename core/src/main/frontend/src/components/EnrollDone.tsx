import { CircleCheck } from "lucide-react";
import { css } from "styled-system/css";
import type { Messages } from "../i18n";
import type { EnrollModel } from "../model";

interface EnrollDoneProps {
  model: EnrollModel;
  messages: Messages;
}

/** 登録が終わったことと、passkey の管理方法を伝える */
export const EnrollDone = ({ model, messages }: EnrollDoneProps) => (
  <div className={css({ display: "flex", flexDirection: "column", gap: "4" })}>
    <CircleCheck aria-hidden size={48} className={css({ color: "colorPalette.solid" })} />
    <h1 className={css({ textStyle: { base: "3xl", md: "4xl" }, fontWeight: "bold", color: "colorPalette.12" })}>
      {messages.enrollDoneTitle(model.playerName ?? "")}
    </h1>
    <p className={css({ textStyle: "lg", color: "fg.muted" })}>{messages.enrollDoneDescription}</p>
    <p className={css({ textStyle: "md", color: "fg.muted" })}>
      {messages.enrollManage} <code className={css({ fontFamily: "mono", color: "colorPalette.fg" })}>/ma passkey list</code>
    </p>
  </div>
);
