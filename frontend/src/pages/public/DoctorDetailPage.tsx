import {
  ArrowLeft,
  Award,
  BadgeCheck,
  Building2,
  Calendar,
  CalendarCheck,
  Clock,
  Lock,
  RefreshCw,
} from 'lucide-react';
import { useCallback, useEffect, useMemo, useState } from 'react';
import { Link, useNavigate, useParams, useSearchParams } from 'react-router-dom';
import { clinicApi } from '../../api/clinicApi';
import { AlertBanner } from '../../components/AlertBanner';
import { useAuth } from '../../hooks/useAuth';
import type { DoctorSummary, TimeSlot } from '../../types/clinic';
import {
  formatCurrencyVND,
  formatDateVN,
  formatDayMonthVN,
  formatShortWeekdayVN,
  formatSlotTime,
  getClinicDateISO,
} from '../../utils/dateTime';
import { normalizeApiError } from '../../utils/errorHandler';

function getDoctorInitials(fullName: string): string {
  const parts = fullName.trim().split(/\s+/).filter(Boolean);
  if (parts.length === 0) return 'BS';
  if (parts.length === 1) return parts[0].slice(0, 2).toUpperCase();
  return `${parts[0][0]}${parts[parts.length - 1][0]}`.toUpperCase();
}

const SLOT_STATUS_LABELS: Record<TimeSlot['status'], string> = {
  AVAILABLE: 'Còn trống',
  FULL: 'Đã đầy',
  BLOCKED: 'Tạm khóa',
};

export function DoctorDetailPage() {
  const { doctorId } = useParams<{ doctorId: string }>();
  const [searchParams, setSearchParams] = useSearchParams();
  const navigate = useNavigate();
  const { isAuthenticated, user } = useAuth();

  const parsedDoctorId = Number(doctorId);
  const minDate = useMemo(() => getClinicDateISO(0), []);
  const maxDate = useMemo(() => getClinicDateISO(30), []);

  const quickDates = useMemo(
    () => Array.from({ length: 7 }, (_, offset) => getClinicDateISO(offset)),
    [],
  );

  const initialDateParam = searchParams.get('date');
  const defaultDate =
    initialDateParam && initialDateParam >= minDate && initialDateParam <= maxDate
      ? initialDateParam
      : minDate;

  const [selectedDate, setSelectedDate] = useState(defaultDate);
  const [doctor, setDoctor] = useState<DoctorSummary | null>(null);
  const [slots, setSlots] = useState<TimeSlot[]>([]);
  const [selectedSlotId, setSelectedSlotId] = useState<number | null>(null);

  const [loadingDoctor, setLoadingDoctor] = useState(true);
  const [loadingSlots, setLoadingSlots] = useState(true);
  const [doctorError, setDoctorError] = useState<string | null>(null);
  const [slotsError, setSlotsError] = useState<string | null>(null);
  const [isFallbackMode, setIsFallbackMode] = useState(false);

  useEffect(() => {
    if (!Number.isFinite(parsedDoctorId) || parsedDoctorId <= 0) {
      setDoctor(null);
      setDoctorError('Mã bác sĩ không hợp lệ.');
      setLoadingDoctor(false);
      return;
    }

    let active = true;
    setLoadingDoctor(true);
    setDoctorError(null);

    clinicApi
      .getDoctorById(parsedDoctorId)
      .then((res) => {
        if (!active) return;
        setDoctor(res.data);
        if (res.isFallback) setIsFallbackMode(true);
      })
      .catch((error) => {
        if (!active) return;
        setDoctorError(normalizeApiError(error).message);
      })
      .finally(() => {
        if (active) setLoadingDoctor(false);
      });

    return () => {
      active = false;
    };
  }, [parsedDoctorId]);

  const fetchSlots = useCallback(async () => {
    if (!Number.isFinite(parsedDoctorId) || parsedDoctorId <= 0) return;

    setLoadingSlots(true);
    setSlotsError(null);
    setSelectedSlotId(null);

    try {
      const res = await clinicApi.getDoctorSlots(parsedDoctorId, selectedDate);
      setSlots(res.data);
      if (res.isFallback) setIsFallbackMode(true);
    } catch (error) {
      setSlotsError(normalizeApiError(error).message);
      setSlots([]);
    } finally {
      setLoadingSlots(false);
    }
  }, [parsedDoctorId, selectedDate]);

  useEffect(() => {
    void fetchSlots();
  }, [fetchSlots]);

  function handleChangeDate(nextDate: string) {
    if (!nextDate) return;
    setSelectedDate(nextDate);
    setSearchParams({ date: nextDate }, { replace: true });
  }

  const morningSlots = useMemo(
    () => slots.filter((slot) => formatSlotTime(slot.startTime) < '12:00'),
    [slots],
  );
  const afternoonSlots = useMemo(
    () => slots.filter((slot) => formatSlotTime(slot.startTime) >= '12:00'),
    [slots],
  );

  const selectedSlot = useMemo(
    () => slots.find((slot) => slot.id === selectedSlotId) ?? null,
    [slots, selectedSlotId],
  );

  const availableCount = useMemo(
    () => slots.filter((slot) => slot.status === 'AVAILABLE').length,
    [slots],
  );

  function handleProceedBooking() {
    if (!doctor || !selectedSlot) return;

    const bookingUrl = `/patient/booking?doctorId=${doctor.id}&slotId=${selectedSlot.id}&date=${encodeURIComponent(selectedSlot.slotDate)}`;

    if (!isAuthenticated) {
      navigate('/auth/login', { state: { from: bookingUrl } });
      return;
    }

    navigate(bookingUrl, {
      state: {
        doctor,
        slot: selectedSlot,
      },
    });
  }

  if (loadingDoctor) {
    return (
      <section className="card" aria-busy="true">
        <p>Đang tải thông tin bác sĩ...</p>
      </section>
    );
  }

  if (doctorError || !doctor) {
    return (
      <section className="card screen-placeholder">
        <AlertBanner variant="error" title="Không tìm thấy hồ sơ bác sĩ">
          {doctorError ?? 'Bác sĩ không tồn tại hoặc đã ngừng tiếp nhận lịch khám.'}
        </AlertBanner>
        <div>
          <Link to="/" className="btn btn-primary">
            <ArrowLeft size={16} aria-hidden="true" />
            <span>Quay lại danh sách bác sĩ</span>
          </Link>
        </div>
      </section>
    );
  }

  return (
    <div className="detail-stack">
      <div className="detail-breadcrumb">
        <Link to="/" className="btn btn-ghost">
          <ArrowLeft size={16} aria-hidden="true" />
          <span>Quay lại tìm kiếm bác sĩ</span>
        </Link>
        {isFallbackMode && (
          <span className="badge badge-primary">Dữ liệu xem trước (khớp seed DB)</span>
        )}
      </div>

      <div className="doctor-detail-layout">
        {/* Cột trái: Thông tin bác sĩ (SCR-04) */}
        <aside className="card doctor-profile-card">
          <div className="doctor-profile-head">
            <div className="doctor-avatar doctor-avatar-lg" aria-hidden="true">
              {getDoctorInitials(doctor.fullName)}
            </div>
            <div>
              <span className="badge badge-primary">{doctor.specialtyName}</span>
              <h1 className="doctor-profile-name">
                {doctor.title} {doctor.fullName}
              </h1>
            </div>
          </div>

          <dl className="doctor-info-list">
            <div className="doctor-info-item">
              <dt>
                <Award size={15} aria-hidden="true" /> Kinh nghiệm
              </dt>
              <dd>{doctor.yearsOfExperience} năm</dd>
            </div>
            <div className="doctor-info-item">
              <dt>
                <Building2 size={15} aria-hidden="true" /> Phòng khám
              </dt>
              <dd>{doctor.roomNumber}</dd>
            </div>
            <div className="doctor-info-item">
              <dt>
                <BadgeCheck size={15} aria-hidden="true" /> Chứng chỉ hành nghề
              </dt>
              <dd>{doctor.licenseNumber}</dd>
            </div>
            <div className="doctor-info-item">
              <dt>Phí khám tham khảo</dt>
              <dd className="doctor-fee-highlight">{formatCurrencyVND(doctor.consultationFee)}</dd>
            </div>
          </dl>

          <div className="doctor-bio-box">
            <h2>Giới thiệu chuyên môn</h2>
            <p>{doctor.bio}</p>
          </div>
        </aside>

        {/* Cột phải: Chọn ngày 30 ngày tới & Lưới khung giờ trống (SCR-04 Bước 1) */}
        <section className="card slot-picker-card" aria-labelledby="slot-picker-heading">
          <div className="slot-picker-header">
            <div>
              <span className="badge badge-primary">SCR-04 • Bước 1 / 3</span>
              <h2 id="slot-picker-heading" className="slot-picker-title">
                Chọn ngày & khung giờ khám trống
              </h2>
            </div>
            <button
              type="button"
              className="btn btn-secondary"
              onClick={() => void fetchSlots()}
              disabled={loadingSlots}
            >
              <RefreshCw size={15} aria-hidden="true" />
              <span>Tải lại khung giờ</span>
            </button>
          </div>

          {/* Chọn nhanh 7 ngày + Date picker 30 ngày */}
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
              <label htmlFor="detail-date-picker" className="form-label">
                Hoặc chọn ngày (trong 30 ngày tới)
              </label>
              <input
                id="detail-date-picker"
                type="date"
                className="form-input"
                min={minDate}
                max={maxDate}
                value={selectedDate}
                onChange={(e) => handleChangeDate(e.target.value)}
              />
            </div>
          </div>

          {/* Chú thích màu trạng thái slot */}
          <div className="slot-legend" aria-label="Chú thích trạng thái khung giờ">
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

          {slotsError && (
            <AlertBanner variant="error" title="Không thể tải khung giờ khám">
              {slotsError}
            </AlertBanner>
          )}

          {loadingSlots ? (
            <div className="slot-grid" aria-busy="true" aria-label="Đang tải khung giờ trống">
              {[1, 2, 3, 4, 5, 6].map((item) => (
                <div key={item} className="slot-btn slot-skeleton" />
              ))}
            </div>
          ) : slots.length === 0 ? (
            <div className="empty-state">
              <Calendar size={32} className="empty-state-icon" aria-hidden="true" />
              <h3>Không có lịch khám trong ngày {formatDateVN(`${selectedDate}T00:00:00+07:00`)}</h3>
              <p>Bác sĩ không có ca làm việc vào ngày này. Vui lòng chọn một ngày khác.</p>
            </div>
          ) : (
            <div className="slot-groups">
              {morningSlots.length > 0 && (
                <div>
                  <h3 className="slot-group-title">
                    <Clock size={15} aria-hidden="true" /> Buổi sáng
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
                            {slot.status === 'BLOCKED' && <Lock size={12} aria-hidden="true" />}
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
                    <Clock size={15} aria-hidden="true" /> Buổi chiều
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
                            {slot.status === 'BLOCKED' && <Lock size={12} aria-hidden="true" />}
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

          {/* Thanh tóm tắt khung giờ đã chọn & nút tiếp tục */}
          <div className="slot-selection-footer">
            {selectedSlot ? (
              <div className="selected-slot-summary">
                <span>
                  Đã chọn:{' '}
                  <strong>
                    {formatSlotTime(selectedSlot.startTime)} – {formatSlotTime(selectedSlot.endTime)}
                  </strong>{' '}
                  ngày <strong>{formatDateVN(`${selectedSlot.slotDate}T00:00:00+07:00`)}</strong>
                </span>
                <span className="field-hint">
                  Phòng {doctor.roomNumber} • {formatCurrencyVND(doctor.consultationFee)}
                </span>
              </div>
            ) : (
              <span className="field-hint">
                Chọn một khung giờ màu xanh lá (Còn trống) để tiếp tục đặt lịch khám.
              </span>
            )}

            {isAuthenticated && user && user.role !== 'PATIENT' ? (
              <span className="field-hint">
                Đặt lịch trực tuyến dành cho Bệnh nhân (vai trò hiện tại: {user.role}).
              </span>
            ) : (
              <button
                type="button"
                className="btn btn-primary"
                disabled={!selectedSlot}
                onClick={handleProceedBooking}
              >
                <CalendarCheck size={16} aria-hidden="true" />
                <span>
                  {isAuthenticated ? 'Tiếp tục đặt lịch khám' : 'Đăng nhập để đặt lịch'}
                </span>
              </button>
            )}
          </div>
        </section>
      </div>
    </div>
  );
}
