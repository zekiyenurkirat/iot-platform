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
  passwordTooLong: "Parola çok uzun (en fazla 72 bayt)",
  badInput: "Kullanıcı adı veya parola geçersiz biçimde",
};

/** API'nin parola sınırı: BCrypt yalnızca ilk 72 baytı kullanır. Türkçe harf 2 bayttır. */
const MAX_PASSWORD_BYTES = 72;
/**
 * Kutu sınırı bilerek bir fazla: tarayıcı yapıştırılan uzun metni sessizce keser. 72'de kesilseydi fazla uzun parola
 * geçerli bir parolaya dönüşebilirdi; 73 karakter ise her durumda 72 baytı aşar ve API reddeder.
 */
const PASSWORD_MAX_LENGTH = MAX_PASSWORD_BYTES + 1;

function describe(failure: unknown, password: string): string {
  if (!(failure instanceof ApiError)) return ERRORS.server;
  if (failure.status === 400) {
    const tooLong = new TextEncoder().encode(password).length > MAX_PASSWORD_BYTES;
    return tooLong ? ERRORS.passwordTooLong : ERRORS.badInput;
  }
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
    maxlength: String(PASSWORD_MAX_LENGTH),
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
        error.textContent = describe(failure, password.value);
        submit.disabled = false;
      });
  });
}
