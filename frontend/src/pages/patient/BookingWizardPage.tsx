import {
  ArrowLeft,
  ArrowRight,
  Award,
  Building2,
  Calendar,
  CalendarCheck,
  CheckCircle2,
  Clock,
  FileText,
  Lock,
  Printer,
  RefreshCw,
  ShieldCheck,
  Sparkles,
  Stethoscope,
} from 'lucide-react';
import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { Link, useLocation, useSearchParams } from 'react-router-dom';
import { clinicApi } from '../../api/clinicApi';
import { patientApi } from '../../api/patientApi';
import { AlertBanner } from '../../components/AlertBanner';
import type { DoctorSummary, Specialty, TimeSlot } from '../../types/clinic';
import type { AppointmentItem } from '../../types/patient';
import {
  formatCurrencyVND,
  formatDateVN,
  formatDayMonthVN,
  formatShortWeekdayVN,
  formatSlotTime,
  getClinicDateISO,
} from '../../utils/dateTime';
import { normalizeApiError } from '../../utils/errorHandler';

interface BookingNavigationState {
  doctor?: DoctorSummary;
  slot?: TimeSlot;
  specialtyId?: number;
  specialtyCode?: string;
  specialtyName?: string;
  symptoms?: string;
  aiSessionId?: string;
}

const SLOT_STATUS_LABELS: Record<TimeSlot['status'], string> = {
  AVAILABLE: 'Còn trống',
  FULL: 'Đã đầy',
  BLOCKED: 'Tạm khóa',
};

const MAX_SYMPTOM_LENGTH = 1000;
const UUID_REGEX = /^[0-9a-f]{8}-[0-9a-f]{4}-[1-5][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i;

function getDoctorInitials(fullName: string): string {
  const parts = fullName.trim().split(/\s+/).filter(Boolean);
  if (parts.length === 0) return 'BS';
  if (parts.length === 1) return parts[0].slice(0, 2).toUpperCase();
  return `${parts[0][0]}${parts[parts.length - 1][0]}`.toUpperCase();
}

export function BookingWizardPage() {
  const [searchParams, setSearchParams] = useSearchParams();
  const location = useLocation();
  const navState = (location.state as BookingNavigationState | null) ?? null;

  const minDate = useMemo(() => getClinicDateISO(0), []);
  const maxDate = useMemo(() => getClinicDateISO(30), []);
  const quickDates = useMemo(
    () => Array.from({ length: 7 }, (_, offset) => getClinicDateISO(offset)),
    [],
  );

  const initialSpecialtyId = Number(searchParams.get('specialtyId')) || navState?.specialtyId || 0;
  const initialDoctorId =
    Number(searchParams.get('doctorId')) || navState?.doctor?.id || 0;
  const initialSlotId = Number(searchParams.get('slotId')) || navState?.slot?.id || null;
  const initialDateParam = searchParams.get('date') || navState?.slot?.slotDate || '';
  const initialDate =
    initialDateParam && initialDateParam >= minDate && initialDateParam <= maxDate
      ? initialDateParam
      : getClinicDateISO(1);

  const [step, setStep] = useState<1 | 2 | 3>(
    initialDoctorId && initialSlotId ? 2 : 1,
  );
  const [specialties, setSpecialties] = useState<Specialty[]>([]);
  const [selectedSpecialtyId, setSelectedSpecialtyId] = useState<number>(initialSpecialtyId);

  const [doctors, setDoctors] = useState<DoctorSummary[]>([]);
  const [selectedDoctorId, setSelectedDoctorId] = useState<number>(initialDoctorId);
  const [selectedDate, setSelectedDate] = useState<string>(initialDate);

  const [slots, setSlots] = useState<TimeSlot[]>([]);
  const [selectedSlotId, setSelectedSlotId] = useState<number | null>(initialSlotId);

  const [symptoms, setSymptoms] = useState<string>(navState?.symptoms ?? '');
  const rawAiSessionId = searchParams.get('aiSessionId') || navState?.aiSessionId || undefined;
  const [aiSessionId] = useState<string | undefined>(
    rawAiSessionId && UUID_REGEX.test(rawAiSessionId.trim()) ? rawAiSessionId.trim() : undefined,
  );

  const [loadingCatalog, setLoadingCatalog] = useState<boolean>(true);
  const [loadingSlots, setLoadingSlots] = useState<boolean>(false);
  const [submitting, setSubmitting] = useState<boolean>(false);

  const [catalogError, setCatalogError] = useState<string | null>(null);
  const [bookingError, setBookingError] = useState<string | null>(null);
  const [conflictAlert, setConflictAlert] = useState<string | null>(null);
  const [symptomError, setSymptomError] = useState<string | null>(null);
  const [isFallbackMode, setIsFallbackMode] = useState<boolean>(false);
  const [createdAppointment, setCreatedAppointment] = useState<AppointmentItem | null>(null);

  const preserveInitialSlotRef = useRef<boolean>(Boolean(initialSlotId));

  useEffect(() => {
    let active = true;
    setLoadingCatalog(true);
    setCatalogError(null);

    Promise.all([clinicApi.getSpecialties(), clinicApi.searchDoctors({})])
      .then(([spRes, docRes]) => {
        if (!active) return;
        const activeSpecialties = spRes.data.filter((item) => item.isActive);
        setSpecialties(activeSpecialties);
        setDoctors(docRes.data);
        if (spRes.isFallback || docRes.isFallback) {
          setIsFallbackMode(true);
        }

        const specialtyCodeParam =
          searchParams.get('specialtyCode') || navState?.specialtyCode || '';
        let resolvedSpecialtyId = initialSpecialtyId;
        if (!resolvedSpecialtyId && specialtyCodeParam) {
          const matchedSp = activeSpecialties.find(
            (s) => s.code.toUpperCase() === specialtyCodeParam.toUpperCase(),
          );
          if (matchedSp) {
            resolvedSpecialtyId = matchedSp.id;
            setSelectedSpecialtyId(matchedSp.id);
          }
        }

        if (initialDoctorId) {
          const matchedDoc = docRes.data.find((d) => d.id === initialDoctorId);
          if (matchedDoc && !resolvedSpecialtyId) {
            setSelectedSpecialtyId(matchedDoc.specialtyId);
          }
        } else {
          const candidates = resolvedSpecialtyId
            ? docRes.data.filter((d) => d.specialtyId === resolvedSpecialtyId)
            : docRes.data;
          if (candidates.length > 0) {
            setSelectedDoctorId(candidates[0].id);
          }
        }
      })
      .catch((error) => {
        if (!active) return;
        setCatalogError(normalizeApiError(error).message);
      })
      .finally(() => {
        if (active) setLoadingCatalog(false);
      });

    return () => {
      active = false;
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  const filteredDoctors = useMemo(() => {
    if (!selectedSpecialtyId) return doctors;
    return doctors.filter((doc) => doc.specialtyId === selectedSpecialtyId);
  }, [doctors, selectedSpecialtyId]);

  const selectedDoctor = useMemo(() => {
    return (
      doctors.find((doc) => doc.id === selectedDoctorId) ??
      (navState?.doctor?.id === selectedDoctorId ? navState.doctor : null)
    );
  }, [doctors, selectedDoctorId, navState?.doctor]);

  const fetchSlots = useCallback(
    async (keepCurrentSelection = false) => {
      if (!selectedDoctorId || !selectedDate) {
        setSlots([]);
        return;
      }

      setLoadingSlots(true);
      try {
        const res = await clinicApi.getDoctorSlots(selectedDoctorId, selectedDate);
        setSlots(res.data);
        if (res.isFallback) setIsFallbackMode(true);

        if (keepCurrentSelection) {
          setSelectedSlotId((prev) => {
            if (!prev) return null;
            const stillAvailable = res.data.find(
              (s) => s.id === prev && s.status === 'AVAILABLE',
            );
            if (!stillAvailable) {
              setStep(1);
              setConflictAlert(
                'Khung giờ bạn chọn trước đó hiện không còn trống. Vui lòng chọn một khung giờ khả dụng khác.',
              );
              return null;
            }
            return stillAvailable.id;
          });
        } else {
          setSelectedSlotId(null);
        }
      } catch (error) {
        setBookingError(normalizeApiError(error).message);
        setSlots([]);
        setSelectedSlotId(null);
      } finally {
        setLoadingSlots(false);
      }
    },
    [selectedDoctorId, selectedDate],
  );

  useEffect(() => {
    if (!selectedDoctorId) return;
    const shouldKeep = preserveInitialSlotRef.current;
    preserveInitialSlotRef.current = false;
    void fetchSlots(shouldKeep);
  }, [fetchSlots, selectedDoctorId]);

  const selectedSlot = useMemo(() => {
    return (
      slots.find((slot) => slot.id === selectedSlotId) ??
      (navState?.slot?.id === selectedSlotId ? navState.slot : null)
    );
  }, [slots, selectedSlotId, navState?.slot]);

  const morningSlots = useMemo(
    () => slots.filter((slot) => formatSlotTime(slot.startTime) < '12:00'),
    [slots],
  );
  const afternoonSlots = useMemo(
    () => slots.filter((slot) => formatSlotTime(slot.startTime) >= '12:00'),
    [slots],
  );
  const availableCount = useMemo(
    () => slots.filter((slot) => slot.status === 'AVAILABLE').length,
    [slots],
  );

  function handleSelectSpecialty(nextSpecialtyId: number) {
    setSelectedSpecialtyId(nextSpecialtyId);
    setSelectedSlotId(null);
    setConflictAlert(null);
    const nextDoctors = nextSpecialtyId
      ? doctors.filter((d) => d.specialtyId === nextSpecialtyId)
      : doctors;
    setSelectedDoctorId(nextDoctors[0]?.id ?? 0);
  }

  function handleSelectDoctor(nextDoctorId: number) {
    setSelectedDoctorId(nextDoctorId);
    setSelectedSlotId(null);
    setConflictAlert(null);
  }

  function handleChangeDate(nextDate: string) {
    if (!nextDate) return;
    setSelectedDate(nextDate);
    setSelectedSlotId(null);
    setConflictAlert(null);

    const nextParams = new URLSearchParams(searchParams);
    nextParams.set('date', nextDate);
    if (selectedDoctorId) nextParams.set('doctorId', String(selectedDoctorId));
    setSearchParams(nextParams, { replace: true });
  }

  function handleProceedStep2() {
    if (!selectedDoctor || !selectedSlot || selectedSlot.status !== 'AVAILABLE') {
      setBookingError('Vui lòng chọn bác sĩ và một khung giờ còn trống (màu xanh lá).');
      return;
    }
    setBookingError(null);
    setConflictAlert(null);
    setStep(2);
  }

  function handleProceedStep3() {
    if (symptoms.trim().length > MAX_SYMPTOM_LENGTH) {
      setSymptomError(`Mô tả triệu chứng không được vượt quá ${MAX_SYMPTOM_LENGTH} ký tự.`);
      return;
    }
    setSymptomError(null);
    setBookingError(null);
    setStep(3);
  }

  async function handleConfirmBooking() {
    if (submitting || !selectedDoctor || !selectedSlot) return;

    setSubmitting(true);
    setBookingError(null);
    setConflictAlert(null);

    try {
      const response = await patientApi.createAppointment({
        doctorId: selectedDoctor.id,
        timeSlotId: selectedSlot.id,
        symptoms: symptoms.trim() || undefined,
        aiSessionId,
      });
      if (response.isFallback) setIsFallbackMode(true);
      setCreatedAppointment(response.data);
    } catch (error) {
      const normalized = normalizeApiError(error);
      if (normalized.status === 409) {
        // Double-booking 409 Conflict: thông báo rõ ràng + tự tải lại slot mới nhất ở Bước 1
        setConflictAlert(
          normalized.message ||
            'Khung giờ này vừa có người đặt, vui lòng chọn khung giờ khác.',
        );
        setSelectedSlotId(null);
        setStep(1);
        await fetchSlots(false);
      } else {
        setBookingError(normalized.message);
      }
    } finally {
      setSubmitting(false);
    }
  }

  if (createdAppointment) {
    return (
      <section className="card booking-success-card" aria-labelledby="booking-success-heading">
        <div className="booking-success-head no-print">
          <span className="booking-success-icon" aria-hidden="true">
            <CheckCircle2 size={32} />
          </span>
          <div>
            <span className="badge badge-available">Đặt lịch khám thành công</span>
            <h1 id="booking-success-heading" className="section-title">
              Phiếu hẹn khám bệnh • {createdAppointment.appointmentCode}
            </h1>
            <p className="section-subtitle">
              Yêu cầu đặt lịch đã được ghi nhận và gửi thông báo xác nhận. Vui lòng đến quầy Lễ tân
              trước giờ hẹn 15 phút để làm thủ tục check-in.
            </p>
          </div>
        </div>

        <div className="print-slip-box">
          <div className="print-slip-header">
            <div>
              <strong>PHÒNG KHÁM ĐA KHOA CABS</strong>
              <p>Phiếu xác nhận đăng ký lịch khám trực tuyến</p>
            </div>
            <div className="print-slip-code">
              <span>Mã lịch hẹn</span>
              <strong>{createdAppointment.appointmentCode}</strong>
            </div>
          </div>

          <dl className="booking-summary-grid">
            <div>
              <dt>Trạng thái hiện tại</dt>
              <dd>
                <span className={`appt-badge status-${createdAppointment.status.toLowerCase()}`}>
                  {createdAppointment.status === 'PENDING' ? 'Chờ lễ tân xác nhận' : 'Đã xác nhận'}
                </span>
              </dd>
            </div>
            <div>
              <dt>Chuyên khoa</dt>
              <dd>{createdAppointment.specialtyName}</dd>
            </div>
            <div>
              <dt>Bác sĩ phụ trách</dt>
              <dd>{createdAppointment.doctorName}</dd>
            </div>
            <div>
              <dt>Phòng khám</dt>
              <dd>{createdAppointment.roomNumber}</dd>
            </div>
            <div>
              <dt>Ngày khám</dt>
              <dd>{formatDateVN(`${createdAppointment.slotDate}T00:00:00+07:00`)}</dd>
            </div>
            <div>
              <dt>Khung giờ khám</dt>
              <dd>
                {formatSlotTime(createdAppointment.startTime)} –{' '}
                {formatSlotTime(createdAppointment.endTime)}
              </dd>
            </div>
            {typeof createdAppointment.consultationFee === 'number' && (
              <div>
                <dt>Phí khám tham khảo</dt>
                <dd className="doctor-fee-highlight">
                  {formatCurrencyVND(createdAppointment.consultationFee)}
                </dd>
              </div>
            )}
            <div className="summary-full-row">
              <dt>Triệu chứng / Lý do khám</dt>
              <dd>{createdAppointment.symptoms || 'Khám theo nhu cầu / Kiểm tra sức khỏe'}</dd>
            </div>
          </dl>
        </div>

        <div className="booking-wizard-actions no-print">
          <Link to="/patient/appointments" className="btn btn-primary">
            <CalendarCheck size={16} aria-hidden="true" />
            <span>Quản lý Lịch khám của tôi</span>
          </Link>
          <button
            type="button"
            className="btn btn-secondary"
            onClick={() => window.print()}
          >
            <Printer size={16} aria-hidden="true" />
            <span>In phiếu hẹn</span>
          </button>
        </div>
      </section>
    );
  }

  return (
    <div className="wizard-stack">
      {/* Thanh tiêu đề & Tiến trình 3 bước */}
      <section className="card wizard-header-card">
        <div className="wizard-top-row">
          <div>
            <span className="badge badge-primary">SCR-04 • Đặt lịch khám trực tuyến</span>
            <h1 className="section-title">Wizard Đặt lịch khám 3 bước</h1>
          </div>
          {isFallbackMode && (
            <span className="badge badge-primary">Chế độ dữ liệu mẫu đồng bộ DB</span>
          )}
        </div>

        <ol className="wizard-stepper" aria-label="Các bước đặt lịch khám">
          <li className={`wizard-step ${step === 1 ? 'is-active' : step > 1 ? 'is-done' : ''}`}>
            <span className="wizard-step-num">1</span>
            <div>
              <strong>Chọn bác sĩ & khung giờ</strong>
              <span>Lịch trống trong 30 ngày tới</span>
            </div>
          </li>
          <li className={`wizard-step ${step === 2 ? 'is-active' : step > 2 ? 'is-done' : ''}`}>
            <span className="wizard-step-num">2</span>
            <div>
              <strong>Nhập triệu chứng</strong>
              <span>Mô tả lý do khám cho bác sĩ</span>
            </div>
          </li>
          <li className={`wizard-step ${step === 3 ? 'is-active' : ''}`}>
            <span className="wizard-step-num">3</span>
            <div>
              <strong>Xem tóm tắt & xác nhận</strong>
              <span>Kiểm tra thông tin trước khi đặt</span>
            </div>
          </li>
        </ol>
      </section>

      {conflictAlert && (
        <AlertBanner variant="warning" title="Khung giờ vừa hết chỗ (409 Conflict)">
          {conflictAlert} Hệ thống đã tự động tải lại danh sách khung giờ mới nhất.
        </AlertBanner>
      )}

      {bookingError && (
        <AlertBanner variant="error" title="Không thể tiếp tục đặt lịch">
          {bookingError}
        </AlertBanner>
      )}

      {catalogError && (
        <AlertBanner variant="error" title="Lỗi tải danh mục bác sĩ">
          {catalogError}
        </AlertBanner>
      )}

      <div className="doctor-detail-layout">
        {/* Cột trái: Thông tin bác sĩ đang chọn */}
        <aside className="card doctor-profile-card">
          <div className="form-field">
            <label htmlFor="wizard-specialty-select" className="form-label">
              Chuyên khoa khám
            </label>
            <select
              id="wizard-specialty-select"
              className="form-input"
              value={selectedSpecialtyId}
              onChange={(e) => handleSelectSpecialty(Number(e.target.value))}
              disabled={loadingCatalog || step === 3 || submitting}
            >
              <option value={0}>Tất cả chuyên khoa</option>
              {specialties.map((sp) => (
                <option key={sp.id} value={sp.id}>
                  {sp.name}
                </option>
              ))}
            </select>
          </div>

          <div className="form-field">
            <label htmlFor="wizard-doctor-select" className="form-label">
              Bác sĩ phụ trách
            </label>
            <select
              id="wizard-doctor-select"
              className="form-input"
              value={selectedDoctorId}
              onChange={(e) => handleSelectDoctor(Number(e.target.value))}
              disabled={loadingCatalog || filteredDoctors.length === 0 || step === 3 || submitting}
            >
              {filteredDoctors.length === 0 ? (
                <option value={0}>Không có bác sĩ thuộc chuyên khoa này</option>
              ) : (
                filteredDoctors.map((doc) => (
                  <option key={doc.id} value={doc.id}>
                    {doc.title} {doc.fullName} — {doc.specialtyName}
                  </option>
                ))
              )}
            </select>
          </div>

          {selectedDoctor ? (
            <>
              <div className="doctor-profile-head">
                <div className="doctor-avatar" aria-hidden="true">
                  {getDoctorInitials(selectedDoctor.fullName)}
                </div>
                <div>
                  <span className="badge badge-primary">{selectedDoctor.specialtyName}</span>
                  <h2 className="doctor-name">
                    {selectedDoctor.title} {selectedDoctor.fullName}
                  </h2>
                </div>
              </div>

              <dl className="doctor-info-list">
                <div className="doctor-info-item">
                  <dt>
                    <Award size={15} aria-hidden="true" /> Kinh nghiệm
                  </dt>
                  <dd>{selectedDoctor.yearsOfExperience} năm</dd>
                </div>
                <div className="doctor-info-item">
                  <dt>
                    <Building2 size={15} aria-hidden="true" /> Phòng khám
                  </dt>
                  <dd>{selectedDoctor.roomNumber}</dd>
                </div>
                <div className="doctor-info-item">
                  <dt>Phí khám tham khảo</dt>
                  <dd className="doctor-fee-highlight">
                    {formatCurrencyVND(selectedDoctor.consultationFee)}
                  </dd>
                </div>
              </dl>

              <p className="doctor-bio">{selectedDoctor.bio}</p>
            </>
          ) : (
            <div className="empty-state">
              <Stethoscope size={28} className="empty-state-icon" aria-hidden="true" />
              <p>Vui lòng chọn chuyên khoa và bác sĩ để xem khung giờ khám trống.</p>
            </div>
          )}

          {aiSessionId && (
            <div className="wizard-ai-linked">
              <Sparkles size={15} aria-hidden="true" />
              <span>Đã liên kết gợi ý từ Trợ lý AI (SCR-03)</span>
            </div>
          )}
        </aside>

        {/* Cột phải: Nội dung từng bước 1 -> 2 -> 3 */}
        <section className="card slot-picker-card">
          {step === 1 && (
            <>
              <div className="slot-picker-header">
                <div>
                  <span className="badge badge-primary">Bước 1 / 3</span>
                  <h2 className="slot-picker-title">Chọn ngày & khung giờ khám trống</h2>
                </div>
                <button
                  type="button"
                  className="btn btn-secondary"
                  onClick={() => void fetchSlots(false)}
                  disabled={loadingSlots || !selectedDoctor}
                >
                  <RefreshCw size={15} aria-hidden="true" />
                  <span>Làm mới slot</span>
                </button>
              </div>

              <div className="date-selector-bar">
                <div className="quick-date-strip" role="group" aria-label="Chọn nhanh ngày khám">
                  {quickDates.map((isoDate) => (
                    <button
                      key={isoDate}
                      type="button"
                      className={`quick-date-btn ${selectedDate === isoDate ? 'is-active' : ''}`}
                      onClick={() => handleChangeDate(isoDate)}
                    >
                      <span className="quick-date-weekday">{formatShortWeekdayVN(isoDate)}</span>
                      <strong className="quick-date-day">{formatDayMonthVN(isoDate)}</strong>
                    </button>
                  ))}
                </div>

                <div className="form-field date-picker-field">
                  <label htmlFor="wizard-date-picker" className="form-label">
                    Chọn ngày khám (tối đa 30 ngày tới — BR-08)
                  </label>
                  <input
                    id="wizard-date-picker"
                    type="date"
                    className="form-input"
                    min={minDate}
                    max={maxDate}
                    value={selectedDate}
                    onChange={(e) => handleChangeDate(e.target.value)}
                  />
                </div>
              </div>

              <div className="slot-legend">
                <span className="slot-legend-item">
                  <span className="slot-dot slot-dot-available" /> Còn trống ({availableCount})
                </span>
                <span className="slot-legend-item">
                  <span className="slot-dot slot-dot-full" /> Đã đầy (FULL)
                </span>
                <span className="slot-legend-item">
                  <span className="slot-dot slot-dot-blocked" /> Tạm khóa (BLOCKED)
                </span>
              </div>

              {loadingSlots ? (
                <div className="slot-grid" aria-busy="true">
                  {[1, 2, 3, 4, 5, 6].map((idx) => (
                    <div key={idx} className="slot-btn slot-skeleton" />
                  ))}
                </div>
              ) : !selectedDoctor ? (
                <div className="empty-state">
                  <Stethoscope size={32} className="empty-state-icon" aria-hidden="true" />
                  <h3>Chưa chọn bác sĩ</h3>
                  <p>Hãy chọn một bác sĩ ở cột bên trái để tải danh sách khung giờ.</p>
                </div>
              ) : slots.length === 0 ? (
                <div className="empty-state">
                  <Calendar size={32} className="empty-state-icon" aria-hidden="true" />
                  <h3>
                    Không có ca làm việc ngày {formatDateVN(`${selectedDate}T00:00:00+07:00`)}
                  </h3>
                  <p>Vui lòng chọn ngày khác hoặc chọn bác sĩ khác cùng chuyên khoa.</p>
                </div>
              ) : (
                <div className="slot-groups">
                  {morningSlots.length > 0 && (
                    <div>
                      <h3 className="slot-group-title">
                        <Clock size={15} aria-hidden="true" /> Ca sáng
                      </h3>
                      <div className="slot-grid">
                        {morningSlots.map((slot) => {
                          const isDisabled = slot.status !== 'AVAILABLE';
                          const isSelected = selectedSlotId === slot.id;
                          return (
                            <button
                              key={slot.id}
                              type="button"
                              disabled={isDisabled}
                              aria-pressed={isSelected}
                              onClick={() => setSelectedSlotId(slot.id)}
                              className={`slot-btn slot-${slot.status.toLowerCase()} ${isSelected ? 'is-selected' : ''}`}
                            >
                              <span className="slot-time">
                                {formatSlotTime(slot.startTime)} – {formatSlotTime(slot.endTime)}
                              </span>
                              <span className="slot-status-text">
                                {slot.status === 'BLOCKED' && (
                                  <Lock size={12} aria-hidden="true" />
                                )}
                                {SLOT_STATUS_LABELS[slot.status]}
                              </span>
                            </button>
                          );
                        })}
                      </div>
                    </div>
                  )}

                  {afternoonSlots.length > 0 && (
                    <div>
                      <h3 className="slot-group-title">
                        <Clock size={15} aria-hidden="true" /> Ca chiều
                      </h3>
                      <div className="slot-grid">
                        {afternoonSlots.map((slot) => {
                          const isDisabled = slot.status !== 'AVAILABLE';
                          const isSelected = selectedSlotId === slot.id;
                          return (
                            <button
                              key={slot.id}
                              type="button"
                              disabled={isDisabled}
                              aria-pressed={isSelected}
                              onClick={() => setSelectedSlotId(slot.id)}
                              className={`slot-btn slot-${slot.status.toLowerCase()} ${isSelected ? 'is-selected' : ''}`}
                            >
                              <span className="slot-time">
                                {formatSlotTime(slot.startTime)} – {formatSlotTime(slot.endTime)}
                              </span>
                              <span className="slot-status-text">
                                {slot.status === 'BLOCKED' && (
                                  <Lock size={12} aria-hidden="true" />
                                )}
                                {SLOT_STATUS_LABELS[slot.status]}
                              </span>
                            </button>
                          );
                        })}
                      </div>
                    </div>
                  )}
                </div>
              )}

              <div className="slot-selection-footer">
                {selectedSlot && selectedSlot.status === 'AVAILABLE' ? (
                  <div className="selected-slot-summary">
                    <span>
                      Khung giờ đã chọn:{' '}
                      <strong>
                        {formatSlotTime(selectedSlot.startTime)} –{' '}
                        {formatSlotTime(selectedSlot.endTime)}
                      </strong>{' '}
                      ngày <strong>{formatDateVN(`${selectedSlot.slotDate}T00:00:00+07:00`)}</strong>
                    </span>
                    <span className="field-hint">
                      Quy định BR-08: Đặt trước giờ khám tối thiểu 2 giờ, tối đa 30 ngày.
                    </span>
                  </div>
                ) : (
                  <span className="field-hint">
                    Chọn một khung giờ màu xanh lá (Còn trống) để sang Bước 2.
                  </span>
                )}

                <button
                  type="button"
                  className="btn btn-primary"
                  disabled={!selectedDoctor || !selectedSlot || selectedSlot.status !== 'AVAILABLE'}
                  onClick={handleProceedStep2}
                >
                  <span>Tiếp tục sang Bước 2</span>
                  <ArrowRight size={16} aria-hidden="true" />
                </button>
              </div>
            </>
          )}

          {step === 2 && selectedDoctor && selectedSlot && (
            <>
              <div className="slot-picker-header">
                <div>
                  <span className="badge badge-primary">Bước 2 / 3</span>
                  <h2 className="slot-picker-title">Mô tả triệu chứng & lý do khám</h2>
                </div>
                <span className="badge badge-available">
                  {formatSlotTime(selectedSlot.startTime)} – {formatSlotTime(selectedSlot.endTime)} •{' '}
                  {formatDateVN(`${selectedSlot.slotDate}T00:00:00+07:00`)}
                </span>
              </div>

              <div className="form-field">
                <div className="ai-label-row">
                  <label htmlFor="booking-symptoms-input" className="form-label">
                    Triệu chứng / Lý do khám (tùy chọn)
                  </label>
                  <span className="ai-char-counter">
                    {symptoms.length}/{MAX_SYMPTOM_LENGTH}
                  </span>
                </div>
                <textarea
                  id="booking-symptoms-input"
                  rows={5}
                  maxLength={MAX_SYMPTOM_LENGTH}
                  className={`form-input ai-textarea ${symptomError ? 'is-invalid' : ''}`}
                  placeholder="Mô tả triệu chứng hiện tại, thời gian khởi phát hoặc nhu cầu kiểm tra sức khỏe để bác sĩ chuẩn bị trước buổi khám..."
                  value={symptoms}
                  onChange={(e) => {
                    setSymptoms(e.target.value);
                    if (symptomError) setSymptomError(null);
                  }}
                />
                {symptomError ? (
                  <p className="field-error" role="alert">
                    {symptomError}
                  </p>
                ) : (
                  <p className="field-hint">
                    Thông tin này sẽ hiển thị trực tiếp trên phiếu khám của bác sĩ phụ trách.
                  </p>
                )}
              </div>

              <div className="slot-selection-footer">
                <button
                  type="button"
                  className="btn btn-secondary"
                  onClick={() => setStep(1)}
                >
                  <ArrowLeft size={16} aria-hidden="true" />
                  <span>Quay lại chọn khung giờ</span>
                </button>

                <button
                  type="button"
                  className="btn btn-primary"
                  onClick={handleProceedStep3}
                >
                  <span>Tiếp tục sang Bước 3</span>
                  <ArrowRight size={16} aria-hidden="true" />
                </button>
              </div>
            </>
          )}

          {step === 3 && selectedDoctor && selectedSlot && (
            <>
              <div className="slot-picker-header">
                <div>
                  <span className="badge badge-primary">Bước 3 / 3</span>
                  <h2 className="slot-picker-title">Xác nhận thông tin đặt lịch</h2>
                </div>
              </div>

              <dl className="booking-summary-grid">
                <div>
                  <dt>Chuyên khoa</dt>
                  <dd>{selectedDoctor.specialtyName}</dd>
                </div>
                <div>
                  <dt>Bác sĩ khám</dt>
                  <dd>
                    {selectedDoctor.title} {selectedDoctor.fullName}
                  </dd>
                </div>
                <div>
                  <dt>Ngày khám</dt>
                  <dd>{formatDateVN(`${selectedSlot.slotDate}T00:00:00+07:00`)}</dd>
                </div>
                <div>
                  <dt>Khung giờ khám</dt>
                  <dd>
                    {formatSlotTime(selectedSlot.startTime)} –{' '}
                    {formatSlotTime(selectedSlot.endTime)}
                  </dd>
                </div>
                <div>
                  <dt>Phòng khám</dt>
                  <dd>{selectedDoctor.roomNumber}</dd>
                </div>
                <div>
                  <dt>Phí khám tham khảo</dt>
                  <dd className="doctor-fee-highlight">
                    {formatCurrencyVND(selectedDoctor.consultationFee)}
                  </dd>
                </div>
                <div className="summary-full-row">
                  <dt>
                    <FileText size={14} aria-hidden="true" /> Triệu chứng / Lý do khám
                  </dt>
                  <dd>{symptoms.trim() || 'Không nhập mô tả triệu chứng trước'}</dd>
                </div>
              </dl>

              <div className="booking-policy-box">
                <ShieldCheck size={18} aria-hidden="true" />
                <div>
                  <strong>Quy định đặt, hủy & đổi lịch khám (BR-10, BR-11, BR-12):</strong>
                  <ul>
                    <li>
                      Mỗi bệnh nhân có tối đa <strong>3 lịch hẹn đang hoạt động</strong> và không
                      đặt trùng khung giờ.
                    </li>
                    <li>
                      Bệnh nhân có thể tự <strong>hủy hoặc đổi lịch</strong> trước giờ bắt đầu khám
                      tối thiểu <strong>4 giờ</strong> (tối đa 2 lần đổi cho mỗi lịch hẹn).
                    </li>
                  </ul>
                </div>
              </div>

              <div className="slot-selection-footer">
                <button
                  type="button"
                  className="btn btn-secondary"
                  disabled={submitting}
                  onClick={() => setStep(2)}
                >
                  <ArrowLeft size={16} aria-hidden="true" />
                  <span>Quay lại Bước 2</span>
                </button>

                <button
                  type="button"
                  className="btn btn-primary"
                  disabled={submitting}
                  onClick={() => void handleConfirmBooking()}
                >
                  {submitting ? (
                    <>
                      <span className="spinner" aria-hidden="true" />
                      <span>Đang giữ chỗ & xác nhận...</span>
                    </>
                  ) : (
                    <>
                      <CalendarCheck size={16} aria-hidden="true" />
                      <span>Xác nhận đặt lịch</span>
                    </>
                  )}
                </button>
              </div>
            </>
          )}
        </section>
      </div>
    </div>
  );
}
