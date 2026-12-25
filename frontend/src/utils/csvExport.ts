import { APPOINTMENT_STATUS_LABELS } from '../types/patient';
import type { ReportByDoctorItem, ReportCsvAppointmentRow } from '../types/report';
import { formatDateTimeVN, formatDateVN } from './dateTime';

export const UTF8_BOM = '\uFEFF';
export const MAX_CSV_EXPORT_ROWS = 10_000;

const FORMULA_PREFIX_REGEX = /^[=+\-@\t\r]/;

/**
 * Chống CSV Injection (BR-25, FR-RPT-02 AC-2, TC-16):
 * - Nếu giá trị bắt đầu bằng =, +, -, @, tab hoặc CR → chèn tiền tố dấu nháy đơn (') để Excel không thực thi công thức.
 * - Escape dấu ngoặc kép theo chuẩn RFC 4180.
 */
export function sanitizeCsvCell(rawValue: string | number | null | undefined): string {
  if (rawValue === null || rawValue === undefined) {
    return '';
  }

  let text = String(rawValue);
  if (FORMULA_PREFIX_REGEX.test(text.trimStart())) {
    text = `'${text}`;
  }

  const needsQuotes = /[",\r\n]/.test(text) || text.startsWith("'");
  const escaped = text.replace(/"/g, '""');
  return needsQuotes ? `"${escaped}"` : escaped;
}

function buildCsvRow(cells: Array<string | number | null | undefined>): string {
  return cells.map((cell) => sanitizeCsvCell(cell)).join(',');
}

/**
 * Tạo nội dung CSV danh sách lịch khám (UTF-8 BOM, không chứa chẩn đoán hay đơn thuốc theo BR-25).
 */
export function buildAppointmentsCsv(rows: ReportCsvAppointmentRow[]): string {
  const header = buildCsvRow([
    'Mã lịch hẹn',
    'Ngày khám',
    'Khung giờ',
    'Mã bệnh nhân',
    'Tên bệnh nhân',
    'Chuyên khoa',
    'Bác sĩ',
    'Trạng thái',
    'Ngày tạo',
  ]);

  const body = rows.map((row) =>
    buildCsvRow([
      row.appointmentCode,
      formatDateVN(row.appointmentDate),
      row.timeSlotLabel,
      row.patientCode,
      row.patientName,
      row.specialtyName,
      row.doctorName,
      APPOINTMENT_STATUS_LABELS[row.status] ?? row.status,
      formatDateTimeVN(row.createdAt),
    ]),
  );

  return `${UTF8_BOM}${[header, ...body].join('\r\n')}`;
}

/**
 * Tạo nội dung CSV bảng tổng hợp hiệu suất bác sĩ (UTF-8 BOM).
 */
export function buildDoctorSummaryCsv(rows: ReportByDoctorItem[]): string {
  const header = buildCsvRow([
    'Bác sĩ',
    'Chuyên khoa',
    'Tổng lịch',
    'Hoàn thành',
    'Đã hủy',
    'Vắng mặt (No-show)',
    'Tỷ lệ hoàn thành (%)',
  ]);

  const body = rows.map((row) =>
    buildCsvRow([
      row.doctorName,
      row.specialtyName,
      row.total,
      row.completed,
      row.cancelled,
      row.noShow,
      row.completionRate.toFixed(2),
    ]),
  );

  return `${UTF8_BOM}${[header, ...body].join('\r\n')}`;
}

/**
 * Đảm bảo tệp CSV luôn bắt đầu bằng UTF-8 BOM khi tải về từ Backend hoặc fallback.
 */
export function ensureUtf8Bom(content: string): string {
  return content.startsWith(UTF8_BOM) ? content : `${UTF8_BOM}${content}`;
}

/**
 * Kích hoạt tải tệp CSV trên trình duyệt.
 */
export function triggerCsvDownload(content: string, fileName: string): void {
  const normalizedContent = ensureUtf8Bom(content);
  const blob = new Blob([normalizedContent], { type: 'text/csv;charset=utf-8;' });
  const url = URL.createObjectURL(blob);
  const anchor = document.createElement('a');
  anchor.href = url;
  anchor.download = fileName;
  document.body.appendChild(anchor);
  anchor.click();
  document.body.removeChild(anchor);
  window.setTimeout(() => {
    URL.revokeObjectURL(url);
  }, 1000);
}
