import type { Stats } from "../api/types";
import { el } from "../ui/dom";
import { formatCount } from "../ui/format";

interface CardDefinition {
  label: string;
  value: (stats: Stats) => number;
  note: (stats: Stats) => string;
}

const CARDS: CardDefinition[] = [
  { label: "Kaydedilen okuma", value: (s) => s.readings, note: () => "veritabanındaki ölçüm sayısı" },
  {
    label: "Engellenen mükerrer",
    value: (s) => s.blockedDuplicates,
    note: (s) =>
      `tekrar gönderim · ayrıca yeniden okuma ${formatCount(s.duplicatesByCause.YENIDEN_OKUMA)}, ` +
      `nedeni bilinmiyor ${formatCount(s.duplicatesByCause.BILINMIYOR)}`,
  },
  { label: "Alarm", value: (s) => s.alarms, note: () => "eşik dışı ölçüm" },
  {
    label: "Reddedilen",
    value: (s) => s.rejectedByProcessingService,
    note: () => "yalnızca işleme servisinin reddettikleri",
  },
];

export interface Cards {
  element: HTMLElement;
  update(stats: Stats): void;
}

/** Dört özet kartı. "+N", panel açıldığından beri artışı gösterir. */
export function createCards(): Cards {
  let baseline: number[] | null = null;
  const parts = CARDS.map((definition) => {
    const value = el("p", { class: "card-value" }, "—");
    const delta = el("p", { class: "card-delta" }, "");
    const note = el("p", { class: "card-note" }, "");
    const root = el("article", { class: "card" }, el("h2", {}, definition.label), value, delta, note);
    return { definition, root, value, delta, note };
  });

  return {
    element: el("section", { class: "cards", "aria-label": "Özet" }, ...parts.map((part) => part.root)),
    update(stats) {
      const values = parts.map((part) => part.definition.value(stats));
      baseline ??= values;
      parts.forEach((part, i) => {
        part.value.textContent = formatCount(values[i]);
        const change = values[i] - baseline![i];
        part.delta.textContent = `${change >= 0 ? "+" : ""}${formatCount(change)} (panel açıldığından beri)`;
        part.delta.classList.toggle("changed", change !== 0);
        part.note.textContent = part.definition.note(stats);
      });
    },
  };
}
