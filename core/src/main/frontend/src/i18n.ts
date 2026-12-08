import type { AuthorizeNotice, EnrollNotice } from "./model";

/** 対応している表示言語 */
export type Locale = "en" | "ja";

/** 画面の文言 */
interface Messages {
  authorizeApp: string;
  requestingAccess: string;
  issuerLabel: string;
  permissionsLabel: string;
  signIn: string;
  signInDescription: string;
  loadError: string;
  rememberMe: string;
  rememberMeHint: string;
  chooseAccount: string;
  chooseAccountDescription: string;
  continueAs: string;
  reauthRequired: string;
  removeAccount: (name: string) => string;
  useAnotherAccount: string;
  backToAccounts: string;
  // passkey でのログイン
  signInWithPasskey: string;
  passkeyCancelled: string;
  passkeyError: string;
  passkeyUnsupported: string;
  // ゲーム内承認
  orDivider: string;
  approveInGame: string;
  approvalTitle: string;
  approvalInstructions: string;
  copy: string;
  copied: string;
  approvalExpiresIn: (time: string) => string;
  approvalExpired: string;
  approvalWaiting: string;
  approvalContinue: string;
  approvalRestart: string;
  approvalWarning: string;
  // passkey が無い利用者への案内
  noPasskey: string;
  noPasskeyAfter: string;
  registerPasskeyLink: string;
  // passkey の登録画面
  enrollTitle: string;
  enrollStartDescription: string;
  enrollStartCommandAfter: string;
  enrollChecking: string;
  playerNameLabel: string;
  enrollCodeLabel: string;
  enrollStartSubmit: string;
  enrollCreateTitle: (name: string) => string;
  enrollCreateDescription: string;
  nicknameLabel: string;
  nicknameHint: string;
  createPasskey: string;
  enrollCancelled: string;
  enrollAlreadyRegistered: string;
  enrollError: string;
  enrollUnsupported: string;
  enrollDoneTitle: (name: string) => string;
  enrollDoneDescription: string;
  enrollManage: string;
  notices: Record<AuthorizeNotice, string>;
  enrollNotices: Record<EnrollNotice, string>;
  scopes: Record<string, string>;
}

const messages: Record<Locale, Messages> = {
  en: {
    authorizeApp: "Authorize Application",
    requestingAccess: "is requesting access to your account.",
    issuerLabel: "Issuer",
    permissionsLabel: "Requested permissions",
    signIn: "Sign in",
    signInDescription: "Sign in with your passkey, or approve the sign-in in Minecraft.",
    loadError: "Failed to load the authorization request. Please start over from the application.",
    rememberMe: "Stay signed in on this browser",
    rememberMeHint: "Don't use this on shared computers.",
    chooseAccount: "Choose an account",
    chooseAccountDescription: "Select the account to authorize with.",
    continueAs: "Continue as",
    reauthRequired: "Sign in again",
    removeAccount: (name) => `Remove ${name} from this browser`,
    useAnotherAccount: "Use another account",
    backToAccounts: "Back to saved accounts",
    signInWithPasskey: "Sign in with passkey",
    passkeyCancelled: "The passkey prompt was closed. Try again when you're ready.",
    passkeyError: "The passkey could not be used. Try again, or approve the sign-in in game.",
    passkeyUnsupported: "This browser can't use passkeys on this page. Approve the sign-in in game instead.",
    orDivider: "or",
    approveInGame: "Approve in game instead",
    approvalTitle: "Approve in Minecraft",
    approvalInstructions: "Join the server and run this command:",
    copy: "Copy",
    copied: "Copied",
    approvalExpiresIn: (time) => `Expires in ${time}`,
    approvalExpired: "This code has expired. Get a new one to try again.",
    approvalWaiting: "Waiting for approval. This page checks automatically.",
    approvalContinue: "Continue",
    approvalRestart: "Get a new code",
    approvalWarning: "Only enter codes shown on your own screen. Never approve a code that someone else sent you.",
    noPasskey: "No passkey yet? Join the server and run",
    noPasskeyAfter: "to create one.",
    registerPasskeyLink: "Have a registration code? Register a passkey",
    enrollTitle: "Register a passkey",
    enrollStartDescription: "Join the Minecraft server and run",
    enrollStartCommandAfter: "Open the link it shows, or enter your player name and the code below.",
    enrollChecking: "Checking your link…",
    playerNameLabel: "Player name",
    enrollCodeLabel: "Code",
    enrollStartSubmit: "Continue",
    enrollCreateTitle: (name) => `Create a passkey for ${name}`,
    enrollCreateDescription: "Your device will ask you to confirm with your fingerprint, face, PIN or security key.",
    nicknameLabel: "Passkey name",
    nicknameHint: "Helps you tell your passkeys apart in /ma passkey list.",
    createPasskey: "Create passkey",
    enrollCancelled: "The passkey prompt was closed. Try again when you're ready.",
    enrollAlreadyRegistered: "This device already has a passkey for this account. You can sign in with it.",
    enrollError: "The passkey could not be created. Try again.",
    enrollUnsupported: "This browser can't create passkeys on this page. Use a browser that supports passkeys.",
    enrollDoneTitle: (name) => `Passkey registered for ${name}`,
    enrollDoneDescription: "You can now sign in with it on the authorization screen. You can close this page.",
    enrollManage: "Manage your passkeys in game with",
    notices: {
      session_expired: "Your saved sign-in has expired. Please sign in again with a passkey or in-game approval.",
      account_removed: "The account was removed from this browser.",
      csrf_failed: "The page has expired. Please try again.",
      reauth_required: "Please sign in again with a passkey or in-game approval to continue.",
      password_disabled:
        "Passwords are no longer supported. Sign in with a passkey or approve in game. To create a passkey, run /ma register in game.",
      passkey_failed:
        "The passkey was not accepted. It may not be registered, may have been removed, or the page was open too long. Try again, or approve in game.",
      approval_pending: "Not approved yet. Run the command below in game, then continue.",
      approval_expired: "The code has expired or belongs to another browser. Please start again.",
      unavailable: "The server is temporarily unavailable. Please try again later.",
    },
    enrollNotices: {
      code_invalid: "The link or code is invalid or has expired. Run /ma register in game again.",
      enroll_failed: "The passkey could not be registered, or it took too long. Run /ma register in game again.",
      already_registered: "This passkey is already registered. Run /ma register in game again to register another device.",
      limit_reached: "You have reached the maximum number of passkeys. Remove one with /ma passkey list, then run /ma register again.",
      csrf_failed: "The request was rejected. Please open the link again.",
      rate_limited: "Too many attempts. Please wait a moment and try again.",
      unavailable: "The server is temporarily unavailable. Please try again later.",
    },
    scopes: {
      openid: "Basic identity information access",
      profile: "Profile information (name, avatar) access",
      email: "Email address access",
      roles: "Permission group information access",
      offline_access: "Continued access after you sign in",
    },
  },
  ja: {
    authorizeApp: "アプリケーションの認可",
    requestingAccess: "があなたのアカウントへのアクセスを要求しています。",
    issuerLabel: "発行者",
    permissionsLabel: "要求されている権限",
    signIn: "サインイン",
    signInDescription: "passkey でサインインするか、Minecraft の中でサインインを承認してください。",
    loadError: "認可リクエストを読み込めませんでした。アプリケーションからやり直してください。",
    rememberMe: "このブラウザでログインしたままにする",
    rememberMeHint: "共用のパソコンでは使わないでください。",
    chooseAccount: "アカウントを選択",
    chooseAccountDescription: "認可に使うアカウントを選んでください。",
    continueAs: "続行",
    reauthRequired: "サインインし直してください",
    removeAccount: (name) => `${name} をこのブラウザから削除`,
    useAnotherAccount: "別のアカウントを使う",
    backToAccounts: "保存したアカウントに戻る",
    signInWithPasskey: "passkey でサインイン",
    passkeyCancelled: "passkey の確認が閉じられました。準備ができたらもう一度お試しください。",
    passkeyError: "passkey を使えませんでした。もう一度試すか、ゲーム内で承認してください。",
    passkeyUnsupported: "このブラウザでは、このページで passkey を使えません。ゲーム内で承認してください。",
    orDivider: "または",
    approveInGame: "ゲーム内で承認する",
    approvalTitle: "Minecraft で承認",
    approvalInstructions: "サーバーに参加して、次のコマンドを実行してください:",
    copy: "コピー",
    copied: "コピーしました",
    approvalExpiresIn: (time) => `残り ${time}`,
    approvalExpired: "コードの有効期限が切れました。新しいコードを発行してやり直してください。",
    approvalWaiting: "承認を待っています。このページは自動で確認します。",
    approvalContinue: "続ける",
    approvalRestart: "新しいコードを発行",
    approvalWarning: "自分の画面に表示されたコードだけを入力してください。他の人から送られたコードは承認しないでください。",
    noPasskey: "passkey がまだ無い場合は、サーバーに参加して",
    noPasskeyAfter: "を実行して作成してください。",
    registerPasskeyLink: "登録コードをお持ちの場合: passkey を登録する",
    enrollTitle: "passkey の登録",
    enrollStartDescription: "Minecraft のサーバーに参加して、次のコマンドを実行してください:",
    enrollStartCommandAfter: "表示されたリンクを開くか、プレイヤー名とコードを下に入力してください。",
    enrollChecking: "リンクを確認しています…",
    playerNameLabel: "プレイヤー名",
    enrollCodeLabel: "コード",
    enrollStartSubmit: "続ける",
    enrollCreateTitle: (name) => `${name} の passkey を作成`,
    enrollCreateDescription: "端末が指紋・顔・PIN・セキュリティキーでの確認を求めます。",
    nicknameLabel: "passkey の名前",
    nicknameHint: "/ma passkey list で passkey を見分けるために使います。",
    createPasskey: "passkey を作成",
    enrollCancelled: "passkey の確認が閉じられました。準備ができたらもう一度お試しください。",
    enrollAlreadyRegistered: "この端末には既にこのアカウントの passkey があります。そのままサインインに使えます。",
    enrollError: "passkey を作成できませんでした。もう一度お試しください。",
    enrollUnsupported: "このブラウザでは、このページで passkey を作成できません。passkey に対応したブラウザを使ってください。",
    enrollDoneTitle: (name) => `${name} の passkey を登録しました`,
    enrollDoneDescription: "認可画面でこの passkey を使ってサインインできます。このページは閉じて構いません。",
    enrollManage: "登録した passkey はゲーム内で次のコマンドから管理できます:",
    notices: {
      session_expired: "保存したログインの有効期限が切れました。passkey かゲーム内の承認でサインインし直してください。",
      account_removed: "アカウントをこのブラウザから削除しました。",
      csrf_failed: "ページの有効期限が切れました。もう一度お試しください。",
      reauth_required: "続けるには、passkey かゲーム内の承認でサインインし直してください。",
      password_disabled:
        "パスワードでのログインは廃止されました。passkey でサインインするか、ゲーム内で承認してください。passkey はゲーム内で /ma register を実行して作成できます。",
      passkey_failed:
        "passkey を受け付けられませんでした。登録されていない、削除された、またはページを開いてから時間が経ちすぎた可能性があります。もう一度試すか、ゲーム内で承認してください。",
      approval_pending: "まだ承認されていません。ゲーム内で下のコマンドを実行してから続けてください。",
      approval_expired: "コードの有効期限が切れたか、別のブラウザのコードです。最初からやり直してください。",
      unavailable: "サーバーで一時的な問題が発生しています。しばらくしてからお試しください。",
    },
    enrollNotices: {
      code_invalid: "リンクまたはコードが無効か、有効期限が切れています。ゲーム内でもう一度 /ma register を実行してください。",
      enroll_failed: "passkey を登録できなかったか、時間が経ちすぎました。ゲーム内でもう一度 /ma register を実行してください。",
      already_registered: "この passkey は既に登録されています。別の端末を登録するには、ゲーム内でもう一度 /ma register を実行してください。",
      limit_reached: "登録できる passkey の上限に達しています。/ma passkey list で 1 つ削除してから、もう一度 /ma register を実行してください。",
      csrf_failed: "リクエストが拒否されました。リンクを開き直してください。",
      rate_limited: "試行回数が多すぎます。しばらく待ってからお試しください。",
      unavailable: "サーバーで一時的な問題が発生しています。しばらくしてからお試しください。",
    },
    scopes: {
      openid: "基本的な識別情報へのアクセス",
      profile: "プロフィール情報（名前、アバター）へのアクセス",
      email: "メールアドレスへのアクセス",
      roles: "権限グループ情報へのアクセス",
      offline_access: "サインイン後も継続するアクセス",
    },
  },
};

/** ブラウザの言語設定から表示言語を決める。未対応の言語は英語にする */
export const detectLocale = (): Locale => (navigator.language.slice(0, 2) === "ja" ? "ja" : "en");

/** 表示言語の文言を返す */
export const getMessages = (locale: Locale): Messages => messages[locale];

/** スコープの説明を返す。未知のスコープはスコープ名をそのまま表示する */
export const describeScope = (m: Messages, scope: string): string => m.scopes[scope] ?? scope;

export type { Messages };
