import type { Cause, EventStatus, Role, SensorType } from "../api/types";

const count = new Intl.NumberFormat("tr-TR");
const decimal = new Intl.NumberFormat("tr-TR", { maximumFractionDigits: 2 });

export const formatCount = (value: number): string => count.format(value);

export const formatValue = (value: number, unit: string): string =>
  `${decimal.format(value)} ${unit === "C" ? "°C" : unit}`;

/** Eşik sınırı: binlik ayırıcı yok, ondalıklar yuvarlanmaz (kutuya yazılan değer sunucudakiyle aynı kalsın). */
const limit = new Intl.NumberFormat("tr-TR", { useGrouping: false, maximumFractionDigits: 10 });
export const formatLimit = (value: number): string => limit.format(value);

const two = (n: number): string => String(n).padStart(2, "0");

/** UTC ISO-8601 zamanı bu bilgisayarın saatine çevirir: "gg.aa ss:dd:ss". */
export function formatTime(iso: string): string {
  const d = new Date(iso);
  return `${two(d.getDate())}.${two(d.getMonth() + 1)} ${two(d.getHours())}:${two(d.getMinutes())}:${two(d.getSeconds())}`;
}

export const SENSOR_NAMES: Record<SensorType, string> = {
  TEMPERATURE: "Sıcaklık",
  HUMIDITY: "Nem",
  VIBRATION: "Titreşim",
};

export const SENSOR_UNITS: Record<SensorType, string> = {
  TEMPERATURE: "°C",
  HUMIDITY: "%",
  VIBRATION: "mm/s",
};

export const CAUSE_NAMES: Record<Cause, string> = {
  TEKRAR_GONDERIM: "Tekrar gönderim",
  YENIDEN_OKUMA: "Yeniden okuma",
  BILINMIYOR: "Bilinmiyor",
};

export const EVENT_STATUS_NAMES: Record<EventStatus, string> = {
  AKTIF: "AKTİF",
  TEMIZLENDI: "TEMİZLENDİ",
};

export const ROLE_NAMES: Record<Role, string> = {
  ADMIN: "Yönetici",
  VIEWER: "İzleyici",
};

// İşleme servisinin ASCII alarm iletisi (ThresholdEvaluator): "deger 75.0 ust esik 50.0 uzerinde (TEMPERATURE)"
const ALARM = /^deger (-?[\d.]+) (ust|alt) esik (-?[\d.]+) (?:uzerinde|altinda) \(\w+\)$/;

/** Alarm iletisini Türkçe harflerle gösterir; biçim tanınmazsa olduğu gibi bırakır. */
export function formatAlarmMessage(message: string): string {
  const match = ALARM.exec(message);
  if (!match) return message;
  const [, value, side, limit] = match;
  const sidesText = side === "ust" ? ["Üst", "üzerinde"] : ["Alt", "altında"];
  return `${sidesText[0]} eşik ${decimal.format(Number(limit))} ${sidesText[1]} (değer ${decimal.format(Number(value))})`;
}
