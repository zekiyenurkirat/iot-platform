import type { Role } from "../api/types";

export interface Session {
  token: string;
  username: string;
  role: Role;
  /** Belirtecin sona erdiği an (epoch ms). */
  expiresAt: number;
}

// sessionStorage: sayfa yenilenince giriş korunur, sekme kapanınca silinir (ADR-0010).
const KEY = "iot.session";

export function saveSession(session: Session): void {
  sessionStorage.setItem(KEY, JSON.stringify(session));
}

export function clearSession(): void {
  sessionStorage.removeItem(KEY);
}

/** Geçerli oturumu döndürür; süresi dolmuş ya da bozuk kayıt silinir. */
export function loadSession(now: number): Session | null {
  const raw = sessionStorage.getItem(KEY);
  if (raw === null) return null;
  try {
    const session = JSON.parse(raw) as Session;
    if (typeof session.token === "string" && now < session.expiresAt) return session;
  } catch {
    // bozuk kayıt: aşağıda silinir
  }
  clearSession();
  return null;
}
