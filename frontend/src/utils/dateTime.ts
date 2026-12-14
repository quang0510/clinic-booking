const CLINIC_TIME_ZONE = 'Asia/Ho_Chi_Minh';

function parseDate(input: string | Date): Date | null {
  const date = input instanceof Date ? input : new Date(input);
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
