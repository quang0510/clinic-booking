import axios, { AxiosError, AxiosHeaders } from 'axios';
import type { ApiErrorResponse } from '../types/api';
import type { AppointmentStatus } from '../types/patient';
import type {
  AiAuditLogFilter,
  AiAuditLogItem,
  ReportByDateItem,
  ReportByDoctorItem,
  ReportBySpecialtyItem,
  ReportCsvAppointmentRow,
  ReportCsvExportResult,
  ReportCsvType,
  ReportFilter,
  ReportFilterOptions,
  ReportOverviewResponse,
  SystemAuditLogItem,
} from '../types/report';
import {
  buildAppointmentsCsv,
  buildDoctorSummaryCsv,
  MAX_CSV_EXPORT_ROWS,
} from '../utils/csvExport';
import { getClinicDateISO } from '../utils/dateTime';
import { validateReportFilter } from '../utils/validation';

export interface FallbackReportAppointmentRecord {
  id: number;
  appointmentCode: string;
  appointmentDate: string;
  timeSlotLabel: string;
  patientId: number;
  patientCode: string;
  patientName: string;
  isNewPatient: boolean;
  specialtyId: number;
  specialtyCode: string;
  specialtyName: string;
  doctorId: number;
  doctorName: string;
  status: AppointmentStatus;
  createdAt: string;
}

function createApiError(
  status: number,
  errorCode: string,
  message: string,
  path: string,
): AxiosError<ApiErrorResponse> {
  const payload: ApiErrorResponse = {
    timestamp: new Date().toISOString(),
    status,
    errorCode,
    message,
    path,
    fieldErrors: [],
  };

  return new axios.AxiosError<ApiErrorResponse>(message, String(status), undefined, undefined, {
    data: payload,
    status,
    statusText: errorCode,
    headers: new AxiosHeaders(),
    config: { headers: new AxiosHeaders() },
  });
}

function roundPercent(numerator: number, denominator: number): number {
  if (denominator <= 0) return 0;
  return Number(((numerator / denominator) * 100).toFixed(2));
}

function buildSeedAppointments(): FallbackReportAppointmentRecord[] {
  const d0 = getClinicDateISO(0);
  const d1 = getClinicDateISO(-1);
  const d2 = getClinicDateISO(-2);
  const d4 = getClinicDateISO(-4);
  const d6 = getClinicDateISO(-6);
  const d10 = getClinicDateISO(-10);
  const d14 = getClinicDateISO(-14);

  return [
    {
      id: 9001,
      appointmentCode: 'CABS-2026-0001',
      appointmentDate: d14,
      timeSlotLabel: '08:00 - 08:30',
      patientId: 101,
      patientCode: 'BN-000101',
      patientName: 'Nguyễn Minh Khang',
      isNewPatient: true,
      specialtyId: 1,
      specialtyCode: 'INTERNAL_MEDICINE',
      specialtyName: 'Nội tổng quát',
      doctorId: 101,
      doctorName: 'BS.CKII Nguyễn Văn An',
      status: 'COMPLETED',
      createdAt: `${d14}T07:15:00+07:00`,
    },
    {
      id: 9002,
      appointmentCode: 'CABS-2026-0002',
      appointmentDate: d14,
      timeSlotLabel: '08:30 - 09:00',
      patientId: 102,
      patientCode: 'BN-000102',
      patientName: 'Trần Thị Thu Hà',
      isNewPatient: true,
      specialtyId: 2,
      specialtyCode: 'CARDIOLOGY',
      specialtyName: 'Tim mạch',
      doctorId: 102,
      doctorName: 'ThS.BS Trần Minh Quân',
      status: 'COMPLETED',
      createdAt: `${d14}T07:35:00+07:00`,
    },
    {
      id: 9003,
      appointmentCode: 'CABS-2026-0003',
      appointmentDate: d10,
      timeSlotLabel: '09:00 - 09:30',
      patientId: 103,
      patientCode: 'BN-000103',
      patientName: 'Lê Hoàng Nam',
      isNewPatient: false,
      specialtyId: 3,
      specialtyCode: 'GASTROENTEROLOGY',
      specialtyName: 'Tiêu hóa',
      doctorId: 103,
      doctorName: 'BS.CKI Lê Thị Mai',
      status: 'COMPLETED',
      createdAt: `${d10}T08:00:00+07:00`,
    },
    {
      id: 9004,
      appointmentCode: 'CABS-2026-0004',
      appointmentDate: d10,
      timeSlotLabel: '09:30 - 10:00',
      patientId: 104,
      patientCode: 'BN-000104',
      patientName: 'Phạm Ngọc Anh',
      isNewPatient: true,
      specialtyId: 1,
      specialtyCode: 'INTERNAL_MEDICINE',
      specialtyName: 'Nội tổng quát',
      doctorId: 101,
      doctorName: 'BS.CKII Nguyễn Văn An',
      status: 'CANCELLED',
      createdAt: `${d10}T08:10:00+07:00`,
    },
    {
      id: 9005,
      appointmentCode: 'CABS-2026-0005',
      appointmentDate: d6,
      timeSlotLabel: '08:00 - 08:30',
      patientId: 105,
      patientCode: 'BN-000105',
      patientName: 'Vũ Đức Thịnh',
      isNewPatient: true,
      specialtyId: 2,
      specialtyCode: 'CARDIOLOGY',
      specialtyName: 'Tim mạch',
      doctorId: 102,
      doctorName: 'ThS.BS Trần Minh Quân',
      status: 'COMPLETED',
      createdAt: `${d6}T07:20:00+07:00`,
    },
    {
      id: 9006,
      appointmentCode: 'CABS-2026-0006',
      appointmentDate: d6,
      timeSlotLabel: '10:00 - 10:30',
      patientId: 106,
      patientCode: 'BN-000106',
      patientName: 'Đỗ Khánh Linh',
      isNewPatient: false,
      specialtyId: 4,
      specialtyCode: 'ENT',
      specialtyName: 'Tai Mũi Họng',
      doctorId: 104,
      doctorName: 'BS.CKI Phạm Hoàng Đức',
      status: 'NO_SHOW',
      createdAt: `${d6}T08:45:00+07:00`,
    },
    {
      id: 9007,
      appointmentCode: 'CABS-2026-0007',
      appointmentDate: d4,
      timeSlotLabel: '08:30 - 09:00',
      patientId: 107,
      patientCode: 'BN-000107',
      patientName: 'Hoàng Gia Bảo',
      isNewPatient: true,
      specialtyId: 3,
      specialtyCode: 'GASTROENTEROLOGY',
      specialtyName: 'Tiêu hóa',
      doctorId: 103,
      doctorName: 'BS.CKI Lê Thị Mai',
      status: 'COMPLETED',
      createdAt: `${d4}T07:50:00+07:00`,
    },
    {
      id: 9008,
      appointmentCode: 'CABS-2026-0008',
      appointmentDate: d4,
      timeSlotLabel: '14:00 - 14:30',
      patientId: 108,
      patientCode: 'BN-000108',
      patientName: 'Bùi Thanh Tùng',
      isNewPatient: false,
      specialtyId: 1,
      specialtyCode: 'INTERNAL_MEDICINE',
      specialtyName: 'Nội tổng quát',
      doctorId: 101,
      doctorName: 'BS.CKII Nguyễn Văn An',
      status: 'COMPLETED',
      createdAt: `${d4}T11:30:00+07:00`,
    },
    {
      id: 9009,
      appointmentCode: 'CABS-2026-0009',
      appointmentDate: d2,
      timeSlotLabel: '09:00 - 09:30',
      patientId: 109,
      patientCode: 'BN-000109',
      patientName: 'Ngô Thị Phương Thảo',
      isNewPatient: true,
      specialtyId: 2,
      specialtyCode: 'CARDIOLOGY',
      specialtyName: 'Tim mạch',
      doctorId: 102,
      doctorName: 'ThS.BS Trần Minh Quân',
      status: 'COMPLETED',
      createdAt: `${d2}T08:05:00+07:00`,
    },
    {
      id: 9010,
      appointmentCode: 'CABS-2026-0010',
      appointmentDate: d2,
      timeSlotLabel: '15:00 - 15:30',
      patientId: 110,
      patientCode: 'BN-000110',
      patientName: 'Đặng Quốc Huy',
      isNewPatient: false,
      specialtyId: 4,
      specialtyCode: 'ENT',
      specialtyName: 'Tai Mũi Họng',
      doctorId: 104,
      doctorName: 'BS.CKI Phạm Hoàng Đức',
      status: 'CANCELLED',
      createdAt: `${d2}T10:15:00+07:00`,
    },
    {
      id: 9011,
      appointmentCode: 'CABS-2026-0011',
      appointmentDate: d1,
      timeSlotLabel: '08:00 - 08:30',
      patientId: 111,
      patientCode: 'BN-000111',
      patientName: 'Nguyễn Thị Hải Yến',
      isNewPatient: true,
      specialtyId: 1,
      specialtyCode: 'INTERNAL_MEDICINE',
      specialtyName: 'Nội tổng quát',
      doctorId: 101,
      doctorName: 'BS.CKII Nguyễn Văn An',
      status: 'COMPLETED',
      createdAt: `${d1}T07:00:00+07:00`,
    },
    {
      id: 9012,
      appointmentCode: 'CABS-2026-0012',
      appointmentDate: d1,
      timeSlotLabel: '09:30 - 10:00',
      patientId: 112,
      patientCode: 'BN-000112',
      patientName: 'Trịnh Văn Long',
      isNewPatient: false,
      specialtyId: 3,
      specialtyCode: 'GASTROENTEROLOGY',
      specialtyName: 'Tiêu hóa',
      doctorId: 103,
      doctorName: 'BS.CKI Lê Thị Mai',
      status: 'COMPLETED',
      createdAt: `${d1}T08:20:00+07:00`,
    },
    {
      id: 9013,
      appointmentCode: 'CABS-2026-0013',
      appointmentDate: d1,
      timeSlotLabel: '14:30 - 15:00',
      patientId: 113,
      patientCode: 'BN-000113',
      patientName: 'Phan Thu Trang',
      isNewPatient: true,
      specialtyId: 4,
      specialtyCode: 'ENT',
      specialtyName: 'Tai Mũi Họng',
      doctorId: 104,
      doctorName: 'BS.CKI Phạm Hoàng Đức',
      status: 'NO_SHOW',
      createdAt: `${d1}T11:40:00+07:00`,
    },
    {
      id: 9014,
      appointmentCode: 'CABS-2026-0014',
      appointmentDate: d0,
      timeSlotLabel: '08:00 - 08:30',
      patientId: 114,
      patientCode: 'BN-000114',
      patientName: 'Lý Minh Tuấn',
      isNewPatient: true,
      specialtyId: 1,
      specialtyCode: 'INTERNAL_MEDICINE',
      specialtyName: 'Nội tổng quát',
      doctorId: 101,
      doctorName: 'BS.CKII Nguyễn Văn An',
      status: 'COMPLETED',
      createdAt: `${d0}T07:10:00+07:00`,
    },
    {
      id: 9015,
      appointmentCode: 'CABS-2026-0015',
      appointmentDate: d0,
      timeSlotLabel: '09:00 - 09:30',
      patientId: 115,
      patientCode: 'BN-000115',
      patientName: 'Võ Thị Ngọc Mai',
      isNewPatient: false,
      specialtyId: 2,
      specialtyCode: 'CARDIOLOGY',
      specialtyName: 'Tim mạch',
      doctorId: 102,
      doctorName: 'ThS.BS Trần Minh Quân',
      status: 'CHECKED_IN',
      createdAt: `${d0}T07:45:00+07:00`,
    },
    {
      id: 9016,
      appointmentCode: 'CABS-2026-0016',
      appointmentDate: d0,
      timeSlotLabel: '10:00 - 10:30',
      patientId: 116,
      patientCode: 'BN-000116',
      patientName: 'Chu Văn Bình',
      isNewPatient: true,
      specialtyId: 3,
      specialtyCode: 'GASTROENTEROLOGY',
      specialtyName: 'Tiêu hóa',
      doctorId: 103,
      doctorName: 'BS.CKI Lê Thị Mai',
      status: 'CONFIRMED',
      createdAt: `${d0}T08:00:00+07:00`,
    },
    {
      id: 9017,
      appointmentCode: 'CABS-2026-0017',
      appointmentDate: d0,
      timeSlotLabel: '14:00 - 14:30',
      patientId: 117,
      patientCode: 'BN-000117',
      patientName: 'Tạ Thị Lan Anh',
      isNewPatient: false,
      specialtyId: 4,
      specialtyCode: 'ENT',
      specialtyName: 'Tai Mũi Họng',
      doctorId: 104,
      doctorName: 'BS.CKI Phạm Hoàng Đức',
      status: 'PENDING',
      createdAt: `${d0}T08:25:00+07:00`,
    },
    {
      id: 9018,
      appointmentCode: 'CABS-2026-0018',
      appointmentDate: d0,
      timeSlotLabel: '15:00 - 15:30',
      patientId: 118,
      patientCode: 'BN-000118',
      patientName: 'Đinh Văn Sơn',
      isNewPatient: false,
      specialtyId: 1,
      specialtyCode: 'INTERNAL_MEDICINE',
      specialtyName: 'Nội tổng quát',
      doctorId: 101,
      doctorName: 'BS.CKII Nguyễn Văn An',
      status: 'CANCELLED',
      createdAt: `${d0}T08:30:00+07:00`,
    },
  ];
}

function buildSeedAiAuditLogs(): AiAuditLogItem[] {
  const d0 = getClinicDateISO(0);
  const d1 = getClinicDateISO(-1);
  const d2 = getClinicDateISO(-2);
  const d4 = getClinicDateISO(-4);

  return [
    {
      id: 'ai-log-1001',
      featureType: 'SPECIALTY_SUGGESTION',
      userId: 101,
      userName: 'Nguyễn Minh Khang (BN)',
      appointmentId: 9014,
      modelName: 'gpt-4o-mini',
      inputHash: '8a1f3e9b7c4d2a10f6e5c8b9a0d1e2f3',
      sanitizedInputPreview:
        'Tôi là [REDACTED_NAME], SĐT [REDACTED_PHONE], bị đau thượng vị và ợ chua 3 ngày sau ăn tối.',
      outputJson: JSON.stringify(
        {
          isEmergency: false,
          suggestedSpecialties: [
            { specialtyCode: 'GASTROENTEROLOGY', confidence: 0.91, reason: 'Đau thượng vị và ợ chua điển hình đường tiêu hóa trên.' },
          ],
          disclaimer:
            'Kết quả gợi ý từ AI chỉ mang tính chất tham khảo, KHÔNG thay thế chẩn đoán y khoa của bác sĩ.',
        },
        null,
        2,
      ),
      status: 'SUCCESS',
      retryCount: 0,
      isEmergencyTriggered: false,
      promptTokens: 412,
      completionTokens: 168,
      latencyMs: 1180,
      createdAt: `${d0}T08:12:00+07:00`,
    },
    {
      id: 'ai-log-1002',
      featureType: 'SPECIALTY_SUGGESTION',
      userId: 109,
      userName: 'Ngô Thị Phương Thảo (BN)',
      appointmentId: null,
      modelName: 'gpt-4o-mini',
      inputHash: 'c3d4e5f6a7b890123456789abcdef012',
      sanitizedInputPreview:
        'Đau thắt ngực trái dữ dội lan lên vai trái kèm khó thở và vã mồ hôi lạnh.',
      outputJson: JSON.stringify(
        {
          isEmergency: true,
          emergencyAdvice:
            'Triệu chứng có dấu hiệu cảnh báo khẩn cấp tim mạch. Vui lòng gọi cấp cứu 115 hoặc đến cơ sở y tế gần nhất ngay lập tức.',
          suggestedSpecialties: [{ specialtyCode: 'CARDIOLOGY', confidence: 0.96 }],
          disclaimer:
            'Kết quả gợi ý từ AI chỉ mang tính chất tham khảo, KHÔNG thay thế chẩn đoán y khoa của bác sĩ.',
        },
        null,
        2,
      ),
      status: 'SUCCESS',
      retryCount: 0,
      isEmergencyTriggered: true,
      promptTokens: 398,
      completionTokens: 194,
      latencyMs: 920,
      createdAt: `${d0}T07:55:00+07:00`,
    },
    {
      id: 'ai-log-1003',
      featureType: 'RECORD_SUMMARY',
      userId: 3,
      userName: 'BS.CKII Nguyễn Văn An',
      appointmentId: 9011,
      modelName: 'gpt-4o-mini',
      inputHash: 'f1e2d3c4b5a697887766554433221100',
      sanitizedInputPreview:
        'Tóm tắt 3 hồ sơ bệnh án gần nhất (đã loại bỏ họ tên, SĐT, email, CCCD). Dị ứng: Penicillin.',
      outputJson: JSON.stringify(
        {
          overview: 'Bệnh nhân có tiền sử tăng huyết áp độ 1, dị ứng thuốc nhóm Penicillin.',
          allergyAlerts: ['Penicillin (phát ban toàn thân)'],
          currentMedications: ['Amlodipine 5mg (1 viên/sáng)'],
          recentDiagnoses: ['Tăng huyết áp nguyên phát (I10)'],
          fromCache: false,
        },
        null,
        2,
      ),
      status: 'SUCCESS',
      retryCount: 0,
      isEmergencyTriggered: false,
      promptTokens: 645,
      completionTokens: 215,
      latencyMs: 1450,
      createdAt: `${d1}T08:05:00+07:00`,
    },
    {
      id: 'ai-log-1004',
      featureType: 'SPECIALTY_SUGGESTION',
      userId: 112,
      userName: 'Trịnh Văn Long (BN)',
      appointmentId: null,
      modelName: 'gpt-4o-mini',
      inputHash: '11223344556677889900aabbccddeeff',
      sanitizedInputPreview: 'Mệt mỏi, chóng mặt nhẹ khi đứng dậy trong 2 ngày gần đây.',
      outputJson: JSON.stringify(
        {
          fallbackUsed: true,
          suggestedSpecialties: [
            { specialtyCode: 'INTERNAL_MEDICINE', confidence: 0.5, reason: 'Gợi ý mặc định an toàn khi LLM trả sai định dạng JSON.' },
          ],
          disclaimer:
            'Kết quả gợi ý từ AI chỉ mang tính chất tham khảo, KHÔNG thay thế chẩn đoán y khoa của bác sĩ.',
        },
        null,
        2,
      ),
      status: 'FALLBACK',
      retryCount: 1,
      isEmergencyTriggered: false,
      promptTokens: 380,
      completionTokens: 82,
      latencyMs: 2890,
      createdAt: `${d2}T10:30:00+07:00`,
    },
    {
      id: 'ai-log-1005',
      featureType: 'RECORD_SUMMARY',
      userId: 4,
      userName: 'ThS.BS Trần Minh Quân',
      appointmentId: 9009,
      modelName: 'gpt-4o-mini',
      inputHash: '99887766554433221100ffeeddccbbaa',
      sanitizedInputPreview:
        'Tóm tắt 2 hồ sơ bệnh án gần nhất (đã ẩn danh PII). Tiền sử rối loạn mỡ máu.',
      outputJson: null,
      status: 'FAILED_TIMEOUT',
      retryCount: 1,
      isEmergencyTriggered: false,
      promptTokens: 590,
      completionTokens: null,
      latencyMs: 15120,
      createdAt: `${d4}T09:14:00+07:00`,
    },
  ];
}

function buildSeedSystemAuditLogs(): SystemAuditLogItem[] {
  const d0 = getClinicDateISO(0);
  const d1 = getClinicDateISO(-1);
  const d2 = getClinicDateISO(-2);

  return [
    {
      id: 5001,
      actorUserId: 99,
      actorName: 'Quản trị viên Hệ thống',
      action: 'EXPORT_REPORT_CSV',
      targetEntity: 'REPORT',
      targetId: 'APPOINTMENTS',
      ipAddress: '127.0.0.1',
      details: 'Xuất báo cáo danh sách lịch khám (UTF-8 BOM, ẩn thông tin bệnh án nhạy cảm BR-25).',
      createdAt: `${d0}T08:20:00+07:00`,
    },
    {
      id: 5002,
      actorUserId: 99,
      actorName: 'Quản trị viên Hệ thống',
      action: 'APPROVE_DOCTOR_LEAVE',
      targetEntity: 'DOCTOR_LEAVE',
      targetId: 'LV-2026-04',
      ipAddress: '127.0.0.1',
      details: 'Phê duyệt lịch nghỉ BS.CKI Lê Thị Mai và khóa 4 slot bị ảnh hưởng (BR-13).',
      createdAt: `${d1}T16:40:00+07:00`,
    },
    {
      id: 5003,
      actorUserId: 99,
      actorName: 'Quản trị viên Hệ thống',
      action: 'CREATE_STAFF_USER',
      targetEntity: 'USER',
      targetId: '18',
      ipAddress: '127.0.0.1',
      details: 'Tạo tài khoản nhân sự mới vai trò RECEPTIONIST (FR-AUTH-04).',
      createdAt: `${d2}T09:15:00+07:00`,
    },
    {
      id: 5004,
      actorUserId: 5,
      actorName: 'Lễ tân Trần Thị Hương',
      action: 'CHECK_IN_APPOINTMENT',
      targetEntity: 'APPOINTMENT',
      targetId: 'CABS-2026-0015',
      ipAddress: '192.168.1.24',
      details: 'Thực hiện check-in bệnh nhân Võ Thị Ngọc Mai tại quầy tiếp đón.',
      createdAt: `${d0}T08:48:00+07:00`,
    },
  ];
}

let appointmentStore: FallbackReportAppointmentRecord[] = buildSeedAppointments();
let aiAuditStore: AiAuditLogItem[] = buildSeedAiAuditLogs();
let systemAuditStore: SystemAuditLogItem[] = buildSeedSystemAuditLogs();

export function resetFallbackReportStore(customAppointments?: FallbackReportAppointmentRecord[]): void {
  appointmentStore = customAppointments ? customAppointments.map((item) => ({ ...item })) : buildSeedAppointments();
  aiAuditStore = buildSeedAiAuditLogs();
  systemAuditStore = buildSeedSystemAuditLogs();
}

export function getFallbackReportFilterOptions(): ReportFilterOptions {
  const specialtyMap = new Map<number, { id: number; label: string }>();
  const doctorMap = new Map<number, { id: number; label: string; specialtyId: number }>();

  for (const item of appointmentStore) {
    if (!specialtyMap.has(item.specialtyId)) {
      specialtyMap.set(item.specialtyId, { id: item.specialtyId, label: item.specialtyName });
    }
    if (!doctorMap.has(item.doctorId)) {
      doctorMap.set(item.doctorId, {
        id: item.doctorId,
        label: item.doctorName,
        specialtyId: item.specialtyId,
      });
    }
  }

  return {
    specialties: Array.from(specialtyMap.values()).sort((a, b) => a.label.localeCompare(b.label, 'vi')),
    doctors: Array.from(doctorMap.values()).sort((a, b) => a.label.localeCompare(b.label, 'vi')),
  };
}

function assertValidFilter(filter: ReportFilter, path: string): void {
  const errors = validateReportFilter(filter.fromDate, filter.toDate);
  const firstError = Object.values(errors)[0];
  if (firstError) {
    throw createApiError(400, 'INVALID_DATE_RANGE', firstError, path);
  }
}

function filterAppointments(
  records: FallbackReportAppointmentRecord[],
  filter: ReportFilter,
): FallbackReportAppointmentRecord[] {
  return records.filter((item) => {
    if (item.appointmentDate < filter.fromDate || item.appointmentDate > filter.toDate) {
      return false;
    }
    if (filter.specialtyId && item.specialtyId !== filter.specialtyId) {
      return false;
    }
    if (filter.doctorId && item.doctorId !== filter.doctorId) {
      return false;
    }
    return true;
  });
}

export function computeReportOverview(
  records: FallbackReportAppointmentRecord[],
  aiLogs: AiAuditLogItem[],
  filter: ReportFilter,
): ReportOverviewResponse {
  assertValidFilter(filter, '/api/v1/reports/overview');

  const filtered = filterAppointments(records, filter);
  const totalAppointments = filtered.length;
  let completedCount = 0;
  let cancelledCount = 0;
  let noShowCount = 0;
  let pendingCount = 0;
  let confirmedCount = 0;
  let checkedInCount = 0;
  const newPatientIds = new Set<number>();

  const dateMap = new Map<string, ReportByDateItem>();
  const specialtyMap = new Map<number, ReportBySpecialtyItem>();
  const doctorMap = new Map<number, ReportByDoctorItem>();

  for (const item of filtered) {
    if (item.isNewPatient) newPatientIds.add(item.patientId);

    switch (item.status) {
      case 'COMPLETED':
        completedCount += 1;
        break;
      case 'CANCELLED':
        cancelledCount += 1;
        break;
      case 'NO_SHOW':
        noShowCount += 1;
        break;
      case 'PENDING':
        pendingCount += 1;
        break;
      case 'CONFIRMED':
        confirmedCount += 1;
        break;
      case 'CHECKED_IN':
        checkedInCount += 1;
        break;
    }

    const byDateEntry = dateMap.get(item.appointmentDate) ?? {
      date: item.appointmentDate,
      total: 0,
      completed: 0,
      cancelled: 0,
      noShow: 0,
    };
    byDateEntry.total += 1;
    if (item.status === 'COMPLETED') byDateEntry.completed += 1;
    if (item.status === 'CANCELLED') byDateEntry.cancelled += 1;
    if (item.status === 'NO_SHOW') byDateEntry.noShow += 1;
    dateMap.set(item.appointmentDate, byDateEntry);

    const bySpecialtyEntry = specialtyMap.get(item.specialtyId) ?? {
      specialtyId: item.specialtyId,
      specialtyCode: item.specialtyCode,
      specialtyName: item.specialtyName,
      total: 0,
      completed: 0,
      cancelled: 0,
      noShow: 0,
    };
    bySpecialtyEntry.total += 1;
    if (item.status === 'COMPLETED') bySpecialtyEntry.completed += 1;
    if (item.status === 'CANCELLED') bySpecialtyEntry.cancelled += 1;
    if (item.status === 'NO_SHOW') bySpecialtyEntry.noShow += 1;
    specialtyMap.set(item.specialtyId, bySpecialtyEntry);

    const byDoctorEntry = doctorMap.get(item.doctorId) ?? {
      doctorId: item.doctorId,
      doctorName: item.doctorName,
      specialtyId: item.specialtyId,
      specialtyName: item.specialtyName,
      total: 0,
      completed: 0,
      cancelled: 0,
      noShow: 0,
      completionRate: 0,
    };
    byDoctorEntry.total += 1;
    if (item.status === 'COMPLETED') byDoctorEntry.completed += 1;
    if (item.status === 'CANCELLED') byDoctorEntry.cancelled += 1;
    if (item.status === 'NO_SHOW') byDoctorEntry.noShow += 1;
    byDoctorEntry.completionRate = roundPercent(byDoctorEntry.completed, byDoctorEntry.total);
    doctorMap.set(item.doctorId, byDoctorEntry);
  }

  const aiInRange = aiLogs.filter((log) => {
    const logDate = log.createdAt.slice(0, 10);
    return logDate >= filter.fromDate && logDate <= filter.toDate;
  });

  const ai1Calls = aiInRange.filter((l) => l.featureType === 'SPECIALTY_SUGGESTION').length;
  const ai2Calls = aiInRange.filter((l) => l.featureType === 'RECORD_SUMMARY').length;
  const aiSuccessCalls = aiInRange.filter((l) => l.status === 'SUCCESS').length;
  const fallbackCount = aiInRange.filter((l) => l.status === 'FALLBACK').length;
  const failedCount = aiInRange.filter(
    (l) =>
      l.status === 'FAILED_TIMEOUT' ||
      l.status === 'FAILED_VALIDATION' ||
      l.status === 'FAILED_API',
  ).length;
  const emergencyTriggeredCount = aiInRange.filter((l) => l.isEmergencyTriggered).length;
  const avgLatencyMs =
    aiInRange.length > 0
      ? Math.round(aiInRange.reduce((acc, item) => acc + item.latencyMs, 0) / aiInRange.length)
      : 0;

  return {
    fromDate: filter.fromDate,
    toDate: filter.toDate,
    kpi: {
      totalAppointments,
      completedCount,
      cancelledCount,
      noShowCount,
      pendingCount,
      confirmedCount,
      checkedInCount,
      completionRate: roundPercent(completedCount, totalAppointments),
      cancellationRate: roundPercent(cancelledCount, totalAppointments),
      noShowRate: roundPercent(noShowCount, totalAppointments),
      newPatientsCount: newPatientIds.size,
    },
    byDate: Array.from(dateMap.values()).sort((a, b) => a.date.localeCompare(b.date)),
    bySpecialty: Array.from(specialtyMap.values()).sort((a, b) => b.total - a.total),
    byDoctor: Array.from(doctorMap.values()).sort((a, b) => b.total - a.total),
    aiMetrics: {
      totalCalls: aiInRange.length,
      ai1Calls,
      ai2Calls,
      jsonSuccessRate: roundPercent(aiSuccessCalls, aiInRange.length),
      fallbackCount,
      failedCount,
      emergencyTriggeredCount,
      avgLatencyMs,
    },
  };
}

export function getFallbackReportOverview(filter: ReportFilter): ReportOverviewResponse {
  return computeReportOverview(appointmentStore, aiAuditStore, filter);
}

export function exportFallbackReportCsv(
  filter: ReportFilter,
  reportType: ReportCsvType = 'APPOINTMENTS',
): ReportCsvExportResult {
  assertValidFilter(filter, '/api/v1/reports/export/csv');

  const filtered = filterAppointments(appointmentStore, filter);
  if (filtered.length > MAX_CSV_EXPORT_ROWS) {
    throw createApiError(
      400,
      'CSV_EXPORT_LIMIT_EXCEEDED',
      `Số dòng xuất (${filtered.length}) vượt quá giới hạn tối đa ${MAX_CSV_EXPORT_ROWS.toLocaleString('vi-VN')} dòng. Vui lòng thu hẹp khoảng thời gian lọc.`,
      '/api/v1/reports/export/csv',
    );
  }

  if (reportType === 'DOCTOR_SUMMARY') {
    const overview = computeReportOverview(appointmentStore, aiAuditStore, filter);
    return {
      fileName: `bao-cao-hieu-suat-bac-si_${filter.fromDate}_${filter.toDate}.csv`,
      content: buildDoctorSummaryCsv(overview.byDoctor),
      rowCount: overview.byDoctor.length,
      reportType,
    };
  }

  const rows: ReportCsvAppointmentRow[] = filtered.map((item) => ({
    appointmentCode: item.appointmentCode,
    appointmentDate: item.appointmentDate,
    timeSlotLabel: item.timeSlotLabel,
    patientCode: item.patientCode,
    patientName: item.patientName,
    specialtyName: item.specialtyName,
    doctorName: item.doctorName,
    status: item.status,
    createdAt: item.createdAt,
  }));

  return {
    fileName: `bao-cao-lich-kham_${filter.fromDate}_${filter.toDate}.csv`,
    content: buildAppointmentsCsv(rows),
    rowCount: rows.length,
    reportType,
  };
}

export function getFallbackAiAuditLogs(filter?: AiAuditLogFilter): AiAuditLogItem[] {
  const keyword = filter?.keyword?.trim().toLowerCase() ?? '';
  return aiAuditStore
    .filter((item) => {
      if (filter?.featureType && filter.featureType !== 'ALL' && item.featureType !== filter.featureType) {
        return false;
      }
      if (filter?.status && filter.status !== 'ALL' && item.status !== filter.status) {
        return false;
      }
      if (filter?.emergencyOnly && !item.isEmergencyTriggered) {
        return false;
      }
      if (keyword) {
        const haystack = [
          item.id,
          item.userName,
          item.modelName,
          item.inputHash,
          item.sanitizedInputPreview ?? '',
          item.outputJson ?? '',
        ]
          .join(' ')
          .toLowerCase();
        if (!haystack.includes(keyword)) return false;
      }
      return true;
    })
    .sort((a, b) => b.createdAt.localeCompare(a.createdAt));
}

export function getFallbackSystemAuditLogs(keyword?: string): SystemAuditLogItem[] {
  const q = keyword?.trim().toLowerCase() ?? '';
  return systemAuditStore
    .filter((item) => {
      if (!q) return true;
      const haystack = [
        item.actorName,
        item.action,
        item.targetEntity,
        item.targetId ?? '',
        item.details ?? '',
        item.ipAddress ?? '',
      ]
        .join(' ')
        .toLowerCase();
      return haystack.includes(q);
    })
    .sort((a, b) => b.createdAt.localeCompare(a.createdAt));
}
