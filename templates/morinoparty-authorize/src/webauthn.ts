// passkey（WebAuthn）の呼び出しと、サーバーとやり取りする JSON への変換。
// サーバーはオプションを PublicKeyCredential*OptionsJSON の形で渡し、結果を PublicKeyCredential.toJSON() の形で受け取る。
// 新しいブラウザは parse*FromJSON / toJSON() を持つのでそれを使い、無い場合だけ base64url を手で変換する

/** WebAuthn の結果をフォームで送る JSON（toJSON() の戻り値と同じ形） */
type CredentialJSON = RegistrationResponseJSON | AuthenticationResponseJSON;

/** WebAuthn の呼び出しが失敗した理由。画面の表示を分けるために使う */
export type WebAuthnFailure =
  // 利用者が取り消した、または時間切れ（同じオプションでやり直せる）
  | "cancelled"
  // 同じ認証器が既に登録されている（create のみ）
  | "already_registered"
  // それ以外の失敗
  | "error";

/** このブラウザが WebAuthn を使えるか。http の IP アドレスなど安全でないページでも window.PublicKeyCredential は無い */
export const isWebAuthnSupported = (): boolean =>
  typeof window !== "undefined" && window.PublicKeyCredential !== undefined && navigator.credentials !== undefined;

/** base64url の文字列を ArrayBuffer にする */
const fromBase64Url = (value: string): ArrayBuffer => {
  // base64url を base64 に戻し、省かれたパディングを補う
  const base64 = value.replace(/-/g, "+").replace(/_/g, "/").padEnd(Math.ceil(value.length / 4) * 4, "=");
  const binary = atob(base64);
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) bytes[i] = binary.charCodeAt(i);
  return bytes.buffer;
};

/** ArrayBuffer を base64url の文字列にする（パディングなし） */
const toBase64Url = (buffer: ArrayBuffer): string => {
  const bytes = new Uint8Array(buffer);
  let binary = "";
  for (const byte of bytes) binary += String.fromCharCode(byte);
  return btoa(binary).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
};

/** allowCredentials / excludeCredentials の ID を ArrayBuffer にする */
const toDescriptors = (list: PublicKeyCredentialDescriptorJSON[] | undefined): PublicKeyCredentialDescriptor[] | undefined =>
  list?.map((descriptor) => ({
    type: descriptor.type as PublicKeyCredentialType,
    id: fromBase64Url(descriptor.id),
    transports: descriptor.transports as AuthenticatorTransport[] | undefined,
  }));

/** navigator.credentials.get() のオプションを JSON から作る */
const parseRequestOptions = (json: PublicKeyCredentialRequestOptionsJSON): PublicKeyCredentialRequestOptions => {
  if ("parseRequestOptionsFromJSON" in PublicKeyCredential) {
    return PublicKeyCredential.parseRequestOptionsFromJSON(json);
  }
  // 古いブラウザ向け: バイナリのフィールドだけを base64url から戻す
  return {
    ...(json as Omit<PublicKeyCredentialRequestOptionsJSON, "challenge" | "allowCredentials">),
    challenge: fromBase64Url(json.challenge),
    allowCredentials: toDescriptors(json.allowCredentials),
  } as PublicKeyCredentialRequestOptions;
};

/** navigator.credentials.create() のオプションを JSON から作る */
const parseCreationOptions = (json: PublicKeyCredentialCreationOptionsJSON): PublicKeyCredentialCreationOptions => {
  if ("parseCreationOptionsFromJSON" in PublicKeyCredential) {
    return PublicKeyCredential.parseCreationOptionsFromJSON(json);
  }
  // 古いブラウザ向け: challenge・user.id・excludeCredentials の ID を base64url から戻す
  return {
    ...(json as Omit<PublicKeyCredentialCreationOptionsJSON, "challenge" | "user" | "excludeCredentials">),
    challenge: fromBase64Url(json.challenge),
    user: { ...json.user, id: fromBase64Url(json.user.id) },
    excludeCredentials: toDescriptors(json.excludeCredentials),
  } as PublicKeyCredentialCreationOptions;
};

/** toJSON() が無いブラウザ向けに、結果を手で JSON にする */
const serializeManually = (credential: PublicKeyCredential): CredentialJSON => {
  const base = {
    id: credential.id,
    rawId: toBase64Url(credential.rawId),
    type: credential.type,
    // 拡張は要求していないので、サーバーが期待する空のオブジェクトを送る
    clientExtensionResults: {},
    authenticatorAttachment: credential.authenticatorAttachment ?? undefined,
  };
  const response = credential.response;
  if (response instanceof AuthenticatorAssertionResponse) {
    return {
      ...base,
      response: {
        clientDataJSON: toBase64Url(response.clientDataJSON),
        authenticatorData: toBase64Url(response.authenticatorData),
        signature: toBase64Url(response.signature),
        userHandle: response.userHandle ? toBase64Url(response.userHandle) : undefined,
      },
    } as AuthenticationResponseJSON;
  }
  const attestation = response as AuthenticatorAttestationResponse;
  return {
    ...base,
    response: {
      clientDataJSON: toBase64Url(attestation.clientDataJSON),
      attestationObject: toBase64Url(attestation.attestationObject),
      // getTransports() は古いブラウザに無いことがある
      transports: attestation.getTransports?.() ?? [],
    },
  } as RegistrationResponseJSON;
};

/** 結果を JSON の文字列にする。パスワードマネージャーの拡張機能が差し替えた toJSON() は例外を投げることがあるので手での変換に戻す */
const serialize = (credential: PublicKeyCredential): string => {
  try {
    if (typeof credential.toJSON === "function") return JSON.stringify(credential.toJSON());
  } catch {
    // 下の手での変換に任せる
  }
  return JSON.stringify(serializeManually(credential));
};

/** WebAuthn の例外を、画面に出す失敗の種類に分ける */
const classifyError = (error: unknown): WebAuthnFailure => {
  if (error instanceof DOMException) {
    // 取り消しと時間切れはどちらも NotAllowedError になる。AbortError は呼び出しが中断された場合
    if (error.name === "NotAllowedError" || error.name === "AbortError") return "cancelled";
    if (error.name === "InvalidStateError") return "already_registered";
  }
  return "error";
};

/** WebAuthn の呼び出し結果。成功した場合はフォームで送る JSON の文字列を持つ */
export type WebAuthnResult = { ok: true; credential: string } | { ok: false; failure: WebAuthnFailure };

/**
 * passkey でログインする（navigator.credentials.get）。
 * Safari は利用者の操作から同期的に呼ばれないと拒否するので、クリックの処理から await を挟まずに呼ぶこと
 *
 * @param options サーバーが渡した PublicKeyCredentialRequestOptionsJSON
 */
export const getPasskey = async (options: PublicKeyCredentialRequestOptionsJSON): Promise<WebAuthnResult> => {
  try {
    const credential = await navigator.credentials.get({ publicKey: parseRequestOptions(options), mediation: "optional" });
    if (!(credential instanceof PublicKeyCredential)) return { ok: false, failure: "cancelled" };
    return { ok: true, credential: serialize(credential) };
  } catch (error) {
    return { ok: false, failure: classifyError(error) };
  }
};

/**
 * passkey を作る（navigator.credentials.create）。
 * get と同じく、クリックの処理から await を挟まずに呼ぶこと
 *
 * @param options サーバーが渡した PublicKeyCredentialCreationOptionsJSON
 */
export const createPasskey = async (options: PublicKeyCredentialCreationOptionsJSON): Promise<WebAuthnResult> => {
  try {
    const credential = await navigator.credentials.create({ publicKey: parseCreationOptions(options) });
    if (!(credential instanceof PublicKeyCredential)) return { ok: false, failure: "cancelled" };
    return { ok: true, credential: serialize(credential) };
  } catch (error) {
    return { ok: false, failure: classifyError(error) };
  }
};
