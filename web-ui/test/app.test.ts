import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { createApp } from "../src/app";
import type { Role } from "../src/api/types";
import { fakeApi, type FakeApi } from "./fake-api";

let root: HTMLElement;
let api: FakeApi;
let clock: number;

const text = (): string => root.textContent ?? "";
const query = <T extends HTMLElement>(selector: string): T => root.querySelector<T>(selector)!;
const banner = (): HTMLElement => query(".banner");
const cardValues = (): string[] => [...root.querySelectorAll(".card-value")].map((e) => e.textContent!);
/** Bekleyen istekler ve zamanlayıcılar işlensin. */
const settle = (ms = 0) => vi.advanceTimersByTimeAsync(ms);

function open(): void {
  createApp(root, { baseUrl: "http://api.test", fetchFn: api.fetchFn, intervalMs: 3000, now: () => clock });
}

async function login(role: Role = "VIEWER", password = "dogru"): Promise<void> {
  api.role = role;
  open();
  query<HTMLInputElement>("#username").value = role.toLowerCase();
  query<HTMLInputElement>("#password").value = password;
  query<HTMLFormElement>("form").requestSubmit();
  await settle();
}

async function openTab(id: string): Promise<void> {
  query<HTMLButtonElement>(`[data-tab="${id}"]`).click();
  await settle();
}

beforeEach(() => {
  vi.useFakeTimers();
  sessionStorage.clear();
  document.body.replaceChildren((root = document.createElement("div")));
  api = fakeApi();
  clock = 1_000_000;
});

afterEach(() => {
  // açık paneli kapat: zamanlayıcı bir sonraki teste sarkmasın
  root.querySelector<HTMLButtonElement>("header .button")?.click();
  vi.useRealTimers();
});

describe("giriş", () => {
  it("yanlış parolada Türkçe ileti gösterir, oturum açmaz", async () => {
    await login("VIEWER", "yanlis");

    expect(text()).toContain("Kullanıcı adı veya parola hatalı");
    expect(sessionStorage.length).toBe(0);
  });

  it.each([
    ["a".repeat(73), "Parola çok uzun (en fazla 72 bayt)"],
    ["ş".repeat(37), "Parola çok uzun (en fazla 72 bayt)"], // 37 karakter, 74 bayt: kutu sınırı tek başına yetmez
    ["bicimsiz", "Kullanıcı adı veya parola geçersiz biçimde"],
  ])("400 yanıtında genel sunucu hatası yerine nedeni yazar (%#)", async (password, message) => {
    await login("VIEWER", password);

    expect(text()).toContain(message);
    expect(text()).not.toContain("sunucu hatası");
    expect(query<HTMLButtonElement>("form button").disabled).toBe(false);
    expect(sessionStorage.length).toBe(0);
  });

  it("parola kutusu sınırı 72 bayttan bir fazladır: yapıştırılan uzun parola geçerli uzunluğa kesilmez", () => {
    open();

    expect(query<HTMLInputElement>("#password").maxLength).toBe(73);
  });

  it.each([
    ["network", "API'ye ulaşılamıyor"],
    ["database", "Veritabanına ulaşılamıyor"],
  ] as const)("girişte %s durumu anlaşılır yazılır", async (mode, message) => {
    api.mode = mode;
    await login();

    expect(text()).toContain(message);
    expect(query<HTMLButtonElement>("form button").disabled).toBe(false);
  });

  it("çok fazla yanlış denemede kalan süreyi söyler ve yeniden denemeye izin verir", async () => {
    api.mode = "locked";
    await login();

    expect(text()).toContain("Çok fazla hatalı deneme, 42 saniye sonra yeniden deneyin");
    expect(query<HTMLButtonElement>("form button").disabled).toBe(false);
    expect(sessionStorage.length).toBe(0);
  });

  it("başarılı girişte panel açılır ve istekler belirteçle gider", async () => {
    await login();

    expect(cardValues()).toEqual(["14.525", "168", "82", "3"]);
    expect(api.lastHeaders.Authorization).toBe("Bearer belirtec");
    expect(sessionStorage.length).toBe(1);
  });

  it("sayfa yenilenince oturum korunur", async () => {
    await login();
    document.body.replaceChildren((root = document.createElement("div")));
    open();
    await settle();

    expect(text()).toContain("IoT İzleme Paneli");
    expect(root.querySelector("form")).toBeNull();
  });
});

describe("panel metinleri ve rol", () => {
  it("'reddedilen' yalnızca işleme servisine aittir, okumalar 'son kaydedilen' diye adlandırılır", async () => {
    await login();

    expect(text()).toContain("yalnızca işleme servisinin reddettikleri");
    expect(text()).toContain("Son kaydedilen okumalar");
    expect(text()).not.toContain("son ölçülen");
    expect(text()).toContain("cihazın tekrar gönderdiği kopyalar");
    expect(root.querySelector(".cards")!.textContent).not.toMatch(/yeniden okuma|bilinmiyor|3\.760|8\.942/);
  });

  it("VIEWER reddedilenler sekmesini görmez ve o adrese istek yapmaz", async () => {
    await login("VIEWER");
    await settle(9000);

    expect(root.querySelector('[data-tab="rejected"]')).toBeNull();
    expect(api.calls.some((call) => call.includes("rejected-messages"))).toBe(false);
  });

  it("ADMIN reddedilenleri görür; HTML içeren gövde düz metin kalır", async () => {
    api.payload = '<img src=x onerror="window.hacked=true"><script>1</script>';
    await login("ADMIN");
    await openTab("rejected");

    expect(query(".payload").textContent).toBe(api.payload);
    expect(root.querySelector("img, script")).toBeNull();
  });

  it("alarm iletisi Türkçe harflerle gösterilir ve sayfalanır", async () => {
    await login();
    await openTab("alarms");

    expect(text()).toContain("Üst eşik 50 üzerinde (değer 75)");
    expect(text()).toContain("Sayfa 1 / 3 (toplam 45)");
    [...root.querySelectorAll<HTMLButtonElement>(".pager button")][1].click();
    await settle();
    expect(api.calls).toContain("GET /api/alarms?page=1&size=20");
  });

  it("mükerrer sekmesi varsayılan olarak tekrar gönderimi ister; cihaz ve neden filtresi uygulanır", async () => {
    await login();
    await openTab("duplicates");
    expect(api.calls).toContain("GET /api/duplicates?page=0&size=20&cause=TEKRAR_GONDERIM");

    query<HTMLSelectElement>("#device").value = "sensor-001";
    query<HTMLSelectElement>("#device").dispatchEvent(new Event("change"));
    query<HTMLSelectElement>("#cause").value = "HEPSI";
    query<HTMLSelectElement>("#cause").dispatchEvent(new Event("change"));
    await settle();

    expect(api.calls).toContain("GET /api/duplicates?page=0&size=20&cause=HEPSI&deviceId=sensor-001");
  });
});

describe("otomatik yenileme", () => {
  it("sayılar kendiliğinden güncellenir ve açılıştan beri artış gösterilir", async () => {
    await login();
    api.stats = { ...api.stats, readings: 17525, blockedDuplicates: 1068 };

    await settle(3000);

    expect(cardValues()).toEqual(["17.525", "1.068", "82", "3"]);
    expect(text()).toContain("+3.000 (panel açıldığından beri)");
    expect(text()).toContain("+900 (panel açıldığından beri)");
  });

  it.each([
    ["network", "API'ye ulaşılamıyor, yeniden deneniyor"],
    ["database", "Veritabanına ulaşılamıyor, yeniden deneniyor"],
    ["server", "Sunucu hatası, yeniden deneniyor"],
  ] as const)("%s kesintisinde uyarı çıkar, eski değerler kalır, bağlantı gelince uyarı kalkar", async (mode, message) => {
    await login();
    expect(banner().hidden).toBe(true);

    api.mode = mode;
    await settle(3000);
    expect(banner().hidden).toBe(false);
    expect(banner().textContent).toContain(message);
    expect(cardValues()).toEqual(["14.525", "168", "82", "3"]);
    expect(query("main").classList.contains("stale")).toBe(true);

    const before = api.calls.length;
    await settle(6000);
    expect(api.calls.length).toBeGreaterThan(before); // yeniden deniyor

    api.mode = "ok";
    api.stats = { ...api.stats, readings: 14600 };
    await settle(3000);
    expect(banner().hidden).toBe(true);
    expect(query("main").classList.contains("stale")).toBe(false);
    expect(cardValues()[0]).toBe("14.600");
  });

  it("panel veritabanı kapalıyken açılsa da çalışır ve sonra veriyle dolar", async () => {
    await login();
    document.body.replaceChildren((root = document.createElement("div")));
    api.mode = "database";
    open();
    await settle();
    expect(cardValues()).toEqual(["—", "—", "—", "—"]);
    expect(banner().hidden).toBe(false);

    api.mode = "ok";
    await settle(3000);
    expect(cardValues()[0]).toBe("14.525");
    expect(query<HTMLSelectElement>("#device").options.length).toBe(2);
  });
});

describe("oturumun bitmesi", () => {
  it("401 gelince giriş ekranına döner ve yenileme durur", async () => {
    await login();
    api.mode = "unauthorized";
    await settle(3000);

    expect(text()).toContain("Oturum süresi doldu, yeniden giriş yapın");
    expect(sessionStorage.length).toBe(0);
    const calls = api.calls.length;
    await settle(30000);
    expect(api.calls.length).toBe(calls);
  });

  it("belirteç süresi dolunca sunucuya sormadan çıkar", async () => {
    await login();
    clock += 3600 * 1000;
    const calls = api.calls.length;
    await settle(3000);

    expect(text()).toContain("Oturum süresi doldu");
    expect(api.calls.length).toBe(calls);
  });

  it("Çıkış düğmesi belirteci siler ve yenilemeyi durdurur", async () => {
    await login();
    query<HTMLButtonElement>("header .button").click();

    expect(root.querySelector("form")).not.toBeNull();
    expect(sessionStorage.length).toBe(0);
    const calls = api.calls.length;
    await settle(30000);
    expect(api.calls.length).toBe(calls);
  });
});
