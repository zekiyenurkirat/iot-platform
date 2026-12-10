import { describe, expect, it } from "vitest";
import { createClient } from "../src/api/client";
import { fakeApi } from "./fake-api";

describe("API istemcisi", () => {
  it("belirteci Authorization başlığında gönderir, belirteç yoksa göndermez", async () => {
    const api = fakeApi();
    let token: string | null = "belirtec";
    const client = createClient("http://api.test", () => token, api.fetchFn);

    await client.get("/api/stats");
    expect(api.lastHeaders).toEqual({ Authorization: "Bearer belirtec" });

    token = null;
    await client.get("/api/stats");
    expect(api.lastHeaders).toEqual({});
  });

  it.each([
    ["network", "network"],
    ["database", "database"],
    ["unauthorized", "unauthorized"],
    ["server", "server"],
  ] as const)("%s durumunu %s hatasına çevirir", async (mode, kind) => {
    const api = fakeApi();
    api.mode = mode;
    const client = createClient("http://api.test", () => "belirtec", api.fetchFn);

    await expect(client.get("/api/stats")).rejects.toMatchObject({ kind });
  });

  it("403 yanıtını yetki hatasına çevirir", async () => {
    const client = createClient("http://api.test", () => "b", async () => new Response("{}", { status: 403 }));

    await expect(client.get("/api/rejected-messages")).rejects.toMatchObject({ kind: "forbidden" });
  });

  it("her isteğe zaman sınırı koyar (yanıt gelmezse ekran donmasın)", async () => {
    let signal: AbortSignal | null | undefined;
    const client = createClient("http://api.test", () => null, async (_url, init) => {
      signal = init.signal;
      return new Response("{}");
    });

    await client.get("/api/stats");

    expect(signal).toBeInstanceOf(AbortSignal);
  });
});
