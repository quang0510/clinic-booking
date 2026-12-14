export type SymptomSeverity = 'MILD' | 'MODERATE' | 'SEVERE';

export const MANDATORY_AI_DISCLAIMER =
  'Kết quả gợi ý từ AI chỉ mang tính chất tham khảo, KHÔNG thay thế chẩn đoán y khoa của bác sĩ. Vui lòng thăm khám trực tiếp để được bác sĩ chuyên khoa đánh giá chính xác.';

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
