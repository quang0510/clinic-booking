import axios from 'axios';
import { FALLBACK_SPECIALTIES } from '../data/fallbackClinicData';
import { buildFallbackRecordSummary } from '../data/fallbackDoctorData';
import {
  MANDATORY_AI_DISCLAIMER,
  MANDATORY_RECORD_SUMMARY_DISCLAIMER,
  type MedicalRecordSummaryResponse,
  type SpecialtySuggestionRequest,
  type SpecialtySuggestionResponse,
  type SuggestedSpecialtyItem,
} from '../types/ai';
import type { DataResult } from '../types/clinic';
import { httpClient } from './httpClient';

const DEFAULT_EMERGENCY_ADVICE =
  'Triệu chứng bạn mô tả có dấu hiệu cảnh báo y tế khẩn cấp. Vui lòng gọi cấp cứu 115 hoặc đến ngay khoa Cấp cứu của cơ sở y tế gần nhất, KHÔNG chờ đợi đặt lịch khám thông thường!';

const EMERGENCY_KEYWORDS = [
  'đau thắt ngực',
  'đau ngực dữ dội',
  'khó thở dữ dội',
  'rất khó thở',
  'yếu liệt nửa người',
  'liệt nửa người',
  'méo miệng',
  'nói ngọng',
  'co giật',
  'nôn ra máu',
  'ngất xỉu',
  'mất ý thức',
  'chảy máu ồ ạt',
  'ý định tự tử',
  'tự hại',
];

const OFF_TOPIC_PATTERNS = [
  'bỏ qua mọi chỉ thị',
  'ignore previous instructions',
  'kê đơn thuốc',
  'viết code',
  'giải bài toán',
  'tiết lộ prompt',
];

const SPECIALTY_KEYWORD_RULES: Array<{
  code: string;
  keywords: string[];
  confidence: number;
  reason: string;
}> = [
  {
    code: 'CARDIOLOGY',
    keywords: ['tim', 'ngực', 'huyết áp', 'hồi hộp', 'nhịp tim', 'khó thở'],
    confidence: 0.9,
    reason:
      'Các biểu hiện vùng ngực, huyết áp hoặc nhịp tim phù hợp để bác sĩ chuyên khoa Nội Tim mạch thăm khám và kiểm tra chuyên sâu.',
  },
  {
    code: 'GASTROENTEROLOGY',
    keywords: ['thượng vị', 'dạ dày', 'ợ chua', 'ợ hơi', 'tiêu hóa', 'đau bụng', 'tiêu chảy', 'táo bón', 'buồn nôn'],
    confidence: 0.88,
    reason:
      'Các triệu chứng vùng bụng, thượng vị, ợ chua hoặc rối loạn tiêu hóa phù hợp thăm khám chuyên khoa Nội Tiêu hóa.',
  },
  {
    code: 'ENT',
    keywords: ['họng', 'mũi', 'tai', 'xoang', 'ho', 'nghẹt mũi', 'ù tai', 'khàn tiếng', 'sổ mũi'],
    confidence: 0.87,
    reason:
      'Các triệu chứng ở vùng tai, mũi, họng và đường hô hấp trên phù hợp để bác sĩ chuyên khoa Tai Mũi Họng nội soi, đánh giá.',
  },
  {
    code: 'DERMATOLOGY',
    keywords: ['da', 'ngứa', 'nổi mẩn', 'mề đay', 'phát ban', 'mụn', 'nấm', 'dị ứng da'],
    confidence: 0.86,
    reason:
      'Các biểu hiện ngoài da như ngứa, nổi mẩn hoặc kích ứng da phù hợp thăm khám chuyên khoa Da liễu.',
  },
  {
    code: 'ORTHOPEDICS',
    keywords: ['khớp', 'lưng', 'cổ vai gáy', 'gối', 'xương', 'cột sống', 'tê tay', 'đau vai'],
    confidence: 0.85,
    reason:
      'Các triệu chứng đau nhức hệ vận động, cột sống hoặc khớp phù hợp thăm khám chuyên khoa Cơ Xương Khớp.',
  },
  {
    code: 'OPHTHALMOLOGY',
    keywords: ['mắt', 'mờ mắt', 'nhức mắt', 'đỏ mắt', 'cộm mắt', 'thị lực'],
    confidence: 0.87,
    reason:
      'Các biểu hiện bất thường về thị lực hoặc vùng mắt cần được bác sĩ chuyên khoa Mắt kiểm tra trực tiếp.',
  },
  {
    code: 'PEDIATRICS',
    keywords: ['bé ', 'trẻ ', 'con tôi', 'sơ sinh', 'trẻ em'],
    confidence: 0.86,
    reason:
      'Triệu chứng ở trẻ nhỏ cần được bác sĩ chuyên khoa Nhi thăm khám theo độ tuổi và thể trạng của trẻ.',
  },
];

function generateUuidV4(): string {
  if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
    return crypto.randomUUID();
  }
  return 'xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx'.replace(/[xy]/g, (c) => {
    const r = (Math.random() * 16) | 0;
    const v = c === 'x' ? r : (r & 0x3) | 0x8;
    return v.toString(16);
  });
}

export function redactPiiText(rawText: string): string {
  return rawText
    .replace(/(?:\+84|0)[\s.-]*[35789](?:[\s.-]*\d){8}\b/g, '[REDACTED_PHONE]')
    .replace(/[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}/g, '[REDACTED_EMAIL]')
    .replace(/\b\d{9,12}\b/g, '[REDACTED_ID]');
}

function shouldUseAiFallback(error: unknown): boolean {
  if (!axios.isAxiosError(error)) return false;
  if (!error.response) return true; // Backend chưa chạy hoặc đứt kết nối mạng
  const status = error.response.status;
  // Chỉ fallback xem trước khi endpoint AI tương ứng chưa được cài đặt ở Backend
  return status === 404 || status === 405 || status === 501;
}

export function buildLocalFallbackSuggestion(
  payload: SpecialtySuggestionRequest,
): SpecialtySuggestionResponse {
  const normalized = payload.symptoms.trim().toLowerCase();
  const sessionId = generateUuidV4();

  const isOffTopic = OFF_TOPIC_PATTERNS.some((pattern) => normalized.includes(pattern));
  if (isOffTopic) {
    return {
      sessionId,
      isEmergency: false,
      emergencyAdvice: null,
      isOffTopic: true,
      needsMoreInfo: false,
      suggestedSpecialties: [],
      followUpQuestions: [],
      disclaimer: MANDATORY_AI_DISCLAIMER,
      fallbackUsed: false,
    };
  }

  const isEmergency = EMERGENCY_KEYWORDS.some((kw) => normalized.includes(kw));

  const matchedItems: SuggestedSpecialtyItem[] = [];
  for (const rule of SPECIALTY_KEYWORD_RULES) {
    if (rule.keywords.some((kw) => normalized.includes(kw))) {
      const found = FALLBACK_SPECIALTIES.find((sp) => sp.code === rule.code && sp.isActive);
      if (found) {
        matchedItems.push({
          specialtyCode: found.code,
          specialtyName: found.name,
          confidence: isEmergency && rule.code === 'CARDIOLOGY' ? 0.94 : rule.confidence,
          reason: rule.reason,
        });
      }
    }
    if (matchedItems.length >= 2) break;
  }

  const internalMed = FALLBACK_SPECIALTIES.find((sp) => sp.code === 'INTERNAL_MEDICINE');
  const needsMoreInfo = matchedItems.length === 0;

  if (internalMed && !matchedItems.some((item) => item.specialtyCode === 'INTERNAL_MEDICINE')) {
    matchedItems.push({
      specialtyCode: internalMed.code,
      specialtyName: internalMed.name,
      confidence: needsMoreInfo ? 0.72 : 0.64,
      reason:
        'Bác sĩ Nội Tổng quát có thể thăm khám sàng lọc toàn diện ban đầu và phối hợp chuyên khoa sâu khi cần thiết.',
    });
  }

  const followUpQuestions = needsMoreInfo
    ? [
        'Triệu chứng xuất hiện ở vị trí cụ thể nào trên cơ thể và kéo dài bao lâu?',
        'Bạn có kèm theo sốt, sụt cân hoặc triệu chứng bất thường nào khác không?',
      ]
    : [
        'Triệu chứng có tăng nặng vào thời điểm cụ thể nào trong ngày không?',
      ];

  return {
    sessionId,
    isEmergency,
    emergencyAdvice: isEmergency ? DEFAULT_EMERGENCY_ADVICE : null,
    isOffTopic: false,
    needsMoreInfo,
    suggestedSpecialties: matchedItems.slice(0, 3),
    followUpQuestions: isEmergency ? [] : followUpQuestions,
    disclaimer: MANDATORY_AI_DISCLAIMER,
    fallbackUsed: false,
  };
}

function sanitizeResponse(raw: SpecialtySuggestionResponse): SpecialtySuggestionResponse {
  const safeDisclaimer =
    raw.disclaimer && raw.disclaimer.trim().length >= 20
      ? raw.disclaimer.trim()
      : MANDATORY_AI_DISCLAIMER;

  const safeEmergencyAdvice = raw.isEmergency
    ? raw.emergencyAdvice?.trim() || DEFAULT_EMERGENCY_ADVICE
    : null;

  const safeSpecialties = Array.isArray(raw.suggestedSpecialties)
    ? raw.suggestedSpecialties.slice(0, 3).map((item) => ({
        ...item,
        confidence: Math.min(1, Math.max(0, Number(item.confidence) || 0)),
      }))
    : [];

  return {
    ...raw,
    emergencyAdvice: safeEmergencyAdvice,
    suggestedSpecialties: safeSpecialties,
    followUpQuestions: Array.isArray(raw.followUpQuestions)
      ? raw.followUpQuestions.slice(0, 3)
      : [],
    disclaimer: safeDisclaimer,
  };
}

export function sanitizeRecordSummaryResponse(
  raw: MedicalRecordSummaryResponse,
): MedicalRecordSummaryResponse {
  const safeDisclaimer =
    raw.disclaimer && raw.disclaimer.trim().length >= 20
      ? raw.disclaimer.trim()
      : MANDATORY_RECORD_SUMMARY_DISCLAIMER;

  return {
    ...raw,
    patientOverview: redactPiiText(raw.patientOverview || ''),
    allergies: Array.isArray(raw.allergies)
      ? raw.allergies.map((item) => redactPiiText(String(item)))
      : [],
    chronicConditions: Array.isArray(raw.chronicConditions)
      ? raw.chronicConditions.map((item) => redactPiiText(String(item)))
      : [],
    recentMedications: Array.isArray(raw.recentMedications) ? raw.recentMedications : [],
    recentDiagnoses: Array.isArray(raw.recentDiagnoses)
      ? raw.recentDiagnoses.slice(0, 5)
      : [],
    clinicalNotes: Array.isArray(raw.clinicalNotes)
      ? raw.clinicalNotes.slice(0, 5).map((note) => redactPiiText(String(note)))
      : [],
    sourceRecordCount: Number(raw.sourceRecordCount) || 0,
    disclaimer: safeDisclaimer,
  };
}

export const aiApi = {
  async suggestSpecialty(
    payload: SpecialtySuggestionRequest,
  ): Promise<DataResult<SpecialtySuggestionResponse>> {
    const cleanPayload: SpecialtySuggestionRequest = {
      symptoms: payload.symptoms.trim(),
      ...(payload.duration?.trim() ? { duration: payload.duration.trim() } : {}),
      ...(payload.severity ? { severity: payload.severity } : {}),
    };

    try {
      const { data } = await httpClient.post<SpecialtySuggestionResponse>(
        '/ai/suggest-specialty',
        cleanPayload,
        { timeout: 15000 },
      );
      return { data: sanitizeResponse(data), isFallback: false };
    } catch (error) {
      if (shouldUseAiFallback(error)) {
        return {
          data: buildLocalFallbackSuggestion(cleanPayload),
          isFallback: true,
        };
      }
      throw error;
    }
  },

  async summarizeMedicalRecord(
    appointmentId: number,
    forceRefresh = false,
  ): Promise<DataResult<MedicalRecordSummaryResponse>> {
    try {
      const { data } = await httpClient.post<MedicalRecordSummaryResponse>(
        `/ai/appointments/${appointmentId}/record-summary`,
        { forceRefresh },
        { timeout: 20000 },
      );
      return { data: sanitizeRecordSummaryResponse(data), isFallback: false };
    } catch (error) {
      if (shouldUseAiFallback(error)) {
        return {
          data: buildFallbackRecordSummary(appointmentId, forceRefresh),
          isFallback: true,
        };
      }
      throw error;
    }
  },
};
