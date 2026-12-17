// Üst başlıktaki zil: AKTİF alarm olayı sayısı ve yeni olay başlayınca birkaç saniyelik uyarı. Mevcut uç kullanılır
// (/api/alarm-events?status=AKTIF); panel 3 saniyede bir sorduğu için iki sorgu arasında başlayıp biten olay görünmez.
import type { AlarmEvent, Page } from "../api/types";
import { el } from "../ui/dom";
import { formatCount } from "../ui/format";
import { icon } from "../ui/icons";

export const ACTIVE_EVENTS_PATH = "/api/alarm-events?status=AKTIF&size=100";
export const TOAST_MS = 5000;
/** Uyarıda adı yazılan en çok sensör; fazlası sayı olarak söylenir. */
const NAMED = 3;

export interface Bell {
  element: HTMLElement;
  toast: HTMLElement;
  update(active: Page<AlarmEvent>): void;
  destroy(): void;
}

export function toastText(devices: string[]): string {
  const named = devices.slice(0, NAMED).join(", ");
  const rest = devices.length - NAMED;
  return rest > 0 ? `${named} ve ${rest} sensör daha alarm durumunda` : `${named} alarm durumunda`;
}

export function createBell(): Bell {
  const count = el("span", { class: "bell-count" }, "0");
  const element = el("span", { class: "bell", role: "img", title: "Aktif alarm olayı sayısı" }, icon("alarms"), count);
  element.setAttribute("aria-label", "Aktif alarm olayı: 0");
  const toast = el("div", { class: "toast", role: "status", "aria-live": "polite" });
  toast.hidden = true;

  /** Görülmüş olaylar; ilk yüklemede null: panel açılırken zaten süren olaylar için uyarı çıkmaz. */
  let seen: Set<string> | null = null;
  const shown = new Set<string>();
  let timer: ReturnType<typeof setTimeout> | undefined;

  function announce(devices: string[]): void {
    devices.forEach((device) => shown.add(device)); // uyarı ekrandayken gelenler aynı iletide toplanır
    toast.textContent = toastText([...shown].sort());
    toast.hidden = false;
    clearTimeout(timer);
    timer = setTimeout(() => {
      toast.hidden = true;
      shown.clear();
    }, TOAST_MS);
  }

  return {
    element,
    toast,
    update(active) {
      count.textContent = formatCount(active.totalItems);
      element.classList.toggle("ringing", active.totalItems > 0);
      element.setAttribute("aria-label", `Aktif alarm olayı: ${active.totalItems}`);
      const keys = active.items.map((e) => ({ key: `${e.deviceId}|${e.sensorType}|${e.startedAt}`, device: e.deviceId }));
      if (seen !== null) {
        const fresh = keys.filter((k) => !seen!.has(k.key));
        if (fresh.length > 0) announce([...new Set(fresh.map((k) => k.device))]);
      }
      seen ??= new Set();
      keys.forEach((k) => seen!.add(k.key));
    },
    destroy: () => clearTimeout(timer),
  };
}
