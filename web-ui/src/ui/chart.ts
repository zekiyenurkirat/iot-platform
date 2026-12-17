// Seçili sensörün çizgi grafiği: kütüphanesiz SVG. Stil, sınıflar üzerinden styles.css'tedir (CSP satır içi stile
// izin vermez). Yatay eksen zaman ölçekli DEĞİLDİR: okumalar eşit aralıkla, eskiden yeniye dizilir; demo verisinde
// günlerce boşluk olabildiği için zaman ölçeği çizgiyi tek noktaya sıkıştırırdı.
import type { Reading, Threshold } from "../api/types";
import { el } from "./dom";
import { formatLimit, formatTime, formatValue } from "./format";

const NS = "http://www.w3.org/2000/svg";
const WIDTH = 560;
const HEIGHT = 300;
/** top: en üstteki eşiğin etiketi çizginin üstüne sığsın. left en azdır; uzun sayılarda genişler. */
const PLOT = { left: 52, right: 12, top: 24, bottom: 30 };
/** 14 px yazının kutusu: taban çizgisinin 15 birim üstü, 4 birim altı. */
const LABEL = { ascent: 15, descent: 4, gap: 2 };
/** Yakın iki etiket yan yana dizilirken ikincisinin kayma miktarı. */
const LABEL_SHIFT = 200;

function svg<K extends keyof SVGElementTagNameMap>(
  tag: K,
  attributes: Record<string, string | number>,
  ...children: (Node | string)[]
): SVGElementTagNameMap[K] {
  const element = document.createElementNS(NS, tag);
  for (const [name, value] of Object.entries(attributes)) element.setAttribute(name, String(value));
  element.append(...children);
  return element;
}

/** Eksen için yuvarlak adımlar: 1, 2 ya da 5'in on katları; yaklaşık dört aralık. */
export function ticks(low: number, high: number): number[] {
  const raw = (high - low) / 4;
  const power = 10 ** Math.floor(Math.log10(raw));
  const step = [1, 2, 5, 10].map((m) => m * power).find((s) => s >= raw)!;
  const result: number[] = [];
  for (let value = Math.floor(low / step) * step; value < high + step; value += step) {
    result.push(Number(value.toFixed(10)));
  }
  return result;
}

/**
 * @param newestFirst API'nin verdiği sıra (ölçüm zamanına göre yeniden eskiye)
 * @param threshold güncel eşik: yalnız çizgileri belirler
 * @param alarmed alarm üretmiş okumaların olay kimlikleri: kırmızı noktalar ve "Eşik dışı" sayısı
 * @param newest en yeni sayfa mı (eski sayfalarda "son" denmez)
 */
export function lineChart(
  newestFirst: Reading[],
  threshold: Threshold | undefined,
  alarmed: ReadonlySet<string>,
  newest = true,
): HTMLElement {
  if (newestFirst.length === 0) return el("p", { class: "empty" }, "Bu sensörde okuma yok.");
  const readings = [...newestFirst].reverse();
  const values = readings.map((r) => r.value);
  const limits = threshold ? [threshold.minValue, threshold.maxValue] : [];
  let low = Math.min(...values, ...limits);
  let high = Math.max(...values, ...limits);
  if (low === high) {
    low -= 1;
    high += 1;
  }
  const marks = ticks(low, high);
  const [bottom, top] = [marks[0], marks[marks.length - 1]];
  const left = Math.max(PLOT.left, ...marks.map((mark) => formatLimit(mark).length * 8.5 + 12));
  const plotWidth = WIDTH - left - PLOT.right;
  const plotHeight = HEIGHT - PLOT.top - PLOT.bottom;
  const plotBottom = PLOT.top + plotHeight;
  const x = (i: number): number =>
    left + (readings.length === 1 ? plotWidth / 2 : (i / (readings.length - 1)) * plotWidth);
  const y = (value: number): number => PLOT.top + ((top - value) / (top - bottom)) * plotHeight;

  const last = readings[readings.length - 1];
  const outside = readings.filter((r) => alarmed.has(r.eventId)).length;
  const summary =
    `${newest ? `Son ${readings.length} okuma` : `${readings.length} eski okuma`}, ` +
    `${formatTime(readings[0].measuredAt)} – ${formatTime(last.measuredAt)}. Eşik dışı: ${outside}.`;
  const describe = (r: Reading): string =>
    `${formatTime(r.measuredAt)} · ${formatValue(r.value, r.unit)}${alarmed.has(r.eventId) ? " · eşik dışı" : ""}`;
  const resting = `${newest ? "Son değer" : "Bu sayfadaki son"}: ${describe(last)}`;
  const readout = el("p", { class: "chart-readout" }, resting);

  const grid = marks.flatMap((value) => [
    svg("line", { class: "chart-grid", x1: left, x2: WIDTH - PLOT.right, y1: y(value), y2: y(value) }),
    svg("text", { class: "chart-tick", x: left - 6, y: y(value) + 4, "text-anchor": "end" }, formatLimit(value)),
  ]);
  const limitLines = (threshold ? [threshold.maxValue, threshold.minValue] : []).map((value) =>
    svg("line", { class: "chart-limit", x1: left, x2: WIDTH - PLOT.right, y1: y(value), y2: y(value) }),
  );
  // Etiketler veri çizgisinden sonra çizilir ve hep çizim alanının içinde kalır: eksen yazılarına binmez
  const limitLabels: SVGTextElement[] = [];
  if (threshold) {
    const label = (name: string, value: number, labelX: number, labelY: number): SVGTextElement =>
      svg("text", { class: "chart-limit-label", x: labelX, y: labelY }, `${name} ${formatValue(value, last.unit)}`);
    const above = (value: number): number => y(value) - LABEL.descent - LABEL.gap;
    const below = (value: number): number => y(value) + LABEL.ascent + 1;
    const upperY = above(threshold.maxValue);
    // Alt eşiğin etiketi çizginin altına yazılır; altta yer yoksa üstüne alınır
    const fitsBelow = below(threshold.minValue) + LABEL.descent <= plotBottom;
    const lowerY = fitsBelow ? below(threshold.minValue) : above(threshold.minValue);
    const tooClose = Math.abs(lowerY - upperY) < LABEL.ascent + LABEL.descent + LABEL.gap;
    limitLabels.push(
      label("Üst eşik", threshold.maxValue, left + 4, upperY),
      label("Alt eşik", threshold.minValue, left + 4 + (tooClose ? LABEL_SHIFT : 0), lowerY),
    );
  }
  // Nokta yalnız eşik dışı ölçümlerde ve son ölçümde: her noktayı işaretlemek çizgiyi boğar
  const points = readings.flatMap((r, i) => {
    const out = alarmed.has(r.eventId);
    if (!out && i !== readings.length - 1) return [];
    return [svg("circle", { class: out ? "chart-point out" : "chart-point", cx: x(i), cy: y(r.value), r: 4 })];
  });
  const cursor = svg("line", { class: "chart-cursor", y1: PLOT.top, y2: HEIGHT - PLOT.bottom, x1: 0, x2: 0 });
  cursor.setAttribute("visibility", "hidden");

  const chart = svg(
    "svg",
    { class: "chart", viewBox: `0 0 ${WIDTH} ${HEIGHT}`, role: "img", "aria-label": summary },
    ...grid,
    ...limitLines,
    svg("polyline", { class: "chart-line", points: readings.map((r, i) => `${x(i)},${y(r.value)}`).join(" ") }),
    ...points,
    ...limitLabels,
    cursor,
    svg("text", { class: "chart-tick", x: left, y: HEIGHT - 10 }, formatTime(readings[0].measuredAt)),
    svg(
      "text",
      { class: "chart-tick", x: WIDTH - PLOT.right, y: HEIGHT - 10, "text-anchor": "end" },
      formatTime(last.measuredAt),
    ),
  );

  // Üzerine gelince en yakın okuma yazılır; imleç bir noktayı tam tutturmak zorunda değil
  chart.addEventListener("pointermove", (event) => {
    const box = chart.getBoundingClientRect();
    if (box.width === 0) return;
    const position = ((event.clientX - box.left) / box.width) * WIDTH;
    const ratio = (position - left) / plotWidth;
    const i = Math.min(readings.length - 1, Math.max(0, Math.round(ratio * (readings.length - 1))));
    cursor.setAttribute("x1", String(x(i)));
    cursor.setAttribute("x2", String(x(i)));
    cursor.setAttribute("visibility", "visible");
    readout.textContent = describe(readings[i]);
  });
  chart.addEventListener("pointerleave", () => {
    cursor.setAttribute("visibility", "hidden");
    readout.textContent = resting;
  });

  return el(
    "figure",
    { class: "chart-box" },
    readout,
    chart,
    el("figcaption", { class: "note" }, summary),
  );
}
