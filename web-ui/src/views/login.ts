import { ApiError, type ApiClient } from "../api/client";
import type { LoginResponse } from "../api/types";
import { el } from "../ui/dom";

export interface LoginOptions {
  client: ApiClient;
  /** Panelden neden dönüldüğü (ör. oturum süresi). */
  notice?: string;
  onSuccess: (username: string, response: LoginResponse) => void;
}

const ERRORS = {
  unauthorized: "Kullanıcı adı veya parola hatalı",
  database: "Veritabanına ulaşılamıyor",
  network: "API'ye ulaşılamıyor",
  forbidden: "Giriş yapılamadı",
  server: "Giriş yapılamadı (sunucu hatası)",
  locked: "Çok fazla hatalı deneme",
};

function describe(failure: unknown): string {
  if (!(failure instanceof ApiError)) return ERRORS.server;
  if (failure.kind !== "locked") return ERRORS[failure.kind];
  const wait = failure.retryAfter ? `${failure.retryAfter} saniye sonra` : "biraz sonra";
  return `${ERRORS.locked}, ${wait} yeniden deneyin`;
}

export function renderLogin(root: HTMLElement, options: LoginOptions): void {
  const username = el("input", { id: "username", autocomplete: "username", required: "", maxlength: "50" });
  const password = el("input", {
    id: "password",
    type: "password",
    autocomplete: "current-password",
    required: "",
    maxlength: "100",
  });
  const submit = el("button", { type: "submit", class: "button primary" }, "Giriş yap");
  const error = el("p", { class: "form-error", role: "alert" }, "");
  const form = el(
    "form",
    {},
    el("label", { for: "username" }, "Kullanıcı adı"),
    username,
    el("label", { for: "password" }, "Parola"),
    password,
    submit,
    error,
  );
  root.replaceChildren(
    el(
      "main",
      { class: "login" },
      el("h1", {}, "IoT İzleme Paneli"),
      ...(options.notice ? [el("p", { class: "notice", role: "status" }, options.notice)] : []),
      form,
    ),
  );
  username.focus();

  form.addEventListener("submit", (event) => {
    event.preventDefault();
    submit.disabled = true;
    error.textContent = "";
    options.client
      .login(username.value, password.value)
      .then((response) => options.onSuccess(username.value, response))
      .catch((failure: unknown) => {
        error.textContent = describe(failure);
        submit.disabled = false;
      });
  });
}
