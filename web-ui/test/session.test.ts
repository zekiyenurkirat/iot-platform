import { beforeEach, describe, expect, it } from "vitest";
import { clearSession, loadSession, saveSession, type Session } from "../src/auth/session";

const SESSION: Session = { token: "belirtec", username: "viewer", role: "VIEWER", expiresAt: 1000 };

describe("oturum", () => {
  beforeEach(() => sessionStorage.clear());

  it("süresi dolmadan geri okunur, localStorage kullanılmaz", () => {
    saveSession(SESSION);

    expect(loadSession(999)).toEqual(SESSION);
    expect(localStorage.length).toBe(0);
  });

  it("süresi dolan kayıt silinir", () => {
    saveSession(SESSION);

    expect(loadSession(1000)).toBeNull();
    expect(sessionStorage.length).toBe(0);
  });

  it("bozuk kayıt silinir", () => {
    sessionStorage.setItem("iot.session", "{bozuk");

    expect(loadSession(0)).toBeNull();
    expect(sessionStorage.length).toBe(0);
  });

  it("çıkışta silinir", () => {
    saveSession(SESSION);
    clearSession();

    expect(loadSession(0)).toBeNull();
  });
});
