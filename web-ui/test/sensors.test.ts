import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { createApp } from "../src/app";
import type { Reading, Role, SensorType } from "../src/api/types";
import { isOutside, lineChart, ticks } from "../src/ui/chart";
import { formatAgo } from "../src/ui/format";
import { fakeApi, type FakeApi } from "./fake-api";

let root: HTMLElement;
let api: FakeApi;

const NOW = Date.parse("2000-01-01T00:10:00Z");
const query = <T extends Element>(selector: string): T => root.querySelector<T>(selector)!;
const all = (selector: string): Element[] => [...root.querySelectorAll(selector)];
const settle = (ms = 0) => vi.advanceTimersByTimeAsync(ms);
const reading = (deviceId: string, sensorType: SensorType, value: number, minutesAgo: number): Reading => ({
  eventId: `${deviceId}-${minutesAgo}`,
  deviceId,
  sensorType,
  unit: sensorType === "TEMPERATURE" ? "C" : "%",
  value,
  measuredAt: new Date(NOW - minutesAgo * 60_000).toISOString(),
  receivedAt: new Date(NOW - minutesAgo * 60_000).toISOString(),
});

/** Sensörler bölümünün istediği uçlar; diğerleri ortak sahte API'ye gider. */
function open(role: Role, extra: { deviceWithoutReading?: boolean } = {}): void {
  api.role = role;
  const devices = [
    { deviceId: "sensor-001", sensorType: "TEMPERATURE", unit: "C" },
    { deviceId: "sensor-002", sensorType: "HUMIDITY", unit: "%" },
    ...(extra.deviceWithoutReading ? [{ deviceId: "sensor-003", sensorType: "VIBRATION", unit: "mm/s" }] : []),
  ];
  const series: Record<string, Reading[]> = {
    "sensor-001": [reading("sensor-001", "TEMPERATURE", 75, 2), reading("sensor-001", "TEMPERATURE", 21, 3)],
    "sensor-002": [reading("sensor-002", "HUMIDITY", 40, 1)],
  };
  const json = (body: unknown, status = 200) => new Response(JSON.stringify(body), { status });
  createApp(root, {
    baseUrl: "http://api.test",
    intervalMs: 3000,
    now: () => NOW,
    fetchFn: async (url, init) => {
      const path = url.replace("http://api.test", "");
      const match = /^\/api\/devices\/([^/]+)\/(latest|readings)/.exec(path);
      if (match || path === "/api/devices") {
        api.calls.push(`GET ${path}`);
        if (!match) return json(devices);
        const items = series[match[1]];
        if (match[2] === "latest") return items ? json(items[0]) : json({ status: 404 }, 404);
        return json({ items: items ?? [], page: 0, size: 50, totalItems: items?.length ?? 0 });
      }
      return api.fetchFn(url, init);
    },
  });
}

async function openSensors(role: Role = "VIEWER", extra: { deviceWithoutReading?: boolean } = {}): Promise<void> {
  open(role, extra);
  query<HTMLInputElement>("#username").value = "kullanici";
  query<HTMLInputElement>("#password").value = "dogru";
  query<HTMLFormElement>("form").requestSubmit();
  await settle();
  query<HTMLButtonElement>('[data-tab="sensors"]').click();
  await settle();
}

const rows = (): string[][] =>
  all(".sensors tbody tr").map((row) => [...row.querySelectorAll("td")].map((cell) => cell.textContent!));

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

describe("sensörler bölümü", () => {
  it("toplam sayı, tür dağılımı ve her sensörün son değeri ile ne kadar önce geldiği", async () => {
    await openSensors();

    expect(all(".sensor-summary .chip").map((c) => c.textContent)).toEqual([
      "Toplam sensör 2",
      "Sıcaklık 1",
      "Nem 1",
      "Titreşim 0",
      "Alarm durumunda 1",
    ]);
    expect(rows()).toEqual([
      ["sensor-001", "Sıcaklık", "75 °C", "2 dk önce", "Alarm"],
      ["sensor-002", "Nem", "40 %", "1 dk önce", "Normal"],
    ]);
  });

  it("aktif alarm olayı olan sensör hem renkle hem yazıyla işaretlenir; çevrimiçi bilgisi yok", async () => {
    await openSensors();

    expect(all(".sensors tbody tr")[0].classList.contains("row-alarm")).toBe(true);
    expect(all(".sensors tbody tr")[1].classList.contains("row-alarm")).toBe(false);
    expect(api.calls).toContain("GET /api/alarm-events?status=AKTIF&size=100");
    expect(root.textContent).not.toMatch(/çevrim(içi|dışı)/i);
  });

  it("alarmlı sensörün grafiği kendiliğinden açılır: iki eşik çizgisi, çizgi ve eşik dışı nokta", async () => {
    await openSensors();

    expect(query(".sensor-chart h2").textContent).toBe("sensor-001 · Sıcaklık");
    expect(api.calls).toContain("GET /api/devices/sensor-001/readings?size=50");
    expect(all(".chart-limit")).toHaveLength(2);
    expect(all(".chart-limit-label").map((t) => t.textContent)).toEqual(["Üst eşik 50 °C", "Alt eşik 10 °C"]);
    expect(query(".chart-line").getAttribute("points")!.split(" ")).toHaveLength(2);
    expect(all(".chart-point.out")).toHaveLength(1);
    expect(query(".chart-box figcaption").textContent).toContain("Eşik dışı: 1");
  });

  it("satıra tıklayınca o sensörün grafiği açılır ve yenilemede seçim korunur", async () => {
    await openSensors();

    query<HTMLButtonElement>('[data-device="sensor-002"]').click();
    await settle();
    await settle(3000);

    expect(query(".sensor-chart h2").textContent).toBe("sensor-002 · Nem");
    expect(query('[data-device="sensor-002"]').getAttribute("aria-pressed")).toBe("true");
  });

  it("okuması olmayan cihaz hata vermez, çizgi ile gösterilir", async () => {
    await openSensors("VIEWER", { deviceWithoutReading: true });

    expect(rows()[2]).toEqual(["sensor-003", "Titreşim", "—", "—", "Normal"]);
    expect(query<HTMLElement>(".banner").hidden).toBe(true);
  });

  it("cihaz süzgeci bu bölümde gizlidir ve yalnız okuma istekleri gider", async () => {
    await openSensors("ADMIN");

    expect(query<HTMLElement>("#device").closest("label")!.hidden).toBe(true);
    expect(api.calls.filter((c) => !c.startsWith("GET ") && c !== "POST /api/auth/login")).toEqual([]);
  });
});

describe("grafik ve zaman yazımı", () => {
  it("geçen süre saniye, dakika, saat ve gün olarak yazılır", () => {
    const ago = (seconds: number) => formatAgo(new Date(NOW - seconds * 1000).toISOString(), NOW);

    expect([ago(-5), ago(5), ago(45), ago(125), ago(7200), ago(200_000)]).toEqual([
      "az önce",
      "az önce",
      "45 sn önce",
      "2 dk önce",
      "2 sa önce",
      "2 gün önce",
    ]);
  });

  it("eksen değerleri yuvarlaktır ve veriyi kapsar", () => {
    expect(ticks(10, 75)).toEqual([0, 20, 40, 60, 80]);
    expect(ticks(0, 10)).toEqual([0, 5, 10]);
  });

  it("eşiğin üzerindeki değer eşik dışı sayılmaz", () => {
    const limit = { sensorType: "TEMPERATURE" as const, minValue: 10, maxValue: 50, updatedAt: "" };

    expect([isOutside(10, limit), isOutside(50, limit), isOutside(50.01, limit), isOutside(9.99, limit)]).toEqual([
      false,
      false,
      true,
      true,
    ]);
    expect(isOutside(1000, undefined)).toBe(false);
  });

  it("okuma yoksa grafik yerine not; tek okumada çizim bozulmaz", () => {
    expect(lineChart([], undefined).textContent).toBe("Bu sensörde okuma yok.");

    const single = lineChart([reading("sensor-001", "TEMPERATURE", 20, 1)], undefined);

    expect(single.innerHTML).not.toContain("NaN");
    expect(single.querySelectorAll(".chart-limit")).toHaveLength(0);
  });
});
