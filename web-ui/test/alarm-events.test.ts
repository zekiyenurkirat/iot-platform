import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { createApp } from "../src/app";
import type { Role } from "../src/api/types";
import { fakeApi, type FakeApi } from "./fake-api";

let root: HTMLElement;
let api: FakeApi;

const query = <T extends HTMLElement>(selector: string): T => root.querySelector<T>(selector)!;
const settle = (ms = 0) => vi.advanceTimersByTimeAsync(ms);
// Başlıktaki zilin her yenilemedeki sorgusu (status=AKTIF&size=100) sayılmaz; burada sekmenin kendi listesi denetlenir
const eventCalls = (): string[] =>
  api.calls.filter((call) => call.includes("/api/alarm-events") && call !== "GET /api/alarm-events?status=AKTIF&size=100");
const rows = (): string[][] =>
  [...root.querySelectorAll("tbody tr")].map((tr) => [...tr.querySelectorAll("td")].map((td) => td.textContent!));

async function login(role: Role = "VIEWER"): Promise<void> {
  api.role = role;
  createApp(root, { baseUrl: "http://api.test", fetchFn: api.fetchFn, intervalMs: 3000, now: () => 1_000_000 });
  query<HTMLInputElement>("#username").value = role.toLowerCase();
  query<HTMLInputElement>("#password").value = "dogru";
  query<HTMLFormElement>("form").requestSubmit();
  await settle();
}

async function openTab(id: string): Promise<void> {
  query<HTMLButtonElement>(`[data-tab="${id}"]`).click();
  await settle();
}

async function choose(selector: string, value: string): Promise<void> {
  const select = query<HTMLSelectElement>(selector);
  select.value = value;
  select.dispatchEvent(new Event("change"));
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

describe("alarm olayları sekmesi", () => {
  it.each(["VIEWER", "ADMIN"] as const)("%s olayları Türkçe durum etiketiyle görür", async (role) => {
    await login(role);
    await openTab("alarm-events");

    const [active, cleared] = rows();
    expect(active.slice(0, 2)).toEqual(["sensor-001", "Sıcaklık"]);
    expect(active.slice(4)).toEqual(["—", "61,5 °C", "79 °C", "5", "AKTİF"]);
    expect(cleared[4]).not.toBe("—");
    expect(cleared[8]).toBe("TEMİZLENDİ");
    expect(root.querySelector(".badge-aktif")!.textContent).toBe("AKTİF");
    expect(root.querySelector(".badge-temizlendi")!.textContent).toBe("TEMİZLENDİ");
  });

  it("yalnızca sekme açıkken sorgulanır: başka sekmelerde yenilemeye girmez", async () => {
    await login();
    for (const tab of ["readings", "alarms", "duplicates", "thresholds"]) {
      await openTab(tab);
      await settle(9000);
    }
    expect(eventCalls()).toEqual([]);

    await openTab("alarm-events");
    await settle(6000);
    expect(eventCalls().length).toBeGreaterThanOrEqual(3); // açılışta ve her 3 saniyede

    await openTab("readings");
    const count = eventCalls().length;
    await settle(30000);
    expect(eventCalls().length).toBe(count);
  });

  it("cihaz ve durum süzgeci istekte gider; durum süzgeci yalnızca bu sekmede görünür", async () => {
    await login();
    const statusFilter = (): HTMLElement => query<HTMLSelectElement>("#status").closest<HTMLElement>(".filter")!;
    expect(statusFilter().hidden).toBe(true);

    await openTab("alarm-events");
    expect(statusFilter().hidden).toBe(false);
    expect(eventCalls()).toContain("GET /api/alarm-events?page=0&size=20");

    await choose("#device", "sensor-001");
    await choose("#status", "AKTIF");

    expect(eventCalls()).toContain("GET /api/alarm-events?page=0&size=20&status=AKTIF&deviceId=sensor-001");
  });
});
