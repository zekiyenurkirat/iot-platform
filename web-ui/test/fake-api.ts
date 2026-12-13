import type { FetchFn } from "../src/api/client";
import type { Role, Stats, Threshold } from "../src/api/types";

/** Sahte API: gerçek uç noktaların biçiminde yanıt verir; kesinti ve hata taklit edilebilir. */
export type Mode = "ok" | "network" | "database" | "unauthorized" | "server" | "locked";

export const STATS: Stats = {
  readings: 14525,
  devices: 10,
  alarms: 82,
  blockedDuplicates: 168,
  duplicatesByCause: { TEKRAR_GONDERIM: 168, YENIDEN_OKUMA: 3760, BILINMIYOR: 8942 },
  rejectedByProcessingService: 3,
  lastRecordedAt: "2000-01-01T00:00:00Z",
};

export interface FakeApi {
  fetchFn: FetchFn;
  mode: Mode;
  stats: Stats;
  role: Role;
  payload: string;
  /** "GET /api/stats" biçiminde, geliş sırasıyla. */
  calls: string[];
  lastHeaders: Record<string, string>;
  thresholds: Threshold[];
  /** Verilirse eşik güncellemesi bu durum koduyla reddedilir. */
  putStatus: number | null;
  /** Gönderilen eşik güncellemelerinin gövdeleri. */
  updates: unknown[];
  /** Alarm olayları; status=AKTIF sorgusunda süzülür. */
  events: Record<string, unknown>[];
  /** /api/readings'in döndürdüğü kayıt sayısı. */
  readingCount: number;
}

const event = { deviceId: "sensor-001", sensorType: "TEMPERATURE", unit: "C" };

const json = (body: unknown, status = 200): Response =>
  new Response(JSON.stringify(body), { status, headers: { "Content-Type": "application/json" } });

const page = (items: unknown[], totalItems = items.length): Response => json({ items, page: 0, size: 20, totalItems });

export function fakeApi(): FakeApi {
  const api: FakeApi = {
    mode: "ok",
    stats: { ...STATS },
    role: "VIEWER",
    payload: "{bozuk",
    calls: [],
    lastHeaders: {},
    thresholds: [
      { sensorType: "HUMIDITY", minValue: 20, maxValue: 80, updatedAt: "2000-01-01T00:00:00Z" },
      { sensorType: "TEMPERATURE", minValue: 10, maxValue: 50, updatedAt: "2000-01-01T00:00:00Z" },
      { sensorType: "VIBRATION", minValue: 0, maxValue: 10, updatedAt: "2000-01-01T00:00:00Z" },
    ],
    putStatus: null,
    updates: [],
    events: [
      {
        ...event,
        startedAt: "2000-01-01T00:00:05Z",
        lastSeenAt: "2000-01-01T00:00:09Z",
        endedAt: null,
        minValue: 61.5,
        maxValue: 79,
        readingCount: 5,
        status: "AKTIF",
      },
      {
        ...event,
        startedAt: "2000-01-01T00:00:01Z",
        lastSeenAt: "2000-01-01T00:00:02Z",
        endedAt: "2000-01-01T00:00:03Z",
        minValue: 70,
        maxValue: 70,
        readingCount: 1,
        status: "TEMIZLENDI",
      },
    ],
    readingCount: 1,
    fetchFn: async (url, init) => {
      const path = url.replace("http://api.test", "");
      api.calls.push(`${init.method ?? "GET"} ${path}`);
      api.lastHeaders = (init.headers ?? {}) as Record<string, string>;
      if (api.mode === "network") throw new TypeError("Failed to fetch");
      if (api.mode === "database") return json({ status: 503 }, 503);
      if (api.mode === "server") return json({ status: 500 }, 500);
      if (api.mode === "locked") {
        return new Response("{}", { status: 429, headers: { "Retry-After": "42" } });
      }
      if (path === "/api/auth/login") {
        const body = JSON.parse(String(init.body)) as { password: string };
        // Gerçek API gibi: 72 baytı aşan ya da biçimi geçersiz girdi 400
        if (new TextEncoder().encode(body.password).length > 72 || body.password === "bicimsiz") {
          return json({ status: 400 }, 400);
        }
        return body.password === "dogru"
          ? json({ token: "belirtec", tokenType: "Bearer", expiresIn: 3600, role: api.role })
          : json({ status: 401 }, 401);
      }
      if (api.mode === "unauthorized") return json({ status: 401 }, 401);
      if (path === "/api/stats") return json(api.stats);
      if (path === "/api/thresholds") return json(api.thresholds);
      if (init.method === "PUT" && path.startsWith("/api/thresholds/")) {
        if (api.putStatus !== null) return json({ status: api.putStatus }, api.putStatus);
        const update = JSON.parse(String(init.body)) as { minValue: number; maxValue: number };
        api.updates.push(update);
        const type = path.slice("/api/thresholds/".length);
        const saved = { ...api.thresholds.find((t) => t.sensorType === type)!, ...update };
        saved.updatedAt = "2000-01-02T00:00:00Z";
        api.thresholds = api.thresholds.map((t) => (t.sensorType === type ? saved : t));
        return json(saved);
      }
      if (path === "/api/devices") return json([{ deviceId: "sensor-001", sensorType: "TEMPERATURE", unit: "C" }]);
      if (path.startsWith("/api/readings")) {
        return json(
          Array.from({ length: api.readingCount }, (_, i) => ({
            eventId: "11111111-1111-1111-1111-111111111111",
            deviceId: "sensor-001",
            sensorType: "TEMPERATURE",
            unit: "C",
            value: 21.5 + i,
            measuredAt: "2000-01-01T00:00:00Z",
            receivedAt: "2000-01-01T00:00:01Z",
          })),
        );
      }
      if (path.startsWith("/api/alarm-events")) {
        const items = path.includes("status=AKTIF") ? api.events.filter((e) => e.status === "AKTIF") : api.events;
        return page(items, items.length);
      }
      if (path.startsWith("/api/alarms")) {
        return page(
          [
            {
              id: 1,
              message: "deger 75.0 ust esik 50.0 uzerinde (TEMPERATURE)",
              createdAt: "2000-01-01T00:00:00Z",
              deviceId: "sensor-001",
              sensorType: "TEMPERATURE",
              unit: "C",
              value: 75,
            },
          ],
          45,
        );
      }
      if (path.startsWith("/api/duplicates")) {
        return page([
          {
            eventId: "22222222-2222-2222-2222-222222222222",
            deviceId: "sensor-001",
            cause: "TEKRAR_GONDERIM",
            detectedAt: "2000-01-01T00:00:00Z",
            unit: "C",
            value: 21,
            partition: 1,
            offset: 7,
          },
        ]);
      }
      if (path.startsWith("/api/rejected-messages")) {
        return page([
          {
            id: 1,
            topic: "sensor.readings",
            partition: 0,
            offset: 4,
            reason: "Geçersiz JSON",
            payload: api.payload,
            createdAt: "2000-01-01T00:00:00Z",
          },
        ]);
      }
      return json({ status: 404 }, 404);
    },
  };
  return api;
}
