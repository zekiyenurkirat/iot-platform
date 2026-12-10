import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { startPoller } from "../src/refresh/poller";

describe("otomatik yenileme", () => {
  beforeEach(() => vi.useFakeTimers());
  afterEach(() => {
    vi.useRealTimers();
    vi.restoreAllMocks();
  });

  it("aralıkla yineler ve durdurulunca durur", async () => {
    const task = vi.fn(async () => {});
    const poller = startPoller(task, 3000);

    await vi.advanceTimersByTimeAsync(6000);
    expect(task).toHaveBeenCalledTimes(3);

    poller.stop();
    await vi.advanceTimersByTimeAsync(9000);
    expect(task).toHaveBeenCalledTimes(3);
  });

  it("görev sürerken yenisini başlatmaz; istenirse bitince hemen bir kez daha çalışır", async () => {
    let release: () => void = () => {};
    const task = vi.fn(() => new Promise<void>((resolve) => (release = resolve)));
    const poller = startPoller(task, 3000);

    await vi.advanceTimersByTimeAsync(10000);
    poller.now();
    poller.now();
    expect(task).toHaveBeenCalledTimes(1);

    release();
    await vi.advanceTimersByTimeAsync(0);
    expect(task).toHaveBeenCalledTimes(2);
    poller.stop();
  });

  it("görev hata verse de döngü sürer", async () => {
    vi.spyOn(console, "error").mockImplementation(() => {});
    const task = vi.fn(async () => {
      throw new Error("beklenmeyen");
    });
    const poller = startPoller(task, 3000);

    await vi.advanceTimersByTimeAsync(6000);

    expect(task).toHaveBeenCalledTimes(3);
    poller.stop();
  });

  it("sayfa gizliyken istek yapmaz, görünür olunca hemen yeniler", async () => {
    const hidden = vi.spyOn(document, "hidden", "get").mockReturnValue(true);
    const task = vi.fn(async () => {});
    const poller = startPoller(task, 3000);

    await vi.advanceTimersByTimeAsync(9000);
    expect(task).not.toHaveBeenCalled();

    hidden.mockReturnValue(false);
    document.dispatchEvent(new Event("visibilitychange"));
    await vi.advanceTimersByTimeAsync(0);
    expect(task).toHaveBeenCalledTimes(1);
    poller.stop();
  });
});
