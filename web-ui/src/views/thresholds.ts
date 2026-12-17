import { ApiError, type ApiClient, type ErrorKind } from "../api/client";
import type { Role, SensorType, Threshold } from "../api/types";
import { el } from "../ui/dom";
import { SENSOR_NAMES, SENSOR_UNITS, formatLimit, formatTime } from "../ui/format";

/**
 * Eşik tablosu. İZLEYİCİ yalnızca okur; YÖNETİCİ alt ve üst sınırı değiştirip kaydeder. Buradaki gizleme yalnızca
 * kullanım kolaylığıdır: yetkiyi sunucu denetler (izleyicinin PUT isteğine 403 döner).
 *
 * Panel 3 saniyede bir yenilendiği için satırlar bir kez kurulur ve yerinde güncellenir; kullanıcının değiştirip
 * henüz kaydetmediği kutuların üzerine yazılmaz.
 */
export interface ThresholdView {
  element: HTMLElement;
  update(thresholds: Threshold[]): void;
  /** Sekme yeniden açılırken: yazılıp kaydedilmemiş değerler ve ileti silinir. */
  reset(): void;
}

export interface ThresholdViewOptions {
  client: ApiClient;
  role: Role;
  /** Kayıttan sonra panelin hemen yenilenmesi için. */
  onSaved(): void;
  onUnauthorized(): void;
}

export const THRESHOLD_MESSAGES = {
  number: "Alt ve üst eşik sayı olmalı, en fazla iki ondalık basamakla (ör. 10 ya da 10,5).",
  order: "Alt eşik üst eşikten küçük olmalı.",
  unchanged: "Değişiklik yok.",
  invalid: "Sunucu değeri reddetti (400): alt eşik, üst eşikten küçük bir sayı olmalı.",
};

const SAVE_ERRORS: Record<Exclude<ErrorKind, "unauthorized">, string> = {
  forbidden: "Bu işlem için yetkiniz yok (403). Eşikleri yalnızca yönetici değiştirebilir.",
  database: "Veritabanına ulaşılamıyor; değişiklik kaydedilmedi.",
  network: "API'ye ulaşılamadı. Kaydedilip kaydedilmediğini tablo yenilenince kontrol edin.",
  server: "Sunucu hatası. Kaydedilip kaydedilmediğini tablo yenilenince kontrol edin.",
  locked: "Çok fazla istek; biraz sonra yeniden deneyin.",
};

/** İki ondalığa kadar; virgül ya da nokta. "1.000" gibi binlik yazım yanlışlıkla 1 sayılmasın diye kabul edilmez. */
const NUMBER = /^-?\d+([.,]\d{1,2})?$/;

/** Bir sonraki ekran çizimini bekler: confirm penceresi açıkken tarayıcı ekranı yeniden çizmez. */
const painted = (): Promise<void> => new Promise((resolve) => requestAnimationFrame(() => setTimeout(resolve)));

interface Row {
  element: HTMLTableRowElement;
  server: Threshold;
  update(next: Threshold): void;
}

export function createThresholdView(options: ThresholdViewOptions): ThresholdView {
  const admin = options.role === "ADMIN";
  const rows = new Map<SensorType, Row>();
  const body = el("tbody", {});
  const status = el("p", { class: "threshold-status", role: "status" });
  const headers = ["Tür", "Birim", "Alt eşik", "Üst eşik", "Son güncellenme", ...(admin ? ["İşlem"] : [])];
  const element = el(
    "div",
    { class: "thresholds" },
    el(
      "p",
      { class: admin ? "note" : "notice" },
      admin
        ? "Yeni eşik, bundan sonra işlenen okumalara uygulanır; eski alarmlar değişmez."
        : "Bu bölümü yalnızca görüntüleyebilirsiniz; eşikleri yönetici değiştirir.",
    ),
    status,
    el(
      "div",
      { class: "table-wrap" },
      el(
        "table",
        {},
        el("thead", {}, el("tr", {}, ...headers.map((header) => el("th", { scope: "col" }, header)))),
        body,
      ),
    ),
  );

  function show(message: string, failed: boolean): void {
    status.textContent = message;
    status.classList.toggle("form-error", failed);
  }

  /** Değiştirilmemiş kutu sunucudaki değeri aynen taşır; yalnızca değiştirilen metin ayrıştırılır. */
  function read(input: HTMLInputElement, current: number): number | null {
    const text = input.value.trim();
    if (text === formatLimit(current)) return current;
    return NUMBER.test(text) ? Number(text.replace(",", ".")) : null;
  }

  async function save(row: Row, min: HTMLInputElement, max: HTMLInputElement, button: HTMLButtonElement): Promise<void> {
    const { sensorType, minValue, maxValue } = row.server;
    const newMin = read(min, minValue);
    const newMax = read(max, maxValue);
    if (newMin === null || newMax === null) return show(THRESHOLD_MESSAGES.number, true);
    if (newMin >= newMax) return show(THRESHOLD_MESSAGES.order, true);
    if (newMin === minValue && newMax === maxValue) return show(THRESHOLD_MESSAGES.unchanged, false);
    const range = (a: number, b: number): string => `${formatLimit(a)}–${formatLimit(b)}`;
    const question = `${sensorType} ${range(minValue, maxValue)} → ${range(newMin, newMax)} olarak değiştirilsin mi?`;
    // Doğrulama geçti: önceki uyarı onay penceresinin arkasında kalmasın
    show("", false);
    await painted();
    if (!window.confirm(question)) return show("Kaydedilmedi.", false);

    button.disabled = true;
    show("Kaydediliyor…", false);
    try {
      const saved = await options.client.put<Threshold>(`/api/thresholds/${sensorType}`, {
        minValue: newMin,
        maxValue: newMax,
      });
      // Kaydedilen değer artık sunucudakidir: kutular da ona eşitlenir
      min.value = formatLimit(saved.minValue);
      max.value = formatLimit(saved.maxValue);
      row.update(saved);
      show(`${SENSOR_NAMES[sensorType]} eşiği kaydedildi: ${range(saved.minValue, saved.maxValue)}`, false);
      options.onSaved();
    } catch (error) {
      const kind = error instanceof ApiError ? error.kind : "server";
      if (kind === "unauthorized") return options.onUnauthorized();
      const invalid = error instanceof ApiError && error.status === 400;
      show(invalid ? THRESHOLD_MESSAGES.invalid : SAVE_ERRORS[kind], true);
    } finally {
      button.disabled = false;
    }
  }

  function createRow(initial: Threshold): Row {
    const name = SENSOR_NAMES[initial.sensorType];
    const updated = el("td", {}, formatTime(initial.updatedAt));
    const input = (value: number, label: string): HTMLInputElement => {
      const field = el("input", {
        type: "text",
        inputmode: "decimal",
        class: "threshold-input",
        "aria-label": `${name} ${label}`,
      });
      field.value = formatLimit(value);
      return field;
    };
    const min = admin ? input(initial.minValue, "alt eşik") : null;
    const max = admin ? input(initial.maxValue, "üst eşik") : null;
    const minCell = el("td", {}, min ?? formatLimit(initial.minValue));
    const maxCell = el("td", {}, max ?? formatLimit(initial.maxValue));
    const tr = el(
      "tr",
      { "data-type": initial.sensorType },
      el("td", {}, name),
      el("td", {}, SENSOR_UNITS[initial.sensorType]),
      minCell,
      maxCell,
      updated,
    );

    const row: Row = {
      element: tr,
      server: initial,
      update(next) {
        // Kayıttan önce yola çıkmış bir yanıt, yeni değerin üzerine eskisini yazmasın
        if (Date.parse(next.updatedAt) < Date.parse(row.server.updatedAt)) return;
        for (const [field, cell, before, after] of [
          [min, minCell, row.server.minValue, next.minValue],
          [max, maxCell, row.server.maxValue, next.maxValue],
        ] as const) {
          if (!field) cell.textContent = formatLimit(after);
          else if (field.value === formatLimit(before)) field.value = formatLimit(after);
        }
        updated.textContent = formatTime(next.updatedAt);
        row.server = next;
      },
    };

    if (min && max) {
      const button = el("button", { type: "button", class: "button primary" }, "Kaydet");
      button.addEventListener("click", () => void save(row, min, max, button));
      tr.append(el("td", {}, button));
    }
    return row;
  }

  return {
    element,
    update(thresholds) {
      for (const threshold of thresholds) {
        const existing = rows.get(threshold.sensorType);
        if (existing) {
          existing.update(threshold);
        } else {
          const row = createRow(threshold);
          rows.set(threshold.sensorType, row);
          body.append(row.element);
        }
      }
    },
    reset() {
      rows.clear();
      body.replaceChildren();
      show("", false);
    },
  };
}
