const CLINIC_TIME_ZONE = 'Asia/Ho_Chi_Minh';

const DATE_ONLY_REGEX = /^\d{4}-\d{2}-\d{2}$/;
const OFFSETLESS_ISO_DATETIME_REGEX = /^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}(?::\d{2}(?:\.\d+)?)?$/;

function parseDate(input: string | Date): Date | null {
  if (input instanceof Date) {
    return Number.isNaN(input.getTime()) ? null : input;
  }
  const trimmed = input.trim();
  if (!trimmed) return null;

  let normalized = trimmed;
  if (DATE_ONLY_REGEX.test(trimmed)) {
    normalized = `${trimmed}T00:00:00+07:00`;
  } else if (OFFSETLESS_ISO_DATETIME_REGEX.test(trimmed)) {
    normalized = `${trimmed}+07:00`;
  }

  const date = new Date(normalized);
  return Number.isNaN(date.getTime()) ? null : date;
}

export function formatDateVN(input: string | Date): string {
  const date = parseDate(input);
  if (!date) return '--/--/----';
  return new Intl.DateTimeFormat('vi-VN', {
    timeZone: CLINIC_TIME_ZONE,
    day: '2-digit',
    month: '2-digit',
    year: 'numeric',
  }).format(date);
}

export function formatTimeVN(input: string | Date): string {
  const date = parseDate(input);
  if (!date) return '--:--';
  return new Intl.DateTimeFormat('vi-VN', {
    timeZone: CLINIC_TIME_ZONE,
    hour: '2-digit',
    minute: '2-digit',
    hour12: false,
  }).format(date);
}

export function formatDateTimeVN(input: string | Date): string {
  const date = parseDate(input);
  if (!date) return '--/--/---- --:--';
  return `${formatDateVN(date)} ${formatTimeVN(date)}`;
}

/**
 * Chuẩn hóa chuỗi giờ từ Backend ("08:00:00" hoặc "08:00") sang "08:00".
 */
export function formatSlotTime(rawTime: string): string {
  if (!rawTime) return '--:--';
  return rawTime.slice(0, 5);
}

/**
 * Lấy chuỗi ngày YYYY-MM-DD theo múi giờ Asia/Ho_Chi_Minh với độ lệch offsetDays.
 */
export function getClinicDateISO(offsetDays = 0, baseDate = new Date()): string {
  const target = new Date(baseDate.getTime() + offsetDays * 24 * 60 * 60 * 1000);
  const parts = new Intl.DateTimeFormat('en-CA', {
    timeZone: CLINIC_TIME_ZONE,
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
  }).formatToParts(target);

  const year = parts.find((p) => p.type === 'year')?.value ?? '2026';
  const month = parts.find((p) => p.type === 'month')?.value ?? '01';
  const day = parts.find((p) => p.type === 'day')?.value ?? '01';
  return `${year}-${month}-${day}`;
}

export function formatShortWeekdayVN(isoDate: string): string {
  const date = new Date(`${isoDate}T00:00:00+07:00`);
  if (Number.isNaN(date.getTime())) return '';
  return new Intl.DateTimeFormat('vi-VN', {
    timeZone: CLINIC_TIME_ZONE,
    weekday: 'short',
  }).format(date);
}

export function formatDayMonthVN(isoDate: string): string {
  const date = new Date(`${isoDate}T00:00:00+07:00`);
  if (Number.isNaN(date.getTime())) return isoDate;
  return new Intl.DateTimeFormat('vi-VN', {
    timeZone: CLINIC_TIME_ZONE,
    day: '2-digit',
    month: '2-digit',
  }).format(date);
}

export function formatCurrencyVND(amount: number): string {
  return new Intl.NumberFormat('vi-VN', {
    style: 'currency',
    currency: 'VND',
    maximumFractionDigits: 0,
  }).format(amount);
}
