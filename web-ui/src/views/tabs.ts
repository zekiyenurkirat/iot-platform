import type { ApiClient } from "../api/client";
import type {
  Alarm,
  AlarmEvent,
  CauseFilter,
  Duplicate,
  EventStatus,
  Page,
  Reading,
  Rejected,
  Role,
  Threshold,
} from "../api/types";
import { el } from "../ui/dom";
import {
  CAUSE_NAMES,
  EVENT_STATUS_NAMES,
  SENSOR_NAMES,
  formatAlarmMessage,
  formatCount,
  formatTime,
  formatValue,
} from "../ui/format";
import type { Cell } from "../ui/table";
import { CHART_SIZE, loadSensors, type SensorData } from "./sensors";

export const PAGE_SIZE = 20;
/** /api/readings en çok bu kadar kayıt verir ve sayfa parametresi yoktur; sayfalama bu pencerede tarayıcıda yapılır. */
export const LAST_LIMIT = 200;

export interface TabQuery {
  deviceId: string;
  page: number;
  cause: CauseFilter;
  /** Yalnızca alarm olaylarında; boş: hepsi. */
  status: EventStatus | "";
  /** Yalnızca Sensörler bölümünde: grafiği gösterilen cihaz (boşsa kendiliğinden seçilir). */
  sensor: string;
}

export interface TabData {
  rows: Cell[][];
  /** Sayfalı listelerde toplam kayıt; sayfasız listede null. */
  totalItems: number | null;
  /** Sayfa başına kayıt; verilmezse PAGE_SIZE. */
  pageSize?: number;
  /** Yalnızca eşik sekmesinde: satırlar tabloya değil, düzenlenebilir eşik görünümüne gider. */
  thresholds?: Threshold[];
  /** Yalnızca Sensörler bölümünde: tablo ve grafik birlikte çizilir. */
  sensors?: SensorData;
}

export interface Tab {
  id: "readings" | "sensors" | "alarms" | "alarm-events" | "duplicates" | "rejected" | "thresholds";
  label: string;
  headers: string[];
  emptyText: string;
  note?: string;
  load(client: ApiClient, query: TabQuery): Promise<TabData>;
}

function parameters(query: TabQuery, extra: Record<string, string>): string {
  const params = new URLSearchParams(extra);
  if (query.deviceId) params.set("deviceId", query.deviceId);
  return params.toString();
}

const paged = (query: TabQuery): Record<string, string> => ({ page: String(query.page), size: String(PAGE_SIZE) });

const READINGS: Tab = {
  id: "readings",
  label: "Son kaydedilen okumalar",
  headers: ["Kaydedilme", "Ölçüm", "Cihaz", "Tip", "Değer"],
  emptyText: "Henüz okuma yok.",
  note: `Veritabanına en son kaydedilen ${LAST_LIMIT} okuma (API'nin üst sınırı), sayfa başına ${PAGE_SIZE}.`,
  async load(client, query) {
    const readings = await client.get<Reading[]>(`/api/readings?${parameters(query, { limit: String(LAST_LIMIT) })}`);
    const first = query.page * PAGE_SIZE;
    return {
      totalItems: readings.length,
      rows: readings.slice(first, first + PAGE_SIZE).map((r) => [
        formatTime(r.receivedAt),
        formatTime(r.measuredAt),
        r.deviceId,
        SENSOR_NAMES[r.sensorType],
        formatValue(r.value, r.unit),
      ]),
    };
  },
};

const SENSORS: Tab = {
  id: "sensors",
  label: "Sensörler",
  headers: [],
  emptyText: "",
  note:
    "Alarm: cihazda AKTİF alarm olayı var. Bir satıra tıklayınca grafiği açılır. " +
    "Kırmızı nokta: alarm üretmiş ölçüm (ölçüm işlendiği andaki eşikle).",
  async load(client, query) {
    const sensors = await loadSensors(client, query.sensor || null, query.page);
    return { rows: [], totalItems: sensors.totalReadings, pageSize: CHART_SIZE, sensors };
  },
};

const ALARMS: Tab = {
  id: "alarms",
  label: "Alarmlar",
  headers: ["Zaman", "Cihaz", "Tip", "Değer", "Açıklama"],
  emptyText: "Alarm yok.",
  async load(client, query) {
    const page = await client.get<Page<Alarm>>(`/api/alarms?${parameters(query, paged(query))}`);
    return {
      totalItems: page.totalItems,
      rows: page.items.map((a) => [
        formatTime(a.createdAt),
        a.deviceId,
        SENSOR_NAMES[a.sensorType],
        formatValue(a.value, a.unit),
        formatAlarmMessage(a.message),
      ]),
    };
  },
};

/** Tarih ve saat iki satıra bölünmesin. */
const time = (iso: string): HTMLElement => el("span", { class: "nowrap" }, formatTime(iso));

const ALARM_EVENTS: Tab = {
  id: "alarm-events",
  label: "Alarm olayları",
  headers: ["Cihaz", "Tip", "Başlangıç", "Son görülme", "Bitiş", "En düşük", "En yüksek", "Ölçüm sayısı", "Durum"],
  emptyText: "Bu süzgeçlerle alarm olayı yok.",
  note:
    "Art arda gelen eşik dışı okumalar tek olaydır. AKTİF: sonrasında eşik içi okuma gelmedi. " +
    "Yalnızca en son 5.000 alarm kaydından hesaplanır.",
  async load(client, query) {
    const extra = query.status ? { ...paged(query), status: query.status } : paged(query);
    const page = await client.get<Page<AlarmEvent>>(`/api/alarm-events?${parameters(query, extra)}`);
    return {
      totalItems: page.totalItems,
      rows: page.items.map((e) => [
        e.deviceId,
        SENSOR_NAMES[e.sensorType],
        time(e.startedAt),
        time(e.lastSeenAt),
        e.endedAt === null ? "—" : time(e.endedAt),
        formatValue(e.minValue, e.unit),
        formatValue(e.maxValue, e.unit),
        formatCount(e.readingCount),
        el("span", { class: `badge badge-${e.status.toLowerCase()}` }, EVENT_STATUS_NAMES[e.status]),
      ]),
    };
  },
};

const DUPLICATES: Tab = {
  id: "duplicates",
  label: "Engellenen mükerrerler",
  headers: ["Yakalanma", "Cihaz", "Asıl kaydın değeri", "Neden", "Kafka bölüm / offset", "Olay kimliği"],
  emptyText: "Bu nedenle engellenen mükerrer yok.",
  note: "Bu mesajların hiçbiri ikinci bir okuma satırı oluşturmadı.",
  async load(client, query) {
    const page = await client.get<Page<Duplicate>>(
      `/api/duplicates?${parameters(query, { ...paged(query), cause: query.cause })}`,
    );
    return {
      totalItems: page.totalItems,
      rows: page.items.map((d) => [
        formatTime(d.detectedAt),
        d.deviceId,
        formatValue(d.value, d.unit),
        CAUSE_NAMES[d.cause],
        `${d.partition} / ${d.offset}`,
        el("span", { class: "mono", title: d.eventId }, `${d.eventId.slice(0, 8)}…`),
      ]),
    };
  },
};

const REJECTED: Tab = {
  id: "rejected",
  label: "Reddedilenler",
  headers: ["Zaman", "Konu / bölüm / offset", "Neden", "Mesaj gövdesi"],
  emptyText: "İşleme servisinin reddettiği mesaj yok.",
  note:
    "Yalnızca işleme servisinin reddettikleri. Veri alım servisinin reddettiği geçersiz mesajlar burada yoktur. " +
    "Cihaz filtresi bu listeye uygulanmaz.",
  async load(client, query) {
    const page = await client.get<Page<Rejected>>(`/api/rejected-messages?${new URLSearchParams(paged(query))}`);
    return {
      totalItems: page.totalItems,
      rows: page.items.map((m) => [
        formatTime(m.createdAt),
        `${m.topic} / ${m.partition} / ${m.offset}`,
        m.reason,
        el("code", { class: "payload" }, m.payload),
      ]),
    };
  },
};

const THRESHOLDS: Tab = {
  id: "thresholds",
  label: "Eşikler",
  headers: [],
  emptyText: "",
  async load(client) {
    return { rows: [], totalItems: null, thresholds: await client.get<Threshold[]>("/api/thresholds") };
  },
};

/** Reddedilenler yalnızca yöneticiye gösterilir; asıl engel API'dedir (403). */
export function tabsFor(role: Role): Tab[] {
  return role === "ADMIN"
    ? [READINGS, SENSORS, ALARMS, ALARM_EVENTS, DUPLICATES, REJECTED, THRESHOLDS]
    : [READINGS, SENSORS, ALARMS, ALARM_EVENTS, DUPLICATES, THRESHOLDS];
}
