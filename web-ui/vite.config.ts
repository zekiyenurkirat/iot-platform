import { defineConfig } from "vitest/config";

// API yalnızca http://localhost:5173 kaynağına CORS izni verir; port sabittir.
export default defineConfig({
  server: { host: "localhost", port: 5173, strictPort: true },
  preview: {
    host: "localhost",
    port: 5173,
    strictPort: true,
    headers: {
      // Demo modunda: yalnızca kendi betikleri; bağlantı yalnızca bu bilgisayardaki API'ye
      "Content-Security-Policy":
        "default-src 'self'; connect-src 'self' https://127.0.0.1:*; object-src 'none'; base-uri 'none'; " +
        "form-action 'self'; frame-ancestors 'none'",
    },
  },
  test: { environment: "jsdom" },
});
