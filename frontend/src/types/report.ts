import type { AppointmentStatus } from './patient';

export type ReportDatePreset = 'TODAY' | 'LAST_7_DAYS' | 'THIS_MONTH' | 'LAST_30_DAYS' | 'CUSTOM';

export type ReportCsvType = 'APPOINTMENTS' | 'DOCTOR_SUMMARY';

export interface ReportFilter {
  fromDate: string;
  toDate: string;
  specialtyId?: number | null;
  doctorId?: number | null;
}

export interface ReportFilterOption {
  id: number;
  label: string;
  specialtyId?: number;
}

export interface ReportFilterOptions {
  specialties: ReportFilterOption[];
  doctors: ReportFilterOption[];
}

export interface ReportKpiSummary {
  totalAppointments: number;
  completedCount: number;
  cancelledCount: number;
  noShowCount: number;
  pendingCount: number;
  confirmedCount: number;
  checkedInCount: number;
  completionRate: number;
  cancellationRate: number;
  noShowRate: number;
  newPatientsCount: number;
}

export interface ReportByDateItem {
  date: string;
  total: number;
  completed: number;
  cancelled: number;
  noShow: number;
}

export interface ReportBySpecialtyItem {
  specialtyId: number;
  specialtyCode: string;
  specialtyName: string;
  total: number;
  completed: number;
  cancelled: number;
  noShow: number;
}

export interface ReportByDoctorItem {
  doctorId: number;
  doctorName: string;
  specialtyId: number;
  specialtyName: string;
  total: number;
  completed: number;
  cancelled: number;
  noShow: number;
  completionRate: number;
}

export interface ReportAiMetrics {
  totalCalls: number;
  ai1Calls: number;
  ai2Calls: number;
  jsonSuccessRate: number;
  fallbackCount: number;
  failedCount: number;
  emergencyTriggeredCount: number;
  avgLatencyMs: number;
}

export interface ReportOverviewResponse {
  fromDate: string;
  toDate: string;
  kpi: ReportKpiSummary;
  byDate: ReportByDateItem[];
  bySpecialty: ReportBySpecialtyItem[];
  byDoctor: ReportByDoctorItem[];
  aiMetrics: ReportAiMetrics;
}

/**
 * Dữ liệu dòng lịch hẹn xuất CSV — tuân thủ BR-25 (KHÔNG chứa chẩn đoán hay đơn thuốc).
 */
export interface ReportCsvAppointmentRow {
  appointmentCode: string;
  appointmentDate: string;
  timeSlotLabel: string;
  patientCode: string;
  patientName: string;
  specialtyName: string;
  doctorName: string;
  status: AppointmentStatus;
  createdAt: string;
}

export interface ReportCsvExportResult {
  fileName: string;
  content: string;
  rowCount: number;
  reportType: ReportCsvType;
}

export type AiAuditFeatureType = 'SPECIALTY_SUGGESTION' | 'RECORD_SUMMARY';

export type AiAuditStatus =
  | 'SUCCESS'
  | 'FALLBACK'
  | 'FAILED_TIMEOUT'
  | 'FAILED_VALIDATION'
  | 'FAILED_API';

export interface AiAuditLogItem {
  id: string;
  featureType: AiAuditFeatureType;
  userId: number;
  userName: string;
  appointmentId: number | null;
  modelName: string;
  inputHash: string;
  sanitizedInputPreview: string | null;
  outputJson: string | null;
  status: AiAuditStatus;
  retryCount: number;
  isEmergencyTriggered: boolean;
  promptTokens: number | null;
  completionTokens: number | null;
  latencyMs: number;
  createdAt: string;
}

export interface AiAuditLogFilter {
  featureType?: AiAuditFeatureType | 'ALL';
  status?: AiAuditStatus | 'ALL';
  emergencyOnly?: boolean;
  keyword?: string;
}

export interface SystemAuditLogItem {
  id: number;
  actorUserId: number | null;
  actorName: string;
  action: string;
  targetEntity: string;
  targetId: string | null;
  ipAddress: string | null;
  details: string | null;
  createdAt: string;
}

export const AI_AUDIT_FEATURE_LABELS: Record<AiAuditFeatureType, string> = {
  SPECIALTY_SUGGESTION: 'AI 1 — Gợi ý chuyên khoa',
  RECORD_SUMMARY: 'AI 2 — Tóm tắt bệnh án',
};

export const AI_AUDIT_STATUS_LABELS: Record<AiAuditStatus, string> = {
  SUCCESS: 'Thành công',
  FALLBACK: 'Fallback an toàn',
  FAILED_TIMEOUT: 'Quá thời gian (Timeout)',
  FAILED_VALIDATION: 'Sai định dạng JSON',
  FAILED_API: 'Lỗi dịch vụ LLM',
};
