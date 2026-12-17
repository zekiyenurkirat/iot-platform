import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { createApp } from "../src/app";
import type { Role } from "../src/api/types";
import { fakeApi, type FakeApi } from "./fake-api";

let root: HTMLElement;
let api: FakeApi;

const query = <T extends HTMLElement>(selector: string): T => root.querySelector<T>(selector)!;
const menu = (): string[] => [...root.querySelectorAll(".sidebar [role=tab]")].map((e) => e.textContent!);
const settle = (ms = 0) => vi.advanceTimersByTimeAsync(ms);

function open(): void {
  createApp(root, { baseUrl: "http://api.test", fetchFn: api.fetchFn, intervalMs: 3000, now: () => 1_000_000 });
}

async function login(role: Role): Promise<void> {
  api.role = role;
  open();
  query<HTMLInputElement>("#username").value = role.toLowerCase();
  query<HTMLInputElement>("#password").value = "dogru";
  query<HTMLFormElement>("form").requestSubmit();
  await settle();
}

beforeEach(() => {
  vi.useFakeTimers();
  sessionStorage.clear();
  document.body.replaceChildren((root = document.createElement("div")));
  api = fakeApi();
});

afterEach(() => {
  root.querySelector<HTMLButtonElement>("header .button")?.click();
  vi.useRealTimers();
});

describe("giriş ekranı", () => {
  it("solda proje adı, açıklama ve üç özellik; sağda form", () => {
    open();

    const hero = query(".login-hero");
    expect(hero.textContent).toContain("Olay Güdümlü IoT Veri Toplama ve İzleme Platformu");
    expect([...hero.querySelectorAll("li strong")].map((e) => e.textContent)).toEqual([
      "TLS ve rol bazlı yetki",
      "Mükerrer kayıt önleme",
      "Alarm takibi",
    ]);
    expect(query("main.login form #username")).toBeTruthy();
    expect(query("main.login form #password")).toBeTruthy();
  });

  it("logo ya da dışarıdan yüklenen görsel yok", () => {
    open();

    expect(root.querySelector("img, svg, link, script, iframe")).toBeNull();
  });
});

describe("sol menü", () => {
  it("izleyicide bölüm adları eski sekme adlarıyla aynı, Reddedilenler yok", async () => {
    await login("VIEWER");

    expect(menu()).toEqual([
      "Son kaydedilen okumalar",
      "Sensörler",
      "Alarmlar",
      "Alarm olayları",
      "Engellenen mükerrerler",
      "Eşikler",
    ]);
  });

  it("yöneticide Reddedilenler de var", async () => {
    await login("ADMIN");

    expect(menu()).toContain("Reddedilenler");
    expect(menu()).toHaveLength(7);
  });

  it("her menü öğesinde süs amaçlı bir simge var, ad değişmiyor", async () => {
    await login("VIEWER");

    for (const item of root.querySelectorAll(".menu-item")) {
      expect(item.querySelector("svg.icon")?.getAttribute("aria-hidden")).toBe("true");
      expect(item.querySelector("svg")!.textContent).toBe("");
    }
  });

  it("rol etiketi yazıyla ve rol sınıfıyla gösterilir", async () => {
    await login("ADMIN");

    expect(query(".session .role-admin").textContent).toBe("Yönetici");
    expect(root.querySelector(".role-viewer")).toBeNull();
  });

  it("izleyicinin rol etiketi ayrıdır ve eşiklerde yalnız görüntüleme notu çıkar", async () => {
    await login("VIEWER");
    expect(query(".session .role-viewer").textContent).toBe("İzleyici");

    query<HTMLButtonElement>('[data-tab="thresholds"]').click();
    await settle();

    expect(query(".thresholds .notice").textContent).toContain("yalnızca görüntüleyebilirsiniz");
    expect(root.querySelector(".thresholds input, .thresholds button")).toBeNull();
  });

  it("menü dikeydir ve seçilen bölüm işaretlenir", async () => {
    await login("VIEWER");
    expect(query(".menu").getAttribute("aria-orientation")).toBe("vertical");
    expect(query('[data-tab="readings"]').getAttribute("aria-selected")).toBe("true");

    query<HTMLButtonElement>('[data-tab="alarms"]').click();
    await settle();

    expect(query('[data-tab="alarms"]').getAttribute("aria-selected")).toBe("true");
    expect(query('[data-tab="readings"]').getAttribute("aria-selected")).toBe("false");
  });

  it("menü, kartlar ve tablo aynı sayfada; kartlar her bölümde görünür", async () => {
    await login("VIEWER");

    expect(query(".layout > .sidebar")).toBeTruthy();
    expect(query(".layout > main .cards")).toBeTruthy();
    expect(query(".layout > main .panel")).toBeTruthy();
  });
});
