import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { createApp } from "../src/app";
import { toastText } from "../src/views/bell";
import { fakeApi, type FakeApi } from "./fake-api";

let root: HTMLElement;
let api: FakeApi;

const query = <T extends Element>(selector: string): T => root.querySelector<T>(selector)!;
const settle = (ms = 0) => vi.advanceTimersByTimeAsync(ms);
const rows = () => root.querySelectorAll(".tab-content tbody tr").length;
const active = (deviceId: string, startedAt = "2000-01-01T00:01:00Z") => ({
  deviceId,
  sensorType: "TEMPERATURE",
  unit: "C",
  startedAt,
  lastSeenAt: startedAt,
  endedAt: null,
  minValue: 61,
  maxValue: 61,
  readingCount: 1,
  status: "AKTIF",
});

async function login(): Promise<void> {
  createApp(root, { baseUrl: "http://api.test", fetchFn: api.fetchFn, intervalMs: 3000, now: () => 1_000_000 });
  query<HTMLInputElement>("#username").value = "viewer";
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

describe("zil ve alarm uyarısı", () => {
  it("başlıkta aktif olay sayısı; açılışta zaten süren olay için uyarı çıkmaz", async () => {
    await login();

    expect(query("header .bell-count").textContent).toBe("1");
    expect(query("header .bell").getAttribute("aria-label")).toBe("Aktif alarm olayı: 1");
    expect(query<HTMLElement>(".toast").hidden).toBe(true);
    expect(api.calls).toContain("GET /api/alarm-events?status=AKTIF&size=100");
  });

  it("yeni olay başlayınca sayı artar, uyarı çıkar ve birkaç saniye sonra kaybolur", async () => {
    await login();

    api.events = [...api.events, active("sensor-004")];
    await settle(3000);

    expect(query(".bell-count").textContent).toBe("2");
    expect(query<HTMLElement>(".toast").hidden).toBe(false);
    expect(query(".toast").textContent).toBe("sensor-004 alarm durumunda");

    await settle(5000);
    expect(query<HTMLElement>(".toast").hidden).toBe(true);

    await settle(6000); // aynı olay sürerken yeniden uyarılmaz
    expect(query<HTMLElement>(".toast").hidden).toBe(true);
  });

  it("aynı sensörde sonradan başlayan yeni olay yeniden uyarır; olay kalmayınca sayı sıfır", async () => {
    await login();
    api.events = [];
    await settle(3000);
    expect(query(".bell-count").textContent).toBe("0");
    expect(query(".bell").classList.contains("ringing")).toBe(false);

    api.events = [active("sensor-001", "2000-01-01T00:05:00Z")];
    await settle(3000);

    expect(query(".toast").textContent).toBe("sensor-001 alarm durumunda");
  });

  it("çok sayıda sensör tek iletide özetlenir", () => {
    expect(toastText(["sensor-004"])).toBe("sensor-004 alarm durumunda");
    expect(toastText(["a", "b", "c", "d", "e"])).toBe("a, b, c ve 2 sensör daha alarm durumunda");
  });
});

describe("son kaydedilen okumalar sayfaları", () => {
  it("en son 200 okuma istenir, 20'şer sayfalanır", async () => {
    api.readingCount = 45;
    await login();

    expect(api.calls).toContain("GET /api/readings?limit=200");
    expect(rows()).toBe(20);
    expect(query(".page-info").textContent).toBe("Sayfa 1 / 3 (toplam 45)");
    const [previous, next] = [...root.querySelectorAll<HTMLButtonElement>(".pager button")];
    expect(previous.disabled).toBe(true);

    next.click();
    await settle();
    next.click();
    await settle();

    expect(query(".page-info").textContent).toBe("Sayfa 3 / 3 (toplam 45)");
    expect(rows()).toBe(5);
    expect(next.disabled).toBe(true);
  });
});
