// Menü simgeleri: satır içi SVG, kütüphane ve dış dosya yok. Yalnız süs; anlamı yanındaki yazı taşır.
const NS = "http://www.w3.org/2000/svg";

const PATHS = {
  readings: ["M4 6h16M4 12h16M4 18h10"],
  sensors: [
    "M10 12a2 2 0 1 0 4 0a2 2 0 1 0-4 0",
    "M8.5 8.5a5 5 0 0 0 0 7M15.5 8.5a5 5 0 0 1 0 7",
    "M5.6 5.6a9 9 0 0 0 0 12.8M18.4 5.6a9 9 0 0 1 0 12.8",
  ],
  alarms: ["M12 4a5 5 0 0 0-5 5v4l-2 3h14l-2-3V9a5 5 0 0 0-5-5z", "M10 19a2 2 0 0 0 4 0"],
  "alarm-events": ["M3 12h4l3-7 4 14 3-7h4"],
  duplicates: ["M8 8h11v11H8z", "M5 15V5h10"],
  rejected: ["M4 12a8 8 0 1 0 16 0a8 8 0 1 0-16 0", "M9 9l6 6M15 9l-6 6"],
  thresholds: ["M4 7h10M18 7h2M4 17h2M10 17h10", "M16 5v4M8 15v4"],
};

export type IconName = keyof typeof PATHS;

export function icon(name: IconName): SVGSVGElement {
  const svg = document.createElementNS(NS, "svg");
  for (const [key, value] of Object.entries({
    viewBox: "0 0 24 24",
    class: "icon",
    fill: "none",
    stroke: "currentColor",
    "stroke-width": "1.8",
    "stroke-linecap": "round",
    "stroke-linejoin": "round",
    "aria-hidden": "true",
    focusable: "false",
  })) {
    svg.setAttribute(key, value);
  }
  for (const d of PATHS[name]) {
    const path = document.createElementNS(NS, "path");
    path.setAttribute("d", d);
    svg.append(path);
  }
  return svg;
}
