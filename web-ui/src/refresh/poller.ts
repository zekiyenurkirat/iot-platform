export interface Poller {
  /** Beklemeden yenile (sekme ya da filtre değişince). */
  now(): void;
  stop(): void;
}

/**
 * Görevi belirli aralıklarla çalıştırır. Yeni tur, önceki bitmeden başlamaz; sayfa gizliyken durur; görev hata
 * verse de döngü sürer.
 */
export function startPoller(task: () => Promise<void>, intervalMs: number, doc: Document = document): Poller {
  let timer: ReturnType<typeof setTimeout> | undefined;
  let running = false;
  let again = false;
  let stopped = false;

  async function run(): Promise<void> {
    clearTimeout(timer);
    if (stopped || doc.hidden) return;
    if (running) {
      again = true;
      return;
    }
    running = true;
    try {
      await task();
    } catch (error) {
      console.error("Yenileme başarısız", error);
    }
    running = false;
    if (stopped) return;
    if (again) {
      again = false;
      void run();
      return;
    }
    clearTimeout(timer);
    timer = setTimeout(() => void run(), intervalMs);
  }

  const onVisibilityChange = (): void => {
    if (!doc.hidden) void run();
  };
  doc.addEventListener("visibilitychange", onVisibilityChange);
  void run();

  return {
    now: () => void run(),
    stop: () => {
      stopped = true;
      clearTimeout(timer);
      doc.removeEventListener("visibilitychange", onVisibilityChange);
    },
  };
}
