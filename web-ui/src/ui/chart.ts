// Seçili sensörün çizgi grafiği: kütüphanesiz SVG. Stil, sınıflar üzerinden styles.css'tedir (CSP satır içi stile
// izin vermez). Yatay eksen zaman ölçekli DEĞİLDİR: okumalar eşit aralıkla, eskiden yeniye dizilir; demo verisinde
// günlerce boşluk olabildiği için zaman ölçeği çizgiyi tek noktaya sıkıştırırdı.
import type { Reading, Threshold } from "../api/types";
import { el } from "./dom";
import { formatLimit, formatTime, formatValue } from "./format";

const NS = "http://www.w3.org/2000/svg";
const WIDTH = 560;
const HEIGHT = 300;
const PLOT = { left: 52, right: 12, top: 18, bottom: 30 };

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

export const isOutside = (value: number, threshold: Threshold | undefined): boolean =>
  threshold !== undefined && (value < threshold.minValue || value > threshold.maxValue);

/** @param newestFirst API'nin verdiği sıra (ölçüm zamanına göre yeniden eskiye). */
export function lineChart(newestFirst: Reading[], threshold: Threshold | undefined): HTMLElement {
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
  const plotWidth = WIDTH - PLOT.left - PLOT.right;
  const plotHeight = HEIGHT - PLOT.top - PLOT.bottom;
  const x = (i: number): number =>
    PLOT.left + (readings.length === 1 ? plotWidth / 2 : (i / (readings.length - 1)) * plotWidth);
  const y = (value: number): number => PLOT.top + ((top - value) / (top - bottom)) * plotHeight;

  const last = readings[readings.length - 1];
  const outside = values.filter((v) => isOutside(v, threshold)).length;
  const summary =
    `Son ${readings.length} okuma, ${formatTime(readings[0].measuredAt)} – ${formatTime(last.measuredAt)}. ` +
    (threshold ? `Eşik dışı: ${outside}.` : "Bu sensör tipi için eşik yok.");
  const describe = (r: Reading): string =>
    `${formatTime(r.measuredAt)} · ${formatValue(r.value, r.unit)}${isOutside(r.value, threshold) ? " · eşik dışı" : ""}`;
  const readout = el("p", { class: "chart-readout" }, `Son değer: ${describe(last)}`);

  const grid = marks.flatMap((value) => [
    svg("line", { class: "chart-grid", x1: PLOT.left, x2: WIDTH - PLOT.right, y1: y(value), y2: y(value) }),
    svg("text", { class: "chart-tick", x: PLOT.left - 6, y: y(value) + 4, "text-anchor": "end" }, formatLimit(value)),
  ]);
  const limitValues = threshold
    ? [
        ["Üst eşik", threshold.maxValue, -5] as const,
        ["Alt eşik", threshold.minValue, 16] as const,
      ]
    : [];
  const limitLines = limitValues.map(([, value]) =>
    svg("line", { class: "chart-limit", x1: PLOT.left, x2: WIDTH - PLOT.right, y1: y(value), y2: y(value) }),
  );
  // Etiketler çizginin ÜSTÜNE çizilir: veri çizgisi yazının içinden geçmesin
  const limitLabels = limitValues.map(([name, value, offset]) =>
    svg(
      "text",
      { class: "chart-limit-label", x: PLOT.left + 4, y: y(value) + offset },
      `${name} ${formatValue(value, last.unit)}`,
    ),
  );
  // Nokta yalnız eşik dışı ölçümlerde ve son ölçümde: her noktayı işaretlemek çizgiyi boğar
  const points = readings.flatMap((r, i) => {
    const out = isOutside(r.value, threshold);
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
    svg("text", { class: "chart-tick", x: PLOT.left, y: HEIGHT - 10 }, formatTime(readings[0].measuredAt)),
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
    const ratio = (position - PLOT.left) / plotWidth;
    const i = Math.min(readings.length - 1, Math.max(0, Math.round(ratio * (readings.length - 1))));
    cursor.setAttribute("x1", String(x(i)));
    cursor.setAttribute("x2", String(x(i)));
    cursor.setAttribute("visibility", "visible");
    readout.textContent = describe(readings[i]);
  });
  chart.addEventListener("pointerleave", () => {
    cursor.setAttribute("visibility", "hidden");
    readout.textContent = `Son değer: ${describe(last)}`;
  });

  return el(
    "figure",
    { class: "chart-box" },
    readout,
    chart,
    el("figcaption", { class: "note" }, `${summary} Yatay eksen zaman ölçekli değil: okumalar eşit aralıkla dizilir.`),
  );
}
