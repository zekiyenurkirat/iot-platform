import { afterEach, beforeEach, describe, expect, it, vi, type MockInstance } from "vitest";
import { createApp } from "../src/app";
import type { Role } from "../src/api/types";
import { fakeApi, type FakeApi } from "./fake-api";

let root: HTMLElement;
let api: FakeApi;
let confirm: MockInstance<(message?: string) => boolean>;

const text = (): string => root.textContent ?? "";
const query = <T extends HTMLElement>(selector: string): T => root.querySelector<T>(selector)!;
const settle = (ms = 0) => vi.advanceTimersByTimeAsync(ms);

const row = (type: string): HTMLElement => query(`tr[data-type="${type}"]`);
const inputs = (type: string): HTMLInputElement[] => [...row(type).querySelectorAll("input")];
const status = (): string => query(".threshold-status").textContent ?? "";
const puts = (): string[] => api.calls.filter((call) => call.startsWith("PUT"));

async function openThresholds(role: Role): Promise<void> {
  api.role = role;
  createApp(root, { baseUrl: "http://api.test", fetchFn: api.fetchFn, intervalMs: 3000, now: () => 1_000_000 });
  query<HTMLInputElement>("#username").value = role.toLowerCase();
  query<HTMLInputElement>("#password").value = "dogru";
  query<HTMLFormElement>("form").requestSubmit();
  await settle();
  query<HTMLButtonElement>('[data-tab="thresholds"]').click();
  await settle();
}

async function save(type: string, min: string, max: string): Promise<void> {
  const [minInput, maxInput] = inputs(type);
  minInput.value = min;
  maxInput.value = max;
  row(type).querySelector("button")!.click();
  await settle(50); // onay penceresinden önce bir ekran çizimi beklenir
}

beforeEach(() => {
  vi.useFakeTimers();
  sessionStorage.clear();
  document.body.replaceChildren((root = document.createElement("div")));
  api = fakeApi();
  confirm = vi.spyOn(window, "confirm").mockReturnValue(true);
});

afterEach(() => {
  root.querySelector<HTMLButtonElement>("header .button")?.click();
  vi.useRealTimers();
  vi.restoreAllMocks();
});

describe("eşikler sekmesi", () => {
  it("VIEWER üç eşiği görür; düzenleme kutusu ve Kaydet düğmesi yoktur", async () => {
    await openThresholds("VIEWER");

    const cells = [...row("TEMPERATURE").querySelectorAll("td")].map((cell) => cell.textContent);
    expect(cells.slice(0, 4)).toEqual(["Sıcaklık", "°C", "10", "50"]);
    expect(root.querySelectorAll("tr[data-type]").length).toBe(3);
    expect(root.querySelector(".thresholds input, .thresholds button")).toBeNull();
    expect(text()).toContain("Bu bölümü yalnızca görüntüleyebilirsiniz; eşikleri yönetici değiştirir.");
    expect(query<HTMLSelectElement>("#device").closest<HTMLElement>(".filter")!.hidden).toBe(true);
  });

  it("ADMIN onay verince PUT gider, tablo yenilenir", async () => {
    await openThresholds("ADMIN");

    await save("TEMPERATURE", "10", "55");

    expect(confirm).toHaveBeenCalledWith("TEMPERATURE 10–50 → 10–55 olarak değiştirilsin mi?");
    expect(puts()).toEqual(["PUT /api/thresholds/TEMPERATURE"]);
    expect(api.updates).toEqual([{ minValue: 10, maxValue: 55 }]);
    expect(status()).toBe("Sıcaklık eşiği kaydedildi: 10–55");
    expect(inputs("TEMPERATURE").map((i) => i.value)).toEqual(["10", "55"]);
    expect(api.calls.slice(api.calls.indexOf("PUT /api/thresholds/TEMPERATURE"))).toContain("GET /api/thresholds");
  });

  it("onay verilmezse istek gitmez", async () => {
    confirm.mockReturnValue(false);
    await openThresholds("ADMIN");

    await save("TEMPERATURE", "10", "55");

    expect(puts()).toEqual([]);
    expect(status()).toBe("Kaydedilmedi.");
  });

  it.each([
    ["50", "50", "Alt eşik üst eşikten küçük olmalı."],
    ["60", "50", "Alt eşik üst eşikten küçük olmalı."],
    ["on", "50", "sayı olmalı"],
    ["", "50", "sayı olmalı"],
    ["10", "1.000", "sayı olmalı"],
    ["10", "1e3", "sayı olmalı"],
    ["10", "Infinity", "sayı olmalı"],
    ["10", "50", "Değişiklik yok."],
  ])("alt=%s üst=%s: istek ve onay penceresi olmadan uyarır", async (min, max, message) => {
    await openThresholds("ADMIN");

    await save("TEMPERATURE", min, max);

    expect(status()).toContain(message);
    expect(confirm).not.toHaveBeenCalled();
    expect(puts()).toEqual([]);
  });

  it("doğrulama geçince önceki uyarı, onay penceresi açılmadan önce silinir", async () => {
    let shownAtConfirm: string | null = null;
    confirm.mockImplementation(() => {
      shownAtConfirm = status();
      return false;
    });
    await openThresholds("ADMIN");
    await save("TEMPERATURE", "60", "50");
    expect(status()).toBe("Alt eşik üst eşikten küçük olmalı.");

    const [min, max] = inputs("TEMPERATURE");
    min.value = "10";
    max.value = "55";
    row("TEMPERATURE").querySelector("button")!.click();

    expect(status()).toBe("");
    expect(confirm).not.toHaveBeenCalled(); // önce ekran çizilir, sonra pencere açılır
    await settle(50);
    expect(shownAtConfirm).toBe("");
    expect(status()).toBe("Kaydedilmedi.");
  });

  it("virgüllü ondalık kabul edilir", async () => {
    await openThresholds("ADMIN");

    await save("TEMPERATURE", "-5,5", "50,25");

    expect(api.updates).toEqual([{ minValue: -5.5, maxValue: 50.25 }]);
    expect(inputs("TEMPERATURE").map((i) => i.value)).toEqual(["-5,5", "50,25"]);
  });

  it.each([
    [400, "Sunucu değeri reddetti (400)"],
    [403, "Bu işlem için yetkiniz yok (403)"],
    [503, "Veritabanına ulaşılamıyor; değişiklik kaydedilmedi."],
    [500, "Sunucu hatası. Kaydedilip kaydedilmediğini"],
  ])("sunucu %i dönerse Türkçe açıklama yazar ve düğme yeniden açılır", async (code, message) => {
    await openThresholds("ADMIN");
    api.putStatus = code;

    await save("TEMPERATURE", "10", "55");

    expect(status()).toContain(message);
    expect(query(".threshold-status").classList.contains("form-error")).toBe(true);
    expect(row("TEMPERATURE").querySelector("button")!.disabled).toBe(false);
  });

  it("kayıtta 401 gelirse giriş ekranına döner", async () => {
    await openThresholds("ADMIN");
    api.putStatus = 401;

    await save("TEMPERATURE", "10", "55");

    expect(text()).toContain("Oturum süresi doldu");
    expect(sessionStorage.length).toBe(0);
  });

  it("otomatik yenileme yazılmakta olan kutuya dokunmaz, ötekileri günceller", async () => {
    await openThresholds("ADMIN");
    const [min, max] = inputs("TEMPERATURE");
    max.value = "57";
    api.thresholds = api.thresholds.map((t) =>
      t.sensorType === "TEMPERATURE" ? { ...t, minValue: 12, maxValue: 52, updatedAt: "2000-01-03T00:00:00Z" } : t,
    );

    await settle(3000);

    expect(inputs("TEMPERATURE")[1]).toBe(max); // aynı öğe: odak kaybolmaz
    expect(max.value).toBe("57");
    expect(min.value).toBe("12");

    max.value = "60";
    row("TEMPERATURE").querySelector("button")!.click();
    await settle(50);
    // Onaydaki "eski" değer en son sunucudan gelendir
    expect(confirm).toHaveBeenCalledWith("TEMPERATURE 12–52 → 12–60 olarak değiştirilsin mi?");
  });

  it("kayıttan önceki eski bir yanıt yeni değeri geri almaz", async () => {
    await openThresholds("ADMIN");
    const before = api.thresholds;
    await save("TEMPERATURE", "10", "55");

    api.thresholds = before; // gecikmiş yanıt: eski updatedAt
    await settle(3000);

    expect(inputs("TEMPERATURE")[1].value).toBe("55");
  });

  it("sekmeden çıkıp dönünce kaydedilmemiş değer silinir", async () => {
    await openThresholds("ADMIN");
    inputs("TEMPERATURE")[1].value = "99";

    query<HTMLButtonElement>('[data-tab="alarms"]').click();
    await settle();
    query<HTMLButtonElement>('[data-tab="thresholds"]').click();
    await settle();

    expect(inputs("TEMPERATURE")[1].value).toBe("50");
  });
});
