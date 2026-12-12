import type { ApiClient } from "../api/client";
import type { Alarm, CauseFilter, Duplicate, Page, Reading, Rejected, Role, Threshold } from "../api/types";
import { el } from "../ui/dom";
import { CAUSE_NAMES, SENSOR_NAMES, formatAlarmMessage, formatTime, formatValue } from "../ui/format";
import type { Cell } from "../ui/table";

export const PAGE_SIZE = 20;

export interface TabQuery {
  deviceId: string;
  page: number;
  cause: CauseFilter;
}

export interface TabData {
  rows: Cell[][];
  /** Sayfalı listelerde toplam kayıt; sayfasız listede null. */
  totalItems: number | null;
  /** Yalnızca eşik sekmesinde: satırlar tabloya değil, düzenlenebilir eşik görünümüne gider. */
  thresholds?: Threshold[];
}

export interface Tab {
  id: "readings" | "alarms" | "duplicates" | "rejected" | "thresholds";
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
  note: `Veritabanına en son kaydedilen ${PAGE_SIZE} okuma.`,
  async load(client, query) {
    const readings = await client.get<Reading[]>(`/api/readings?${parameters(query, { limit: String(PAGE_SIZE) })}`);
    return {
      totalItems: null,
      rows: readings.map((r) => [
        formatTime(r.receivedAt),
        formatTime(r.measuredAt),
        r.deviceId,
        SENSOR_NAMES[r.sensorType],
        formatValue(r.value, r.unit),
      ]),
    };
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
    ? [READINGS, ALARMS, DUPLICATES, REJECTED, THRESHOLDS]
    : [READINGS, ALARMS, DUPLICATES, THRESHOLDS];
}
