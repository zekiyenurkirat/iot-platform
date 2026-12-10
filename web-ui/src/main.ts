import { createApp } from "./app";
import "./styles.css";

createApp(document.getElementById("app")!, {
  // Başka bir adres için: VITE_API_URL ortam değişkeni (derleme ya da geliştirme sırasında)
  baseUrl: import.meta.env.VITE_API_URL ?? "https://127.0.0.1:8443",
  fetchFn: (url, init) => fetch(url, init),
  intervalMs: 3000,
  now: Date.now,
});
