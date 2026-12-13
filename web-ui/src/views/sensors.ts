import { ApiError, type ApiClient } from "../api/client";
import type { Alarm, AlarmEvent, Device, Page, Reading, SensorType, Threshold } from "../api/types";
import { lineChart } from "../ui/chart";
import { el } from "../ui/dom";
import { SENSOR_NAMES, formatAgo, formatTime, formatValue } from "../ui/format";

/** Grafikte bir sayfada gösterilen okuma sayısı (API'nin sayfa üst sınırı 100). */
export const CHART_SIZE = 50;
/** Alarm kaydı ile okumanın alınma zamanı arasındaki en büyük fark için pay. */
const ALARM_MARGIN_MS = 5000;

/**
 * Sensörler bölümü verisi. Mevcut uçlar kullanılır, arka uç değişmedi: her sensör için ayrı bir "son değer" isteği
 * gider. 10 sensörde sorun değil; sensör sayısı yüzlere çıkarsa toplu bir uç gerekir.
 */
export interface SensorData {
  devices: Device[];
  latest: Map<string, Reading>;
  /** AKTİF alarm olayı olan cihazlar. */
  alarming: Set<string>;
  thresholds: Threshold[];
  selected: string | null;
  /** Seçili sensörün bu sayfadaki okumaları (yeniden eskiye). */
  readings: Reading[];
  totalReadings: number;
  page: number;
  /** Bu okumalardan alarm üretmiş olanların olay kimlikleri. */
  alarmed: Set<string>;
}

/**
 * Grafikteki kırmızı noktalar güncel eşiğe göre YENİDEN HESAPLANMAZ: alarm kararı ölçüm işlenirken verilir ve eşik
 * sonradan değişse de geçmiş değişmez (ADR-0015). Bu yüzden alarm kayıtları sorulur.
 */
async function alarmedAmong(client: ApiClient, deviceId: string, readings: Reading[]): Promise<Set<string>> {
  const ids = new Set<string>();
  if (readings.length === 0) return ids;
  const times = readings.map((r) => Date.parse(r.receivedAt));
  const range = new URLSearchParams({
    deviceId,
    from: new Date(Math.min(...times) - ALARM_MARGIN_MS).toISOString(),
    to: new Date(Math.max(...times) + ALARM_MARGIN_MS).toISOString(),
    size: "100",
  });
  for (let page = 0; page < 3; page++) {
    const alarms = await client.get<Page<Alarm>>(`/api/alarms?${range}&page=${page}`);
    alarms.items.forEach((a) => ids.add(a.eventId));
    if ((page + 1) * 100 >= alarms.totalItems) break;
  }
  return ids;
}

export async function loadSensors(client: ApiClient, selected: string | null, page: number): Promise<SensorData> {
  const [devices, events, thresholds] = await Promise.all([
    client.get<Device[]>("/api/devices"),
    client.get<Page<AlarmEvent>>("/api/alarm-events?status=AKTIF&size=100"),
    client.get<Threshold[]>("/api/thresholds"),
  ]);
  const latest = new Map<string, Reading>();
  await Promise.all(
    devices.map(async (device) => {
      try {
        latest.set(device.deviceId, await client.get<Reading>(`/api/devices/${encodeURIComponent(device.deviceId)}/latest`));
      } catch (error) {
        if (!(error instanceof ApiError && error.status === 404)) throw error; // okuması olmayan cihaz boş kalır
      }
    }),
  );
  const alarming = new Set(events.items.map((e) => e.deviceId));
  // Seçim yoksa önce alarmı olan sensör açılır
  const chosen =
    devices.find((d) => d.deviceId === selected)?.deviceId ??
    devices.find((d) => alarming.has(d.deviceId))?.deviceId ??
    devices[0]?.deviceId ??
    null;
  const history = chosen
    ? await client.get<Page<Reading>>(
        `/api/devices/${encodeURIComponent(chosen)}/readings?size=${CHART_SIZE}&page=${page}`,
      )
    : null;
  const readings = history?.items ?? [];
  const alarmed = chosen ? await alarmedAmong(client, chosen, readings) : new Set<string>();
  const totalReadings = history?.totalItems ?? 0;
  return { devices, latest, alarming, thresholds, selected: chosen, readings, totalReadings, page, alarmed };
}

const TYPES = Object.keys(SENSOR_NAMES) as SensorType[];

export function sensorsView(data: SensorData, now: number, onSelect: (deviceId: string) => void): HTMLElement {
  if (data.devices.length === 0) return el("p", { class: "empty" }, "Henüz sensör yok.");

  const chip = (label: string, count: number, extra = ""): HTMLElement =>
    el("li", { class: `chip ${extra}`.trim() }, `${label} `, el("strong", {}, String(count)));
  const summary = el(
    "ul",
    { class: "sensor-summary" },
    chip("Toplam sensör", data.devices.length),
    ...TYPES.map((type) => chip(SENSOR_NAMES[type], data.devices.filter((d) => d.sensorType === type).length)),
    chip("Alarm durumunda", data.alarming.size, data.alarming.size > 0 ? "chip-alarm" : ""),
  );

  const rows = data.devices.map((device) => {
    const reading = data.latest.get(device.deviceId);
    const alarm = data.alarming.has(device.deviceId);
    const select = el(
      "button",
      { type: "button", class: "sensor-select", "data-device": device.deviceId },
      device.deviceId,
    );
    select.setAttribute("aria-pressed", String(device.deviceId === data.selected));
    const row = el(
      "tr",
      { class: [alarm ? "row-alarm" : "", device.deviceId === data.selected ? "row-selected" : ""].join(" ").trim() },
      el("td", {}, select),
      el("td", {}, SENSOR_NAMES[device.sensorType]),
      el("td", {}, reading ? formatValue(reading.value, reading.unit) : "—"),
      el(
        "td",
        reading ? { title: formatTime(reading.measuredAt) } : {},
        reading ? formatAgo(reading.measuredAt, now) : "—",
      ),
      el("td", {}, el("span", { class: `badge badge-${alarm ? "aktif" : "temizlendi"}` }, alarm ? "Alarm" : "Normal")),
    );
    row.addEventListener("click", () => onSelect(device.deviceId));
    return row;
  });

  const chosen = data.devices.find((d) => d.deviceId === data.selected);
  return el(
    "div",
    { class: "sensors" },
    summary,
    el(
      "div",
      { class: "sensor-grid" },
      el(
        "div",
        { class: "table-wrap" },
        el(
          "table",
          {},
          el(
            "thead",
            {},
            el("tr", {}, ...["Cihaz", "Tip", "Son değer", "Son veri", "Durum"].map((h) => el("th", { scope: "col" }, h))),
          ),
          el("tbody", {}, ...rows),
        ),
      ),
      el(
        "section",
        { class: "sensor-chart", "aria-label": "Seçili sensörün grafiği" },
        // Sayfa düğmeleri panel tarafından bu satıra taşınır
        el(
          "div",
          { class: "chart-head" },
          el("h2", {}, chosen ? `${chosen.deviceId} · ${SENSOR_NAMES[chosen.sensorType]}` : ""),
        ),
        lineChart(
          data.readings,
          data.thresholds.find((t) => t.sensorType === chosen?.sensorType),
          data.alarmed,
          data.page === 0,
        ),
      ),
    ),
  );
}
