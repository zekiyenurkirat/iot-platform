import { describe, expect, it } from "vitest";
import { formatAlarmMessage, formatCount, formatTime, formatValue } from "../src/ui/format";

describe("Türkçe biçimler", () => {
  it("sayı, değer ve birim", () => {
    expect(formatCount(14525)).toBe("14.525");
    expect(formatValue(21.456, "C")).toBe("21,46 °C");
    expect(formatValue(3, "mm/s")).toBe("3 mm/s");
  });

  it("zaman gg.aa ss:dd:ss biçiminde, yerel saatle", () => {
    const local = new Date(2000, 0, 2, 3, 4, 5);
    expect(formatTime(local.toISOString())).toBe("02.01 03:04:05");
  });

  it("alt eşik iletisi ve tanınmayan ileti", () => {
    expect(formatAlarmMessage("deger 5.5 alt esik 10.0 altinda (TEMPERATURE)")).toBe("Alt eşik 10 altında (değer 5,5)");
    expect(formatAlarmMessage("baska bir ileti")).toBe("baska bir ileti");
  });
});
