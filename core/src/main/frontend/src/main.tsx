import "./index.css";
import { StrictMode } from "react";
import { createRoot } from "react-dom/client";
import { AuthorizePage } from "./components/AuthorizePage";
import { EnrollPage } from "./components/EnrollPage";
import { LoadError } from "./components/LoadError";
import { detectLocale, getMessages } from "./i18n";
import { readModel } from "./model";

const container = document.getElementById("root");
if (!container) throw new Error("#root element is missing from index.html");

const locale = detectLocale();
const messages = getMessages(locale);
// <html lang> を表示言語に合わせ、読み上げやフォント選択を正しくする
document.documentElement.lang = locale;

const model = readModel();

// 同じ HTML で認可画面と passkey の登録画面を描くので、ビューモデルの page で画面を選ぶ
const renderPage = () => {
  if (model == null) return <LoadError messages={messages} />;
  if (model.page === "enroll") return <EnrollPage model={model} messages={messages} />;
  return <AuthorizePage model={model} messages={messages} />;
};

// 登録画面ではタブの名前も登録画面に合わせる
if (model?.page === "enroll") document.title = messages.enrollTitle;

createRoot(container).render(<StrictMode>{renderPage()}</StrictMode>);
