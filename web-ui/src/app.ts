import { createClient, type FetchFn } from "./api/client";
import { clearSession, loadSession, saveSession, type Session } from "./auth/session";
import { renderDashboard, type Dashboard } from "./views/dashboard";
import { renderLogin } from "./views/login";

export interface AppOptions {
  baseUrl: string;
  fetchFn: FetchFn;
  intervalMs: number;
  now: () => number;
}

/** Giriş ekranı ile panel arasındaki geçiş. Testler sahte istek ve saat verebilsin diye ayrı tutulur. */
export function createApp(root: HTMLElement, options: AppOptions): void {
  let session: Session | null = loadSession(options.now());
  let dashboard: Dashboard | null = null;
  const client = createClient(options.baseUrl, () => session?.token ?? null, options.fetchFn);

  function showDashboard(current: Session): void {
    dashboard = renderDashboard(root, {
      client,
      session: current,
      intervalMs: options.intervalMs,
      now: options.now,
      onLogout: showLogin,
    });
  }

  function showLogin(notice?: string): void {
    dashboard?.destroy();
    dashboard = null;
    session = null;
    clearSession();
    renderLogin(root, {
      client,
      notice,
      onSuccess: (username, response) => {
        session = {
          token: response.token,
          username,
          role: response.role,
          expiresAt: options.now() + response.expiresIn * 1000,
        };
        saveSession(session);
        showDashboard(session);
      },
    });
  }

  if (session) showDashboard(session);
  else showLogin();
}
