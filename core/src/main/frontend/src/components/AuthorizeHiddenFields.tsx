import type { AuthorizeModel } from "../model";

interface AuthorizeHiddenFieldsProps {
  model: AuthorizeModel;
}

/**
 * 認可リクエストのパラメータをそのまま送り返す hidden フィールド（フィールド名は POST /authorize の仕様どおり）。
 * サーバーは送信のたびに全てを検証し直すので、ログイン・アカウント選択・削除の全てのフォームに含める
 */
export const AuthorizeHiddenFields = ({ model }: AuthorizeHiddenFieldsProps) => (
  <>
    <input type="hidden" name="client_id" value={model.clientId} />
    <input type="hidden" name="redirect_uri" value={model.redirectUri} />
    <input type="hidden" name="response_type" value={model.responseType} />
    <input type="hidden" name="state" value={model.state} />
    <input type="hidden" name="scope" value={model.scope} />
    <input type="hidden" name="code_challenge" value={model.codeChallenge} />
    <input type="hidden" name="code_challenge_method" value={model.codeChallengeMethod} />
    {/* 値の無いフィールドは省略されるが、null でも "null" という文字列を送らないよう != null で判定する */}
    {model.nonce != null && <input type="hidden" name="nonce" value={model.nonce} />}
    {/* prompt と max_age は CSRF トークンの署名対象なので、受け取った値を変えずに送り返す */}
    {model.prompt != null && <input type="hidden" name="prompt" value={model.prompt} />}
    {model.maxAge != null && <input type="hidden" name="max_age" value={String(model.maxAge)} />}
  </>
);
