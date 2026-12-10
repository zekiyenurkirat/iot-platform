import { el } from "./dom";

export type Cell = string | Node;

export function table(headers: string[], rows: Cell[][], emptyText: string): HTMLElement {
  if (rows.length === 0) {
    return el("p", { class: "empty" }, emptyText);
  }
  return el(
    "div",
    { class: "table-wrap" },
    el(
      "table",
      {},
      el("thead", {}, el("tr", {}, ...headers.map((header) => el("th", { scope: "col" }, header)))),
      el("tbody", {}, ...rows.map((row) => el("tr", {}, ...row.map((cell) => el("td", {}, cell))))),
    ),
  );
}
