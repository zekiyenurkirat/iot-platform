import { ApiError, type ApiClient } from "../api/client";
import type { AlarmEvent, CauseFilter, Device, EventStatus, Page, Stats } from "../api/types";
import type { Session } from "../auth/session";
import { startPoller } from "../refresh/poller";
import { el } from "../ui/dom";
import { icon } from "../ui/icons";
import { CAUSE_NAMES, EVENT_STATUS_NAMES, ROLE_NAMES, SENSOR_NAMES, formatCount } from "../ui/format";
import { table } from "../ui/table";
import { ACTIVE_EVENTS_PATH, createBell } from "./bell";
import { createCards } from "./cards";
import { sensorsView } from "./sensors";
import { PAGE_SIZE, tabsFor, type Tab, type TabData, type TabQuery } from "./tabs";
import { createThresholdView } from "./thresholds";

/** Cihaz listesi her turda değil, bu kadar turda bir yenilenir. */
const DEVICE_REFRESH_EVERY = 10;

export const MESSAGES = {
  network: "API'ye ulaşılamıyor, yeniden deneniyor",
  database: "Veritabanına ulaşılamıyor, yeniden deneniyor",
  server: "Sunucu hatası, yeniden deneniyor",
  forbidden: "Bu işlem için yetkiniz yok",
  locked: "Çok fazla istek, yeniden deneniyor",
  expired: "Oturum süresi doldu, yeniden giriş yapın",
};

export interface DashboardOptions {
  client: ApiClient;
  session: Session;
  intervalMs: number;
  now: () => number;
  /** reason: giriş ekranında gösterilecek açıklama (kullanıcı kendisi çıktıysa yok). */
  onLogout: (reason?: string) => void;
}

export interface Dashboard {
  destroy(): void;
}

export function renderDashboard(root: HTMLElement, options: DashboardOptions): Dashboard {
  const { client, session, now } = options;
  const tabs = tabsFor(session.role);
  const query: TabQuery = { deviceId: "", page: 0, cause: "TEKRAR_GONDERIM", status: "", sensor: "" };
  let active: Tab = tabs[0];
  let ticks = 0;
  let destroyed = false;

  const lastRefresh = el("span", { class: "last-refresh" }, "yükleniyor…");
  const bell = createBell();
  /** Sensörler bölümünde o an grafiği gösterilen cihaz: sayfa çevirirken seçim kaymasın. */
  let shownSensor = "";
  const logoutButton = el("button", { type: "button", class: "button" }, "Çıkış");
  const banner = el("div", { class: "banner", role: "alert" });
  banner.hidden = true;
  const cards = createCards();
  const thresholds = createThresholdView({
    client,
    role: session.role,
    onSaved: () => poller.now(),
    onUnauthorized: () => options.onLogout(MESSAGES.expired),
  });

  const deviceSelect = el("select", { id: "device" }, el("option", { value: "" }, "Tüm cihazlar"));
  const causeSelect = el(
    "select",
    { id: "cause" },
    ...Object.entries(CAUSE_NAMES).map(([value, name]) => el("option", { value }, name)),
    el("option", { value: "HEPSI" }, "Hepsi"),
  );
  const causeFilter = el("label", { class: "filter" }, "Neden ", causeSelect);
  const statusSelect = el(
    "select",
    { id: "status" },
    el("option", { value: "" }, "Hepsi"),
    ...Object.entries(EVENT_STATUS_NAMES).map(([value, name]) => el("option", { value }, name)),
  );
  const statusFilter = el("label", { class: "filter" }, "Durum ", statusSelect);
  const deviceFilter = el("label", { class: "filter" }, "Cihaz ", deviceSelect);
  const tabButtons = tabs.map((tab) =>
    el("button", { type: "button", role: "tab", class: "menu-item", "data-tab": tab.id }, icon(tab.id), tab.label),
  );
  const note = el("p", { class: "note" });
  const content = el("div", { class: "tab-content" });
  const previous = el("button", { type: "button", class: "button" }, "‹ Önceki");
  const next = el("button", { type: "button", class: "button" }, "Sonraki ›");
  const pageInfo = el("span", { class: "page-info" });
  const pager = el("nav", { class: "pager", "aria-label": "Sayfalar" }, previous, pageInfo, next);

  const panel = el("section", { class: "panel", role: "tabpanel" }, note, content, pager);
  const main = el("main", {}, cards.element, el("div", { class: "filters" }, deviceFilter, causeFilter, statusFilter), panel);
  // Sol menü: sekmelerle aynı düğmeler ve adlar, yalnız dikey dizilir
  const sidebar = el(
    "nav",
    { class: "sidebar", "aria-label": "Bölümler" },
    el("div", { class: "menu", role: "tablist", "aria-orientation": "vertical" }, ...tabButtons),
  );
  root.replaceChildren(
    el(
      "header",
      {},
      el("h1", {}, "IoT İzleme Paneli"),
      el(
        "div",
        { class: "session" },
        el(
          "span",
          { class: "user" },
          session.username,
          el("span", { class: `role role-${session.role.toLowerCase()}` }, ROLE_NAMES[session.role]),
        ),
        bell.element,
        lastRefresh,
        logoutButton,
      ),
    ),
    banner,
    el("div", { class: "layout" }, sidebar, main),
    bell.toast,
  );

  /** Seçili sekmeyi hazırlar; veri gelene kadar eski sekmenin satırları görünmez. */
  function showActiveTab(): void {
    for (const button of tabButtons) {
      button.setAttribute("aria-selected", String(button.dataset.tab === active.id));
    }
    causeFilter.hidden = active.id !== "duplicates";
    statusFilter.hidden = active.id !== "alarm-events";
    // Eşikler sensör tipine aittir; Sensörler bölümünde cihaz tablodan seçilir
    deviceFilter.hidden = active.id === "thresholds" || active.id === "sensors";
    content.dataset.view = active.id; // görünüme özgü stil (uzun metinli tablo satıra sarar)
    note.textContent = active.note ?? "";
    panel.append(pager); // Sensörler bölümünde grafiğin başlığına taşınmıştı
    content.replaceChildren(el("p", { class: "empty" }, "Yükleniyor…"));
    pager.hidden = true;
  }

  function renderData(data: TabData): void {
    if (data.thresholds) {
      // Görünüm yerinde durur: yeniden eklemek yazılmakta olan kutunun odağını kaybettirirdi
      if (content.firstChild !== thresholds.element) content.replaceChildren(thresholds.element);
      thresholds.update(data.thresholds);
      pager.hidden = true;
      return;
    }
    if (data.sensors) {
      // Yenilemede klavye odağı kaybolmasın: aynı düğmeye taşınır
      const focused = document.activeElement as HTMLElement | null;
      const device = focused?.dataset.device;
      shownSensor = data.sensors.selected ?? "";
      const view = sensorsView(data.sensors, now(), selectSensor);
      view.querySelector(".chart-head")?.append(pager);
      content.replaceChildren(view);
      showPager(data);
      if (focused === previous || focused === next) focused.focus();
      else if (device) content.querySelector<HTMLElement>(`[data-device="${device}"]`)?.focus();
      return;
    }
    content.replaceChildren(table(active.headers, data.rows, active.emptyText));
    showPager(data);
  }

  function showPager(data: TabData): void {
    pager.hidden = data.totalItems === null;
    if (data.totalItems === null) return;
    const pages = Math.max(1, Math.ceil(data.totalItems / (data.pageSize ?? PAGE_SIZE)));
    pageInfo.textContent = `Sayfa ${query.page + 1} / ${formatCount(pages)} (toplam ${formatCount(data.totalItems)})`;
    previous.disabled = query.page === 0;
    next.disabled = query.page + 1 >= pages;
  }

  function turnPage(step: number): void {
    query.page += step;
    if (active.id !== "sensors") {
      change();
      return;
    }
    query.sensor = shownSensor; // görünüm yerinde kalır, yalnız yeni sayfa gelince değişir
    previous.disabled = next.disabled = true;
    poller.now();
  }

  function selectSensor(deviceId: string): void {
    if (query.sensor === deviceId) return;
    query.sensor = deviceId;
    query.page = 0;
    poller.now(); // tablo yerinde kalır, yalnız yeni grafik gelince değişir
  }

  function renderDevices(devices: Device[]): void {
    const selected = deviceSelect.value;
    deviceSelect.replaceChildren(
      el("option", { value: "" }, "Tüm cihazlar"),
      ...devices.map((d) => el("option", { value: d.deviceId }, `${d.deviceId} (${SENSOR_NAMES[d.sensorType]})`)),
    );
    deviceSelect.value = selected;
  }

  function showProblem(message: string): void {
    banner.textContent = `⚠ ${message}`;
    banner.hidden = false;
    main.classList.add("stale"); // eski değerler soluk gösterilir
  }

  async function refresh(): Promise<void> {
    if (now() >= session.expiresAt) {
      options.onLogout(MESSAGES.expired);
      return;
    }
    const requested = JSON.stringify([active.id, query]);
    try {
      const [stats, data, devices, alarms] = await Promise.all([
        client.get<Stats>("/api/stats"),
        active.load(client, query),
        ticks % DEVICE_REFRESH_EVERY === 0 ? client.get<Device[]>("/api/devices") : Promise.resolve(null),
        client.get<Page<AlarmEvent>>(ACTIVE_EVENTS_PATH),
      ]);
      if (destroyed) return;
      ticks++;
      cards.update(stats);
      bell.update(alarms);
      if (devices) renderDevices(devices);
      // İstek sürerken sekme ya da filtre değiştiyse eski sonucu yazma
      if (requested === JSON.stringify([active.id, query])) renderData(data);
      banner.hidden = true;
      main.classList.remove("stale");
      lastRefresh.textContent = `son yenileme ${new Date(now()).toLocaleTimeString("tr-TR")}`;
    } catch (error) {
      if (destroyed) return;
      const kind = error instanceof ApiError ? error.kind : "server";
      if (kind === "unauthorized") {
        options.onLogout(MESSAGES.expired);
        return;
      }
      showProblem(MESSAGES[kind]);
    }
  }

  showActiveTab();
  const poller = startPoller(refresh, options.intervalMs);

  function change(): void {
    showActiveTab();
    poller.now();
  }

  tabButtons.forEach((button, i) => {
    button.addEventListener("click", () => {
      if (active !== tabs[i]) thresholds.reset();
      active = tabs[i];
      query.page = 0;
      change();
    });
  });
  deviceSelect.addEventListener("change", () => {
    query.deviceId = deviceSelect.value;
    query.page = 0;
    change();
  });
  causeSelect.addEventListener("change", () => {
    query.cause = causeSelect.value as CauseFilter;
    query.page = 0;
    change();
  });
  statusSelect.addEventListener("change", () => {
    query.status = statusSelect.value as EventStatus | "";
    query.page = 0;
    change();
  });
  previous.addEventListener("click", () => turnPage(-1));
  next.addEventListener("click", () => turnPage(1));
  logoutButton.addEventListener("click", () => options.onLogout());

  return {
    destroy() {
      destroyed = true;
      poller.stop();
      bell.destroy();
    },
  };
}
