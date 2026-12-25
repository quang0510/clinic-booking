import {
  AlertOctagon,
  AlertTriangle,
  ArrowRight,
  CalendarPlus,
  CheckCircle2,
  HelpCircle,
  Info,
  PhoneCall,
  RotateCcw,
  Search,
  ShieldAlert,
  Sparkles,
  Stethoscope,
} from 'lucide-react';
import { useEffect, useMemo, useState, type FormEvent } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { aiApi } from '../../api/aiApi';
import { clinicApi } from '../../api/clinicApi';
import { AlertBanner } from '../../components/AlertBanner';
import {
  MANDATORY_AI_DISCLAIMER,
  type SpecialtySuggestionResponse,
  type SuggestedSpecialtyItem,
  type SymptomSeverity,
} from '../../types/ai';
import type { Specialty } from '../../types/clinic';
import { normalizeApiError } from '../../utils/errorHandler';
import { validateSymptomSuggestionForm } from '../../utils/validation';

const MAX_SYMPTOM_LENGTH = 1000;

const DURATION_PRESETS = ['Hôm nay', '2–3 ngày', 'Khoảng 1 tuần', 'Trên 2 tuần'];

const SEVERITY_OPTIONS: Array<{ value: SymptomSeverity; label: string }> = [
  { value: 'MILD', label: 'Nhẹ — Hơi khó chịu, vẫn sinh hoạt bình thường' },
  { value: 'MODERATE', label: 'Trung bình — Ảnh hưởng sinh hoạt hằng ngày' },
  { value: 'SEVERE', label: 'Nặng — Đau hoặc khó chịu nhiều' },
];

const SAMPLE_SYMPTOMS = [
  'Tôi bị đau âm ỉ vùng thượng vị 3 ngày nay, hay ợ chua sau ăn tối.',
  'Tôi bị đau rát họng, nghẹt mũi và ù tai 4 ngày nay.',
  'Da hai cánh tay nổi mẩn đỏ, ngứa nhiều về đêm sau khi ăn hải sản.',
];

function formatConfidencePercent(confidence: number): number {
  const clamped = Math.min(1, Math.max(0, Number.isFinite(confidence) ? confidence : 0));
  return Math.round(clamped * 100);
}

function getConfidenceTone(percent: number): 'high' | 'medium' | 'low' {
  if (percent >= 80) return 'high';
  if (percent >= 60) return 'medium';
  return 'low';
}

export function AiTriagePage() {
  const navigate = useNavigate();

  const [symptoms, setSymptoms] = useState('');
  const [duration, setDuration] = useState('');
  const [severity, setSeverity] = useState<SymptomSeverity | ''>('');

  const [specialties, setSpecialties] = useState<Specialty[]>([]);
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({});
  const [apiError, setApiError] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState(false);

  const [result, setResult] = useState<SpecialtySuggestionResponse | null>(null);
  const [analyzedSymptoms, setAnalyzedSymptoms] = useState('');
  const [isPreviewFallback, setIsPreviewFallback] = useState(false);

  useEffect(() => {
    let active = true;
    clinicApi
      .getSpecialties()
      .then((res) => {
        if (!active) return;
        setSpecialties(res.data.filter((item) => item.isActive));
      })
      .catch(() => {
        // Không chặn luồng gợi ý AI nếu tải danh mục chuyên khoa phụ trợ gặp lỗi
      });

    return () => {
      active = false;
    };
  }, []);

  const specialtyByCode = useMemo(() => {
    const map = new Map<string, Specialty>();
    for (const sp of specialties) {
      map.set(sp.code.toUpperCase(), sp);
    }
    return map;
  }, [specialties]);

  const charCount = symptoms.length;
  const isNearLimit = charCount >= 900;

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (submitting) return;

    const payload = {
      symptoms,
      duration: duration || undefined,
      severity: severity || undefined,
    };

    const validationErrors = validateSymptomSuggestionForm(payload);
    if (Object.keys(validationErrors).length > 0) {
      setFieldErrors(validationErrors);
      return;
    }

    setFieldErrors({});
    setApiError(null);
    setSubmitting(true);

    try {
      const response = await aiApi.suggestSpecialty(payload);
      setResult(response.data);
      setAnalyzedSymptoms(symptoms.trim());
      setIsPreviewFallback(response.isFallback);
    } catch (error) {
      const normalized = normalizeApiError(error);
      if (Object.keys(normalized.fieldErrors).length > 0) {
        setFieldErrors(normalized.fieldErrors);
      }
      setApiError(normalized.message);
    } finally {
      setSubmitting(false);
    }
  }

  function handleReset() {
    setSymptoms('');
    setDuration('');
    setSeverity('');
    setFieldErrors({});
    setApiError(null);
    setResult(null);
    setAnalyzedSymptoms('');
    setIsPreviewFallback(false);
  }

  function handleBookSuggestedSpecialty(item: SuggestedSpecialtyItem) {
    const matchedSpecialty = specialtyByCode.get(item.specialtyCode.toUpperCase());
    const params = new URLSearchParams();
    if (matchedSpecialty) {
      params.set('specialtyId', String(matchedSpecialty.id));
    }
    params.set('specialtyCode', item.specialtyCode);
    if (result?.sessionId) {
      params.set('aiSessionId', result.sessionId);
    }

    const symptomsToCarry = analyzedSymptoms || symptoms.trim();

    navigate(`/patient/booking?${params.toString()}`, {
      state: {
        specialtyId: matchedSpecialty?.id,
        specialtyCode: item.specialtyCode,
        specialtyName: matchedSpecialty?.name ?? item.specialtyName,
        symptoms: symptomsToCarry,
        aiSessionId: result?.sessionId,
      },
    });
  }

  const activeDisclaimer = result?.disclaimer || MANDATORY_AI_DISCLAIMER;

  return (
    <div className="ai-triage-stack">
      {/* Header giới thiệu màn hình SCR-03 */}
      <section className="card ai-triage-hero">
        <div className="ai-triage-hero-top">
          <span className="badge badge-primary">
            <Sparkles size={14} aria-hidden="true" />
            SCR-03 • Trợ lý AI Phân luồng Chuyên khoa
          </span>
          {isPreviewFallback && (
            <span
              className="badge badge-primary"
              title="Tự động chuyển sang Spring AI thật khi endpoint /api/v1/ai/suggest-specialty sẵn sàng"
            >
              Chế độ xem trước an toàn
            </span>
          )}
        </div>
        <h1 className="ai-triage-title">Trợ lý AI Gợi ý chuyên khoa từ triệu chứng</h1>
        <p className="ai-triage-subtitle">
          Mô tả các triệu chứng bạn đang gặp phải bằng tiếng Việt tự nhiên. Hệ thống AI sẽ gợi ý
          1–3 chuyên khoa phù hợp tại phòng khám để bạn đặt lịch đúng bác sĩ nhanh hơn.
        </p>

        <div className="ai-privacy-notice">
          <ShieldAlert size={16} aria-hidden="true" />
          <span>
            <strong>Bảo vệ dữ liệu cá nhân (BR-21):</strong> Vui lòng không nhập họ tên, số điện
            thoại, email hoặc số CCCD vào ô mô tả triệu chứng. Hệ thống chỉ hỗ trợ định hướng
            chuyên khoa, <strong>tuyệt đối không chẩn đoán bệnh hay kê đơn thuốc</strong>.
          </span>
        </div>
      </section>

      <div className="ai-triage-layout">
        {/* Cột trái: Form nhập triệu chứng */}
        <section className="card ai-form-card" aria-labelledby="ai-form-heading">
          <h2 id="ai-form-heading" className="section-title">
            Thông tin triệu chứng
          </h2>

          <form className="form-stack" onSubmit={handleSubmit} noValidate>
            <div className="form-field">
              <div className="ai-label-row">
                <label htmlFor="ai-symptoms-input" className="form-label">
                  Mô tả triệu chứng của bạn <span className="form-required">*</span>
                </label>
                <span
                  className={`ai-char-counter ${isNearLimit ? 'is-warning' : ''}`}
                  aria-live="polite"
                >
                  {charCount}/{MAX_SYMPTOM_LENGTH}
                </span>
              </div>

              <textarea
                id="ai-symptoms-input"
                rows={5}
                maxLength={MAX_SYMPTOM_LENGTH}
                className={`form-input ai-textarea ${fieldErrors.symptoms ? 'is-invalid' : ''}`}
                placeholder="Ví dụ: Tôi bị đau âm ỉ vùng thượng vị 3 ngày nay, hay ợ chua sau ăn tối..."
                value={symptoms}
                onChange={(e) => {
                  setSymptoms(e.target.value);
                  if (fieldErrors.symptoms) {
                    setFieldErrors((prev) => ({ ...prev, symptoms: '' }));
                  }
                }}
                disabled={submitting}
              />

              {fieldErrors.symptoms ? (
                <p className="field-error" role="alert">
                  {fieldErrors.symptoms}
                </p>
              ) : (
                <p className="field-hint">
                  Nhập từ 10 đến 1.000 ký tự (vị trí khó chịu, tính chất triệu chứng, dấu hiệu đi
                  kèm).
                </p>
              )}

              <div className="ai-sample-chips" aria-label="Ví dụ mô tả triệu chứng mẫu">
                <span className="ai-sample-label">Ví dụ nhanh:</span>
                {SAMPLE_SYMPTOMS.map((sample) => (
                  <button
                    key={sample}
                    type="button"
                    className="ai-sample-chip"
                    disabled={submitting}
                    onClick={() => {
                      setSymptoms(sample);
                      setFieldErrors((prev) => ({ ...prev, symptoms: '' }));
                    }}
                  >
                    {sample}
                  </button>
                ))}
              </div>
            </div>

            <div className="ai-meta-grid">
              <div className="form-field">
                <label htmlFor="ai-duration-input" className="form-label">
                  Thời gian khởi phát (tùy chọn)
                </label>
                <input
                  id="ai-duration-input"
                  type="text"
                  maxLength={100}
                  className={`form-input ${fieldErrors.duration ? 'is-invalid' : ''}`}
                  placeholder="VD: 3 ngày, 2 tuần..."
                  value={duration}
                  onChange={(e) => {
                    setDuration(e.target.value);
                    if (fieldErrors.duration) {
                      setFieldErrors((prev) => ({ ...prev, duration: '' }));
                    }
                  }}
                  disabled={submitting}
                />
                {fieldErrors.duration && (
                  <p className="field-error" role="alert">
                    {fieldErrors.duration}
                  </p>
                )}
                <div className="ai-preset-row">
                  {DURATION_PRESETS.map((preset) => (
                    <button
                      key={preset}
                      type="button"
                      className={`ai-preset-btn ${duration === preset ? 'is-active' : ''}`}
                      disabled={submitting}
                      onClick={() => setDuration(preset)}
                    >
                      {preset}
                    </button>
                  ))}
                </div>
              </div>

              <div className="form-field">
                <label htmlFor="ai-severity-select" className="form-label">
                  Mức độ khó chịu (tùy chọn)
                </label>
                <select
                  id="ai-severity-select"
                  className="form-input"
                  value={severity}
                  onChange={(e) => setSeverity(e.target.value as SymptomSeverity | '')}
                  disabled={submitting}
                >
                  <option value="">-- Chọn mức độ --</option>
                  {SEVERITY_OPTIONS.map((opt) => (
                    <option key={opt.value} value={opt.value}>
                      {opt.label}
                    </option>
                  ))}
                </select>
              </div>
            </div>

            <div className="ai-form-actions">
              <button type="submit" className="btn btn-primary" disabled={submitting}>
                {submitting ? (
                  <>
                    <span className="spinner" aria-hidden="true" />
                    <span>Đang phân tích triệu chứng...</span>
                  </>
                ) : (
                  <>
                    <Sparkles size={16} aria-hidden="true" />
                    <span>Phân tích & Gợi ý chuyên khoa</span>
                  </>
                )}
              </button>

              {(symptoms || duration || severity || result || apiError) && (
                <button
                  type="button"
                  className="btn btn-secondary"
                  onClick={handleReset}
                  disabled={submitting}
                >
                  <RotateCcw size={15} aria-hidden="true" />
                  <span>Nhập lại</span>
                </button>
              )}
            </div>
          </form>
        </section>

        {/* Cột phải: Kết quả phân tích & Guardrails an toàn */}
        <section className="ai-result-column" aria-live="polite" aria-labelledby="ai-result-heading">
          <h2 id="ai-result-heading" className="sr-only">
            Kết quả gợi ý chuyên khoa từ AI
          </h2>

          {/* 1. Banner đỏ khẩn cấp 115 ở trên cùng khi isEmergency = true (FR-AI1-01 AC-2) */}
          {result?.isEmergency && (
            <div
              className="ai-emergency-banner"
              role="alert"
              data-testid="ai-emergency-banner"
            >
              <div className="ai-emergency-icon" aria-hidden="true">
                <AlertOctagon size={28} />
              </div>
              <div className="ai-emergency-body">
                <p className="ai-emergency-title">
                  CẢNH BÁO Y TẾ KHẨN CẤP — GỌI NGAY CẤP CỨU 115!
                </p>
                <p className="ai-emergency-text">
                  {result.emergencyAdvice ||
                    'Triệu chứng có dấu hiệu nguy hiểm tính mạng. Vui lòng gọi cấp cứu 115 hoặc đến ngay khoa Cấp cứu bệnh viện gần nhất, KHÔNG chờ đặt lịch khám thông thường.'}
                </p>
                <div className="ai-emergency-actions">
                  <a href="tel:115" className="btn ai-btn-emergency">
                    <PhoneCall size={16} aria-hidden="true" />
                    <span>Gọi cấp cứu 115 ngay</span>
                  </a>
                </div>
              </div>
            </div>
          )}

          {/* 2. Khung cảnh báo tham khảo bắt buộc (Disclaimer - BR-20, KHÔNG cho phép đóng/ẩn) */}
          <div
            className="ai-disclaimer-box"
            data-testid="ai-mandatory-disclaimer"
            role="note"
            aria-label="Cảnh báo tham khảo y tế bắt buộc"
          >
            <AlertTriangle size={20} className="ai-disclaimer-icon" aria-hidden="true" />
            <div>
              <p className="ai-disclaimer-title">Lưu ý y khoa bắt buộc (Chỉ mang tính tham khảo)</p>
              <p className="ai-disclaimer-text">{activeDisclaimer}</p>
            </div>
          </div>

          {/* 3. Xử lý lỗi API / Rate limit 429 / Timeout (Graceful Degradation - NFR-09) */}
          {apiError && (
            <div className="card ai-fallback-error-card">
              <AlertBanner variant="error" title="Không thể thực hiện gợi ý AI lúc này">
                {apiError}
              </AlertBanner>
              <p className="field-hint">
                Sự cố từ Trợ lý AI không ảnh hưởng đến việc đặt lịch khám. Bạn vẫn có thể tự chọn
                chuyên khoa và bác sĩ trực tiếp bên dưới:
              </p>
              <div className="ai-fallback-links">
                <Link to="/" className="btn btn-primary">
                  <Search size={16} aria-hidden="true" />
                  <span>Tự chọn bác sĩ & chuyên khoa</span>
                </Link>
                <Link to="/patient/booking" className="btn btn-secondary">
                  <CalendarPlus size={16} aria-hidden="true" />
                  <span>Mở trang Đặt lịch khám</span>
                </Link>
              </div>
            </div>
          )}

          {/* 4. Trạng thái Loading */}
          {submitting && (
            <div className="card ai-loading-card" aria-busy="true">
              <div className="skeleton-line skeleton-title" />
              <div className="skeleton-line skeleton-text" />
              <div className="skeleton-line skeleton-text short" />
              <p className="field-hint">
                Hệ thống đang ẩn danh thông tin cá nhân và đối chiếu danh mục chuyên khoa đang hoạt
                động...
              </p>
            </div>
          )}

          {/* 5. Trạng thái Empty ban đầu khi chưa gửi phân tích */}
          {!submitting && !result && !apiError && (
            <div className="card empty-state">
              <Stethoscope size={36} className="empty-state-icon" aria-hidden="true" />
              <h3>Sẵn sàng hỗ trợ phân luồng chuyên khoa</h3>
              <p>
                Hãy nhập triệu chứng ở khung bên trái và nhấn{' '}
                <strong>Phân tích & Gợi ý chuyên khoa</strong> để nhận danh sách chuyên khoa phù
                hợp kèm mức độ tương thích tham khảo.
              </p>
            </div>
          )}

          {/* 6. Kết quả từ AI */}
          {!submitting && result && (
            <div className="ai-results-stack">
              {result.fallbackUsed && (
                <AlertBanner
                  variant="warning"
                  title="Trợ lý AI đang tạm thời gián đoạn — Hiển thị gợi ý an toàn mặc định"
                >
                  Trợ lý AI tạm thời gián đoạn, bạn có thể chọn chuyên khoa{' '}
                  <strong>Nội Tổng quát</strong> bên dưới để khám sàng lọc ban đầu hoặc tự tìm
                  chuyên khoa phù hợp.
                </AlertBanner>
              )}

              {result.isOffTopic ? (
                <div className="card ai-offtopic-card">
                  <AlertBanner variant="warning" title="Nội dung nằm ngoài phạm vi tư vấn triệu chứng">
                    Vui lòng chỉ nhập mô tả triệu chứng sức khỏe để hệ thống gợi ý chuyên khoa phù
                    hợp. Hệ thống không thực hiện kê đơn thuốc, chẩn đoán bệnh hoặc yêu cầu ngoài y
                    tế.
                  </AlertBanner>
                  <div>
                    <Link to="/" className="btn btn-secondary">
                      <Search size={15} aria-hidden="true" />
                      <span>Xem danh sách toàn bộ chuyên khoa</span>
                    </Link>
                  </div>
                </div>
              ) : (
                <>
                  {result.suggestedSpecialties.length > 0 ? (
                    <div className="ai-specialty-list">
                      {result.suggestedSpecialties.map((item, index) => {
                        const percent = formatConfidencePercent(item.confidence);
                        const tone = getConfidenceTone(percent);
                        const matchedSpecialty = specialtyByCode.get(
                          item.specialtyCode.toUpperCase(),
                        );

                        return (
                          <article key={item.specialtyCode} className="card ai-specialty-card">
                            <div className="ai-specialty-head">
                              <div>
                                <div className="ai-specialty-badges">
                                  <span className="badge badge-primary">
                                    Gợi ý #{index + 1}
                                  </span>
                                  <span className="ai-specialty-code">{item.specialtyCode}</span>
                                </div>
                                <h3 className="ai-specialty-name">
                                  {matchedSpecialty?.name ?? item.specialtyName}
                                </h3>
                              </div>

                              <div className={`ai-confidence-pill tone-${tone}`}>
                                <span className="ai-confidence-label">Độ tin cậy</span>
                                <strong className="ai-confidence-value">{percent}%</strong>
                              </div>
                            </div>

                            {/* Thanh tiến trình độ tin cậy (%) */}
                            <div
                              className="ai-progress-track"
                              role="progressbar"
                              aria-label={`Độ tin cậy gợi ý ${item.specialtyName}`}
                              aria-valuenow={percent}
                              aria-valuemin={0}
                              aria-valuemax={100}
                            >
                              <div
                                className={`ai-progress-fill tone-${tone}`}
                                style={{ width: `${percent}%` }}
                              />
                            </div>

                            <p className="ai-specialty-reason">{item.reason}</p>

                            {result.isEmergency && (
                              <p
                                className="field-error"
                                role="note"
                                style={{ marginBottom: 8, fontWeight: 500 }}
                              >
                                Lưu ý: Ưu tiên gọi cấp cứu 115 ngay lập tức. Chỉ đặt lịch hẹn khám
                                thông thường khi bác sĩ xác nhận tình trạng đã ổn định.
                              </p>
                            )}

                            <div className="ai-specialty-actions">
                              <button
                                type="button"
                                className={result.isEmergency ? 'btn btn-secondary' : 'btn btn-primary'}
                                onClick={() => handleBookSuggestedSpecialty(item)}
                              >
                                <CalendarPlus size={16} aria-hidden="true" />
                                <span>
                                  {result.isEmergency
                                    ? 'Đặt lịch chuyên khoa này (khi đã ổn định)'
                                    : 'Đặt lịch chuyên khoa này'}
                                </span>
                                <ArrowRight size={15} aria-hidden="true" />
                              </button>

                              {matchedSpecialty && (
                                <Link
                                  to={`/?specialtyId=${matchedSpecialty.id}`}
                                  className="btn btn-secondary"
                                >
                                  <span>Xem bác sĩ khoa này</span>
                                </Link>
                              )}
                            </div>
                          </article>
                        );
                      })}
                    </div>
                  ) : (
                    <div className="card empty-state">
                      <Info size={32} className="empty-state-icon" aria-hidden="true" />
                      <h3>Chưa xác định được chuyên khoa cụ thể</h3>
                      <p>
                        Triệu chứng hiện tại khá chung chung. Bạn có thể bổ sung thêm chi tiết hoặc
                        đặt khám <strong>Nội Tổng quát</strong> để bác sĩ thăm khám ban đầu.
                      </p>
                      <Link to="/" className="btn btn-primary">
                        <span>Tự chọn bác sĩ & chuyên khoa</span>
                      </Link>
                    </div>
                  )}

                  {/* Câu hỏi gợi ý làm rõ triệu chứng (Alternative Flow A1) */}
                  {(result.needsMoreInfo || result.followUpQuestions.length > 0) &&
                    result.followUpQuestions.length > 0 && (
                      <div className="card ai-followup-card">
                        <div className="ai-followup-header">
                          <HelpCircle size={18} aria-hidden="true" />
                          <h3>Gợi ý thông tin bổ sung để chuẩn bị khi gặp bác sĩ</h3>
                        </div>
                        <ul className="ai-followup-list">
                          {result.followUpQuestions.map((question) => (
                            <li key={question}>
                              <CheckCircle2 size={15} aria-hidden="true" />
                              <span>{question}</span>
                            </li>
                          ))}
                        </ul>
                      </div>
                    )}
                </>
              )}
            </div>
          )}
        </section>
      </div>
    </div>
  );
}
