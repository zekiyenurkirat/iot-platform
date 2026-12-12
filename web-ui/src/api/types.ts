// Sorgulama API'sinin yanıt biçimleri (query-api ile aynı alan adları).

export type Role = "ADMIN" | "VIEWER";
export type SensorType = "TEMPERATURE" | "HUMIDITY" | "VIBRATION";
export type Cause = "TEKRAR_GONDERIM" | "YENIDEN_OKUMA" | "BILINMIYOR";
export type CauseFilter = Cause | "HEPSI";

export interface LoginResponse {
  token: string;
  tokenType: string;
  expiresIn: number;
  role: Role;
}

export interface Stats {
  readings: number;
  devices: number;
  alarms: number;
  blockedDuplicates: number;
  duplicatesByCause: Record<Cause, number>;
  rejectedByProcessingService: number;
  lastRecordedAt: string | null;
}

export interface Device {
  deviceId: string;
  sensorType: SensorType;
  unit: string;
}

export interface Reading {
  eventId: string;
  deviceId: string;
  sensorType: SensorType;
  unit: string;
  value: number;
  measuredAt: string;
  receivedAt: string;
}

export interface Alarm {
  id: number;
  message: string;
  createdAt: string;
  eventId: string;
  deviceId: string;
  sensorType: SensorType;
  unit: string;
  value: number;
  measuredAt: string;
}

export interface Duplicate {
  eventId: string;
  deviceId: string;
  cause: Cause;
  detectedAt: string;
  unit: string;
  value: number;
  partition: number;
  offset: number;
}

export interface Rejected {
  id: number;
  topic: string;
  partition: number;
  offset: number;
  reason: string;
  payload: string;
  createdAt: string;
}

export interface Threshold {
  sensorType: SensorType;
  minValue: number;
  maxValue: number;
  updatedAt: string;
}

export type EventStatus = "AKTIF" | "TEMIZLENDI";

export interface AlarmEvent {
  deviceId: string;
  sensorType: SensorType;
  unit: string;
  startedAt: string;
  lastSeenAt: string;
  /** Olayı kapatan ilk eşik içi okumanın zamanı; olay sürüyorsa null. */
  endedAt: string | null;
  minValue: number;
  maxValue: number;
  readingCount: number;
  status: EventStatus;
}

export interface Page<T> {
  items: T[];
  page: number;
  size: number;
  totalItems: number;
}
