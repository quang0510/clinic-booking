export type SymptomSeverity = 'MILD' | 'MODERATE' | 'SEVERE';

export const MANDATORY_AI_DISCLAIMER =
  'Kết quả gợi ý từ AI chỉ mang tính chất tham khảo, KHÔNG thay thế chẩn đoán y khoa của bác sĩ. Vui lòng thăm khám trực tiếp để được bác sĩ chuyên khoa đánh giá chính xác.';

export const MANDATORY_RECORD_SUMMARY_DISCLAIMER =
  'Bản tóm tắt được AI tổng hợp tự động từ lịch sử khám nhằm hỗ trợ tham khảo nhanh. Bác sĩ cần đối chiếu trực tiếp với hồ sơ bệnh án gốc trước khi ra quyết định lâm sàng.';

export interface SpecialtySuggestionRequest {
  symptoms: string;
  duration?: string;
  severity?: SymptomSeverity;
}

export interface SuggestedSpecialtyItem {
  specialtyCode: string;
  specialtyName: string;
  confidence: number; // 0.0 - 1.0
  reason: string;
}

export interface SpecialtySuggestionResponse {
  sessionId: string;
  isEmergency: boolean;
  emergencyAdvice: string | null;
  isOffTopic: boolean;
  needsMoreInfo: boolean;
  suggestedSpecialties: SuggestedSpecialtyItem[];
  followUpQuestions: string[];
  disclaimer: string;
  fallbackUsed: boolean;
}

export interface MedicalRecordSummaryRequest {
  forceRefresh?: boolean;
}

export interface RecentMedicationItem {
  medicineName: string;
  dosage: string;
  prescribedDate: string; // YYYY-MM-DD
}

export interface RecentDiagnosisItem {
  visitDate: string; // YYYY-MM-DD
  specialty: string;
  diagnosis: string;
}

export interface MedicalRecordSummaryResponse {
  summaryId: string;
  generatedAt: string;
  fromCache: boolean;
  patientOverview: string;
  allergies: string[];
  chronicConditions: string[];
  recentMedications: RecentMedicationItem[];
  recentDiagnoses: RecentDiagnosisItem[];
  clinicalNotes: string[];
  sourceRecordCount: number;
  disclaimer: string;
}
