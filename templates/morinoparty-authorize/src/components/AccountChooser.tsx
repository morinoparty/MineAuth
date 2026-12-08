import { X } from "lucide-react";
import { useState } from "react";
import { css } from "styled-system/css";
import { Button } from "../chlorophyll";
import type { Messages } from "../i18n";
import type { AuthorizeModel, RememberedAccount } from "../model";
import { AuthorizeHiddenFields } from "./AuthorizeHiddenFields";

interface AccountChooserProps {
  model: AuthorizeModel;
  accounts: RememberedAccount[];
  messages: Messages;
  /** ログインし直しが必要なアカウントを選んだとき、passkey・ゲーム内承認のログインフォームへ切り替える */
  onReauth: () => void;
  /** 「別のアカウントを使う」でログインフォームへ切り替える */
  onUseAnotherAccount: () => void;
}

/** タイルの本体（選択ボタン）の見た目 */
const tileButton = css.raw({
  flex: "1",
  minWidth: "0",
  display: "flex",
  alignItems: "center",
  gap: "3",
  p: "3",
  pe: "12",
  textAlign: "start",
  borderWidth: "1px",
  borderColor: "border.subtle",
  borderRadius: "l3",
  bg: "bg.panel",
  cursor: "pointer",
  transition: "background 0.15s ease, border-color 0.15s ease",
  "&:not(:disabled):hover": { bg: "colorPalette.surface", borderColor: "colorPalette.solid" },
  _focusVisible: { outlineStyle: "solid", outlineWidth: "focus.ring", outlineColor: "colorPalette.focus.ring", outlineOffset: "2px" },
  _disabled: { cursor: "default", opacity: "disabled" },
});

/** 最初に選ばれているアカウントの強調 */
const preselectedTile = css.raw({ borderWidth: "2px", borderColor: "colorPalette.solid", bg: "colorPalette.surface" });

interface AvatarProps {
  account: RememberedAccount;
}

/** 頭の画像。画像が無い、または読み込めない場合は名前の頭文字を丸の中に表示する */
const Avatar = ({ account }: AvatarProps) => {
  const [failed, setFailed] = useState(false);

  if (account.pictureUrl != null && !failed) {
    return (
      // 画像のホストへ認可画面の URL（認可リクエストのパラメータ）を渡さないよう、Referer を送らない
      <img
        src={account.pictureUrl}
        alt=""
        width={40}
        height={40}
        referrerPolicy="no-referrer"
        onError={() => setFailed(true)}
        className={css({ width: "10", height: "10", flexShrink: "0", borderRadius: "l2", imageRendering: "pixelated" })}
      />
    );
  }
  return (
    <span
      aria-hidden
      className={css({
        width: "10",
        height: "10",
        flexShrink: "0",
        display: "flex",
        alignItems: "center",
        justifyContent: "center",
        borderRadius: "full",
        bg: "colorPalette.solid",
        color: "colorPalette.contrast",
        textStyle: "lg",
        fontWeight: "bold",
      })}
    >
      {account.name.charAt(0).toUpperCase()}
    </span>
  );
};

/**
 * このブラウザに記憶したアカウントの選択。
 * タイルごとに独立したネイティブのフォームで現在の URL へ POST し、サーバーが redirect_uri へ 302 で返す。
 * フォームは入れ子にできないため、選択のフォームと削除のフォームはタイルの中で兄弟として並べる
 */
export const AccountChooser = ({ model, accounts, messages, onReauth, onUseAnotherAccount }: AccountChooserProps) => {
  // どのフォームを送信しても画面は遷移するので、1 つ送信したら全てのボタンを無効にして二重送信を防ぐ
  const [submitting, setSubmitting] = useState(false);
  const csrfToken = model.csrfToken ?? "";

  return (
    <div className={css({ width: "full", display: "flex", flexDirection: "column", gap: "5" })}>
      {/* 見出しの「サインイン」はページ側にあるので、ここではリストの名前だけを示す */}
      <ul aria-label={messages.chooseAccount} className={css({ display: "flex", flexDirection: "column", gap: "2.5" })}>
        {accounts.map((account) => {
          const label = (
            <>
              <Avatar account={account} />
              <span className={css({ display: "flex", flexDirection: "column", minWidth: "0" })}>
                <span className={css({ textStyle: "xs", color: "fg.muted" })}>
                  {account.reauthRequired ? messages.reauthRequired : messages.continueAs}
                </span>
                <span className={css({ textStyle: "md", fontWeight: "bold", color: "colorPalette.fg", overflow: "hidden", textOverflow: "ellipsis" })}>
                  {account.name}
                </span>
              </span>
            </>
          );
          // css() は後のスタイルで前のスタイルを上書きして 1 つのクラス列にまとめるので、強調を確実に効かせられる
          const tileClass = css(tileButton, account.preselected === true && preselectedTile);

          return (
            <li key={account.slot} className={css({ position: "relative", display: "flex" })}>
              {account.reauthRequired ? (
                // ログインし直しが必要なアカウントは select_account を送らず、ログインフォームへ切り替える
                // （passkey は利用者が選ぶので、アカウントの名前を引き継ぐ必要はない）
                <button type="button" disabled={submitting} onClick={onReauth} className={tileClass}>
                  {label}
                </button>
              ) : (
                <form method="post" onSubmit={() => setSubmitting(true)} className={css({ display: "flex", flex: "1", minWidth: "0" })}>
                  <AuthorizeHiddenFields model={model} />
                  <input type="hidden" name="mineauth_action" value="select_account" />
                  <input type="hidden" name="account" value={account.slot} />
                  <input type="hidden" name="csrf_token" value={csrfToken} />
                  <button type="submit" disabled={submitting} className={tileClass}>
                    {label}
                  </button>
                </form>
              )}

              {/* このブラウザからアカウントを外す。タイルの右端に重ねて置く */}
              <form
                method="post"
                onSubmit={() => setSubmitting(true)}
                className={css({ position: "absolute", insetEnd: "3", top: "50%", transform: "translateY(-50%)" })}
              >
                <AuthorizeHiddenFields model={model} />
                <input type="hidden" name="mineauth_action" value="forget_account" />
                <input type="hidden" name="account" value={account.slot} />
                <input type="hidden" name="csrf_token" value={csrfToken} />
                <button
                  type="submit"
                  disabled={submitting}
                  aria-label={messages.removeAccount(account.name)}
                  title={messages.removeAccount(account.name)}
                  className={css({
                    display: "flex",
                    p: "1.5",
                    borderRadius: "full",
                    color: "fg.muted",
                    cursor: "pointer",
                    "&:not(:disabled):hover": { bg: "colorPalette.surface", color: "colorPalette.fg" },
                    _focusVisible: { outlineStyle: "solid", outlineWidth: "focus.ring", outlineColor: "colorPalette.focus.ring" },
                    _disabled: { cursor: "default", opacity: "disabled" },
                  })}
                >
                  <X aria-hidden size={16} />
                </button>
              </form>
            </li>
          );
        })}
      </ul>

      <Button type="button" intent="secondary" size="lg" disabled={submitting} onClick={onUseAnotherAccount} className={css({ width: "full", height: "12", textStyle: "md" })}>
        {messages.useAnotherAccount}
      </Button>
    </div>
  );
};
