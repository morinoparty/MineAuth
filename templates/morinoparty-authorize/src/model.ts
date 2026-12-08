/**
 * GET /authorize が HTML に埋め込むビューモデル。
 * Kotlin 側の AuthorizePageModel と同じ形を保つこと
 */
export interface AuthorizeModel {
  /** 画面の種類。同じ HTML で passkey の登録画面も描くため、この値で画面を選ぶ */
  page: "authorize";
  clientId: string;
  clientName: string;
  redirectUri: string;
  responseType: string;
  state: string;
  /** 正規化済みのスコープ文字列（hidden フィールドでそのまま送り返す） */
  scope: string;
  /** 表示用に分割したスコープ */
  scopeList: string[];
  issuer: string;
  codeChallenge: string;
  codeChallengeMethod: string;
  logoUrl: string;
  applicationName: string;
  /** OIDC の nonce。リクエストに含まれていた場合のみ存在する */
  nonce?: string | null;
  // 以下はアカウント選択のためのフィールド。サーバーは値の無いフィールドを省略するが、念のため null も許容する
  /** このブラウザに記憶したアカウント。アカウント選択が無効、または記憶したアカウントが無い場合は無い */
  accounts?: RememberedAccount[] | null;
  /** アカウントの選択・削除と、記憶済みブラウザでのログインで送り返す CSRF トークン */
  csrfToken?: string | null;
  /** OIDC の login_hint。一致する記憶したアカウントはサーバーが preselected にする */
  loginHint?: string | null;
  /** 画面に表示するお知らせ */
  notice?: AuthorizeNotice | null;
  /** OIDC の prompt。hidden フィールド "prompt" でそのまま送り返す */
  prompt?: string | null;
  /** OIDC の max_age。hidden フィールド "max_age" でそのまま送り返す */
  maxAge?: number | null;
  /** 「このブラウザでログインしたままにする」を表示する場合 true */
  rememberAvailable?: boolean | null;
  /** 「このブラウザでログインしたままにする」の初期状態 */
  rememberDefault?: boolean | null;
  /** navigator.credentials.get() に渡すオプション（PublicKeyCredentialRequestOptionsJSON） */
  passkeyOptions?: PublicKeyCredentialRequestOptionsJSON | null;
  /** ゲーム内で承認するログインを使える場合 true */
  approvalAvailable?: boolean | null;
  /** ゲーム内で承認を待っているログインのコード（approval_start の後だけ存在する） */
  approval?: ApprovalView | null;
}

/** ゲーム内で承認を待っているログインのコード。Kotlin 側の ApprovalView と同じ形 */
export interface ApprovalView {
  /** ゲーム内で入力するコード（XXXX-XXXX の区切り付き） */
  code: string;
  /** 有効期限（エポックミリ秒） */
  expiresAt: number;
}

/**
 * passkey の登録画面（/passkey/enroll）に埋め込むビューモデル。
 * Kotlin 側の EnrollPageModel と同じ形を保つこと
 */
export interface EnrollModel {
  /** 画面の種類 */
  page: "enroll";
  /** 現在の段階。start: リンクやコードの確認、create: passkey の作成、done: 登録完了 */
  step: EnrollStep;
  issuer: string;
  logoUrl: string;
  applicationName: string;
  /** 登録するプレイヤーの名前（create と done のみ） */
  playerName?: string | null;
  /** navigator.credentials.create() に渡すオプション（create のみ） */
  creationOptions?: PublicKeyCredentialCreationOptionsJSON | null;
  /** 画面に表示するお知らせ */
  notice?: EnrollNotice | null;
}

/** 登録画面の段階 */
export type EnrollStep = "start" | "create" | "done";

/** HTML に埋め込まれるビューモデル。page で認可画面と登録画面を区別する */
export type PageModel = AuthorizeModel | EnrollModel;

/**
 * このブラウザに記憶したアカウント。
 * UUID は画面に渡さず、ブラウザごとのスロット ID で指定する
 */
export interface RememberedAccount {
  /** アカウントを選択・削除するときに送り返すスロット ID */
  slot: string;
  /** プレイヤー名 */
  name: string;
  /** 頭の画像の URL。avatarMode が none の場合は無い */
  pictureUrl?: string | null;
  /** passkey かゲーム内承認でログインし直す必要がある場合 true（prompt=login や max_age の超過など） */
  reauthRequired: boolean;
  /** login_hint や直前の利用で、最初に選ばれているアカウント */
  preselected?: boolean | null;
}

/** サーバーが認可画面に表示させるお知らせの種類（Kotlin 側の AuthorizeNotice） */
export type AuthorizeNotice =
  | "session_expired"
  | "account_removed"
  | "csrf_failed"
  | "reauth_required"
  | "password_disabled"
  | "passkey_failed"
  | "approval_pending"
  | "approval_expired"
  | "unavailable";

/** サーバーが登録画面に表示させるお知らせの種類（Kotlin 側の EnrollNotice） */
export type EnrollNotice =
  | "code_invalid"
  | "enroll_failed"
  | "already_registered"
  | "limit_reached"
  | "csrf_failed"
  | "rate_limited"
  | "unavailable";

/** vite dev で画面を確認するためのサンプル値 */
const devSample: AuthorizeModel = {
  page: "authorize",
  clientId: "sample-client",
  clientName: "Sample Application",
  redirectUri: "http://localhost:3000/callback",
  responseType: "code",
  state: "sample-state",
  scope: "openid profile email",
  scopeList: ["openid", "profile", "email"],
  issuer: "http://localhost:8080",
  codeChallenge: "sample-challenge",
  codeChallengeMethod: "S256",
  logoUrl: "https://github.com/morinoparty.png",
  applicationName: "MineAuth",
  // アカウント選択の画面を確認できるように、記憶したアカウントを 2 件入れておく
  accounts: [
    { slot: "sample-slot-1", name: "Steve", pictureUrl: "https://mc-heads.net/avatar/Steve/64", reauthRequired: false, preselected: true },
    { slot: "sample-slot-2", name: "Alex", reauthRequired: true },
  ],
  csrfToken: "sample-csrf-token",
  rememberAvailable: true,
  rememberDefault: true,
  passkeyOptions: { challenge: "c2FtcGxlLWNoYWxsZW5nZQ", rpId: "localhost", timeout: 300000, userVerification: "preferred", allowCredentials: [] },
  approvalAvailable: true,
};

/** vite dev で登録画面を確認するためのサンプル値（URL に ?enroll を付けると使う） */
const devEnrollSample: EnrollModel = {
  page: "enroll",
  step: "start",
  issuer: "http://localhost:8080",
  logoUrl: "https://github.com/morinoparty.png",
  applicationName: "MineAuth",
};

/**
 * HTML に埋め込まれた JSON からビューモデルを読み込む。
 * 読み込めない場合は null を返し、呼び出し側でエラー表示にする
 */
export const readModel = (): PageModel | null => {
  const element = document.getElementById("mineauth-model");
  try {
    const model = JSON.parse(element?.textContent ?? "") as PageModel;
    // 知らない種類の画面は描けないので、読み込みエラーとして扱う
    return model.page === "authorize" || model.page === "enroll" ? model : null;
  } catch {
    // 開発サーバーではプレースホルダのままなので、サンプル値で描画する
    if (!import.meta.env.DEV) return null;
    return new URLSearchParams(location.search).has("enroll") ? devEnrollSample : devSample;
  }
};
