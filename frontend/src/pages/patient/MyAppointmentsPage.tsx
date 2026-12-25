import {
  AlertTriangle,
  Building2,
  Calendar,
  CalendarClock,
  CalendarPlus,
  Clock,
  FileText,
  Lock,
  Pill,
  Printer,
  RefreshCw,
  Stethoscope,
  X,
  XCircle,
} from 'lucide-react';
import { useCallback, useEffect, useMemo, useState } from 'react';
import { Link } from 'react-router-dom';
import { clinicApi } from '../../api/clinicApi';
import { patientApi } from '../../api/patientApi';
import { AlertBanner } from '../../components/AlertBanner';
import type { TimeSlot } from '../../types/clinic';
import {
  APPOINTMENT_STATUS_LABELS,
  type AppointmentItem,
  type AppointmentStatus,
  type MedicalRecordDetail,
} from '../../types/patient';
import {
  formatCurrencyVND,
  formatDateVN,
  formatSlotTime,
  getClinicDateISO,
} from '../../utils/dateTime';
import { normalizeApiError } from '../../utils/errorHandler';
import { validateCancelReason } from '../../utils/validation';

const UPCOMING_STATUSES: AppointmentStatus[] = ['PENDING', 'CONFIRMED', 'CHECKED_IN'];

function formatVitalSigns(raw?: string | null): string {
  if (!raw) return 'Chưa ghi nhận';
  const trimmed = raw.trim();
  if (trimmed.startsWith('{')) {
    try {
      const parsed = JSON.parse(trimmed) as Record<string, unknown>;
      const parts: string[] = [];
      if (parsed.bp) parts.push(`HA: ${String(parsed.bp)}`);
      if (parsed.hr) parts.push(`Mạch: ${String(parsed.hr)} l/p`);
      if (parsed.temp) parts.push(`Nhiệt độ: ${String(parsed.temp)}°C`);
      if (parsed.spo2) parts.push(`SpO2: ${String(parsed.spo2)}%`);
      if (parsed.weight) parts.push(`Cân nặng: ${String(parsed.weight)} kg`);
      if (parts.length > 0) return parts.join(' • ');
    } catch {
      return trimmed;
    }
  }
  return trimmed;
}

function getBlockedActionMessage(item: AppointmentItem): string {
  if (item.actionBlockedReason) return item.actionBlockedReason;
  if (item.rescheduleCount >= 2 && !item.canReschedule) {
    return 'Lịch hẹn đã đạt giới hạn đổi tối đa 2 lần (BR-12).';
  }
  return 'Chỉ có thể tự hủy/đổi lịch trước giờ khám tối thiểu 4 giờ (BR-11, BR-12). Vui lòng liên hệ quầy Lễ tân để được hỗ trợ.';
}

export function MyAppointmentsPage() {
  const [activeTab, setActiveTab] = useState<'UPCOMING' | 'HISTORY'>('UPCOMING');
  const [statusFilter, setStatusFilter] = useState<string>('ALL');

  const [appointments, setAppointments] = useState<AppointmentItem[]>([]);
  const [medicalRecords, setMedicalRecords] = useState<MedicalRecordDetail[]>([]);

  const [loading, setLoading] = useState<boolean>(true);
  const [pageError, setPageError] = useState<string | null>(null);
  const [actionNotice, setActionNotice] = useState<string | null>(null);
  const [isFallbackMode, setIsFallbackMode] = useState<boolean>(false);

  // Modal Hủy lịch
  const [cancellingItem, setCancellingItem] = useState<AppointmentItem | null>(null);
  const [cancelReason, setCancelReason] = useState<string>('');
  const [cancelFieldError, setCancelFieldError] = useState<string | null>(null);
  const [cancelApiError, setCancelApiError] = useState<string | null>(null);
  const [submittingCancel, setSubmittingCancel] = useState<boolean>(false);

  // Modal Đổi lịch
  const [reschedulingItem, setReschedulingItem] = useState<AppointmentItem | null>(null);
  const [rescheduleDate, setRescheduleDate] = useState<string>('');
  const [rescheduleSlots, setRescheduleSlots] = useState<TimeSlot[]>([]);
  const [loadingRescheduleSlots, setLoadingRescheduleSlots] = useState<boolean>(false);
  const [selectedNewSlotId, setSelectedNewSlotId] = useState<number | null>(null);
  const [rescheduleReason, setRescheduleReason] = useState<string>('');
  const [rescheduleError, setRescheduleError] = useState<string | null>(null);
  const [submittingReschedule, setSubmittingReschedule] = useState<boolean>(false);

  // Modal Xem Bệnh án / Phiếu hẹn & In
  const [viewingRecord, setViewingRecord] = useState<{
    appointment: AppointmentItem;
    record: MedicalRecordDetail | null;
  } | null>(null);
  const [printingSlip, setPrintingSlip] = useState<AppointmentItem | null>(null);

  const minDate = useMemo(() => getClinicDateISO(0), []);
  const maxDate = useMemo(() => getClinicDateISO(30), []);

  const loadData = useCallback(async () => {
    setLoading(true);
    setPageError(null);
    try {
      const [apptRes, emrRes] = await Promise.all([
        patientApi.getMyAppointments(),
        patientApi.getMyMedicalRecords(),
      ]);
      setAppointments(apptRes.data);
      setMedicalRecords(emrRes.data);
      if (apptRes.isFallback || emrRes.isFallback) {
        setIsFallbackMode(true);
      }
    } catch (error) {
      setPageError(normalizeApiError(error).message);
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    void loadData();
  }, [loadData]);

  const recordByAppointmentId = useMemo(() => {
    const map = new Map<number, MedicalRecordDetail>();
    for (const rec of medicalRecords) {
      map.set(rec.appointmentId, rec);
    }
    return map;
  }, [medicalRecords]);

  const upcomingList = useMemo(() => {
    return appointments
      .filter((item) => UPCOMING_STATUSES.includes(item.status))
      .sort((a, b) =>
        `${a.slotDate}T${formatSlotTime(a.startTime)}`.localeCompare(
          `${b.slotDate}T${formatSlotTime(b.startTime)}`,
        ),
      );
  }, [appointments]);

  const historyList = useMemo(() => {
    return appointments
      .filter((item) => !UPCOMING_STATUSES.includes(item.status))
      .sort((a, b) =>
        `${b.slotDate}T${formatSlotTime(b.startTime)}`.localeCompare(
          `${a.slotDate}T${formatSlotTime(a.startTime)}`,
        ),
      );
  }, [appointments]);

  const displayedList = useMemo(() => {
    const source = activeTab === 'UPCOMING' ? upcomingList : historyList;
    if (statusFilter === 'ALL') return source;
    return source.filter((item) => item.status === statusFilter);
  }, [activeTab, upcomingList, historyList, statusFilter]);

  function openCancelModal(item: AppointmentItem) {
    setCancellingItem(item);
    setCancelReason('');
    setCancelFieldError(null);
    setCancelApiError(null);
  }

  async function handleConfirmCancel() {
    if (!cancellingItem || submittingCancel) return;

    const validationError = validateCancelReason(cancelReason);
    if (validationError) {
      setCancelFieldError(validationError);
      return;
    }

    setCancelFieldError(null);
    setCancelApiError(null);
    setSubmittingCancel(true);

    try {
      const res = await patientApi.cancelAppointment(cancellingItem.id, {
        cancelReason: cancelReason.trim(),
      });
      setAppointments((prev) =>
        prev.map((item) => (item.id === cancellingItem.id ? res.data : item)),
      );
      setActionNotice(
        `Đã hủy lịch khám ${cancellingItem.appointmentCode} và giải phóng khung giờ thành công.`,
      );
      setCancellingItem(null);
    } catch (error) {
      setCancelApiError(normalizeApiError(error).message);
    } finally {
      setSubmittingCancel(false);
    }
  }

  const loadSlotsForReschedule = useCallback(async (doctorId: number, dateISO: string) => {
    setLoadingRescheduleSlots(true);
    setSelectedNewSlotId(null);
    try {
      const res = await clinicApi.getDoctorSlots(doctorId, dateISO);
      setRescheduleSlots(res.data);
    } catch (error) {
      setRescheduleError(normalizeApiError(error).message);
      setRescheduleSlots([]);
    } finally {
      setLoadingRescheduleSlots(false);
    }
  }, []);

  function openRescheduleModal(item: AppointmentItem) {
    const defaultDate = item.slotDate >= minDate ? item.slotDate : getClinicDateISO(1);
    setReschedulingItem(item);
    setRescheduleDate(defaultDate);
    setRescheduleReason('');
    setRescheduleError(null);
    setSelectedNewSlotId(null);
    void loadSlotsForReschedule(item.doctorId, defaultDate);
  }

  function handleChangeRescheduleDate(nextDate: string) {
    if (!nextDate || !reschedulingItem) return;
    setRescheduleDate(nextDate);
    setRescheduleError(null);
    void loadSlotsForReschedule(reschedulingItem.doctorId, nextDate);
  }

  async function handleConfirmReschedule() {
    if (!reschedulingItem || !selectedNewSlotId || submittingReschedule) return;

    setSubmittingReschedule(true);
    setRescheduleError(null);

    try {
      const res = await patientApi.rescheduleAppointment(reschedulingItem.id, {
        newTimeSlotId: selectedNewSlotId,
        reason: rescheduleReason.trim() || undefined,
      });
      setAppointments((prev) =>
        prev.map((item) => (item.id === reschedulingItem.id ? res.data : item)),
      );
      setActionNotice(
        `Đã đổi lịch khám ${reschedulingItem.appointmentCode} sang khung giờ ${formatSlotTime(res.data.startTime)} – ${formatSlotTime(res.data.endTime)} ngày ${formatDateVN(`${res.data.slotDate}T00:00:00+07:00`)}.`,
      );
      setReschedulingItem(null);
    } catch (error) {
      const normalized = normalizeApiError(error);
      setRescheduleError(normalized.message);
      if (normalized.status === 409) {
        await loadSlotsForReschedule(reschedulingItem.doctorId, rescheduleDate);
      }
    } finally {
      setSubmittingReschedule(false);
    }
  }

  function openMedicalRecordModal(item: AppointmentItem) {
    const matched = recordByAppointmentId.get(item.id) ?? null;
    setViewingRecord({ appointment: item, record: matched });
  }

  return (
    <div className="appointments-stack">
      {/* Header màn hình SCR-05 */}
      <section className="card appointments-header-card no-print">
        <div className="wizard-top-row">
          <div>
            <span className="badge badge-primary">SCR-05 • Quản lý lịch hẹn & Bệnh án điện tử</span>
            <h1 className="section-title">Lịch khám của tôi & Hồ sơ sức khỏe</h1>
            <p className="section-subtitle">
              Theo dõi lịch hẹn sắp tới, tự hủy/đổi lịch đúng quy định (trước giờ khám ≥ 4 giờ) và
              tra cứu, in đơn thuốc đã hoàn thành.
            </p>
          </div>

          <div className="appointments-header-actions">
            {isFallbackMode && <span className="badge badge-primary">Dữ liệu mẫu đồng bộ DB</span>}
            <button
              type="button"
              className="btn btn-secondary"
              onClick={() => void loadData()}
              disabled={loading}
            >
              <RefreshCw size={15} aria-hidden="true" />
              <span>Tải lại</span>
            </button>
            <Link to="/patient/booking" className="btn btn-primary">
              <CalendarPlus size={16} aria-hidden="true" />
              <span>Đặt lịch khám mới</span>
            </Link>
          </div>
        </div>

        {/* Tabs Sắp tới / Lịch sử + Bộ lọc trạng thái */}
        <div className="appointments-toolbar">
          <div className="appointments-tabs" role="tablist" aria-label="Phân loại lịch khám">
            <button
              type="button"
              role="tab"
              aria-selected={activeTab === 'UPCOMING'}
              className={`appointments-tab-btn ${activeTab === 'UPCOMING' ? 'is-active' : ''}`}
              onClick={() => {
                setActiveTab('UPCOMING');
                setStatusFilter('ALL');
              }}
            >
              <span>Sắp tới ({upcomingList.length})</span>
            </button>
            <button
              type="button"
              role="tab"
              aria-selected={activeTab === 'HISTORY'}
              className={`appointments-tab-btn ${activeTab === 'HISTORY' ? 'is-active' : ''}`}
              onClick={() => {
                setActiveTab('HISTORY');
                setStatusFilter('ALL');
              }}
            >
              <span>Lịch sử ({historyList.length})</span>
            </button>
          </div>

          <div className="appointments-filter">
            <label htmlFor="appt-status-filter" className="form-label">
              Lọc trạng thái:
            </label>
            <select
              id="appt-status-filter"
              className="form-input"
              value={statusFilter}
              onChange={(e) => setStatusFilter(e.target.value)}
            >
              <option value="ALL">Tất cả trạng thái</option>
              {activeTab === 'UPCOMING' ? (
                <>
                  <option value="PENDING">Chờ xác nhận (PENDING)</option>
                  <option value="CONFIRMED">Đã xác nhận (CONFIRMED)</option>
                  <option value="CHECKED_IN">Đã check-in (CHECKED_IN)</option>
                </>
              ) : (
                <>
                  <option value="COMPLETED">Hoàn thành khám (COMPLETED)</option>
                  <option value="CANCELLED">Đã hủy (CANCELLED)</option>
                  <option value="REJECTED">Từ chối (REJECTED)</option>
                  <option value="NO_SHOW">Vắng mặt (NO_SHOW)</option>
                </>
              )}
            </select>
          </div>
        </div>
      </section>

      {actionNotice && (
        <div className="no-print">
          <AlertBanner variant="success" title="Cập nhật lịch khám thành công">
            {actionNotice}
          </AlertBanner>
        </div>
      )}

      {pageError && (
        <div className="no-print">
          <AlertBanner variant="error" title="Không thể tải danh sách lịch khám">
            {pageError}
          </AlertBanner>
        </div>
      )}

      {/* Danh sách thẻ lịch khám */}
      <div className="appointments-list no-print">
        {loading ? (
          <div className="card" aria-busy="true">
            <div className="skeleton-line skeleton-title" />
            <div className="skeleton-line skeleton-text" />
            <p className="field-hint">Đang tải danh sách lịch khám của bạn...</p>
          </div>
        ) : displayedList.length === 0 ? (
          <div className="card empty-state">
            <Calendar size={36} className="empty-state-icon" aria-hidden="true" />
            <h3>
              {activeTab === 'UPCOMING'
                ? 'Bạn chưa có lịch khám nào sắp tới'
                : 'Chưa có lịch sử khám bệnh khớp bộ lọc'}
            </h3>
            <p>
              Bạn có thể sử dụng Trợ lý AI để được gợi ý chuyên khoa phù hợp hoặc đặt lịch trực tiếp
              với đội ngũ bác sĩ của phòng khám.
            </p>
            <div className="ai-fallback-links">
              <Link to="/patient/booking" className="btn btn-primary">
                <CalendarPlus size={16} aria-hidden="true" />
                <span>Đặt lịch khám ngay</span>
              </Link>
              <Link to="/patient/ai-triage" className="btn btn-secondary">
                <span>Hỏi AI gợi ý chuyên khoa</span>
              </Link>
            </div>
          </div>
        ) : (
          displayedList.map((item) => {
            const isUpcomingStatus =
              item.status === 'PENDING' || item.status === 'CONFIRMED';
            const showRuleRestriction =
              isUpcomingStatus && (!item.canCancel || !item.canReschedule);
            const hasEmr =
              item.status === 'COMPLETED' ||
              item.hasMedicalRecord ||
              recordByAppointmentId.has(item.id);

            return (
              <article
                key={item.id}
                className="card appointment-card"
                data-testid={`appointment-card-${item.id}`}
              >
                <div className="appointment-card-top">
                  <div className="appointment-code-group">
                    <span className="appointment-code">{item.appointmentCode}</span>
                    <span className={`appt-badge status-${item.status.toLowerCase()}`}>
                      {APPOINTMENT_STATUS_LABELS[item.status]}
                    </span>
                    {item.rescheduleCount > 0 && (
                      <span className="badge badge-primary">
                        Đã đổi {item.rescheduleCount}/2 lần
                      </span>
                    )}
                  </div>

                  <div className="appointment-datetime">
                    <span>
                      <Calendar size={15} aria-hidden="true" />
                      <strong>{formatDateVN(`${item.slotDate}T00:00:00+07:00`)}</strong>
                    </span>
                    <span>
                      <Clock size={15} aria-hidden="true" />
                      <strong>
                        {formatSlotTime(item.startTime)} – {formatSlotTime(item.endTime)}
                      </strong>
                    </span>
                  </div>
                </div>

                {item.requiresReschedule && (
                  <AlertBanner
                    variant="warning"
                    title="Bác sĩ có lịch nghỉ đột xuất — Vui lòng chọn khung giờ mới (BR-13)"
                  >
                    Lịch hẹn này được miễn trừ giới hạn thời gian 4 giờ và không tính vào số lần đổi
                    lịch. Vui lòng nhấn Đổi lịch để chọn khung giờ mới phù hợp.
                  </AlertBanner>
                )}

                <div className="appointment-body-grid">
                  <div>
                    <span className="field-hint">Bác sĩ & Chuyên khoa</span>
                    <p className="appointment-doctor">
                      <Stethoscope size={16} aria-hidden="true" />
                      <strong>{item.doctorName}</strong> • {item.specialtyName}
                    </p>
                  </div>

                  <div>
                    <span className="field-hint">Phòng khám & Phí tham khảo</span>
                    <p className="appointment-room">
                      <Building2 size={15} aria-hidden="true" />
                      <span>{item.roomNumber}</span>
                      {typeof item.consultationFee === 'number' && (
                        <span>• {formatCurrencyVND(item.consultationFee)}</span>
                      )}
                    </p>
                  </div>

                  <div className="summary-full-row">
                    <span className="field-hint">Triệu chứng / Lý do khám</span>
                    <p className="appointment-symptoms">
                      {item.symptoms || 'Không ghi chú triệu chứng ban đầu'}
                    </p>
                  </div>

                  {item.cancelReason && (
                    <div className="summary-full-row">
                      <span className="field-hint">Lý do hủy lịch</span>
                      <p className="field-error">{item.cancelReason}</p>
                    </div>
                  )}

                  {item.rejectReason && (
                    <div className="summary-full-row">
                      <span className="field-hint">Lý do từ chối từ phòng khám</span>
                      <p className="field-error">{item.rejectReason}</p>
                    </div>
                  )}
                </div>

                {showRuleRestriction && (
                  <div className="appointment-rule-hint">
                    <AlertTriangle size={15} aria-hidden="true" />
                    <span>{getBlockedActionMessage(item)}</span>
                  </div>
                )}

                <div className="appointment-card-actions">
                  {activeTab === 'UPCOMING' && (
                    <>
                      <button
                        type="button"
                        className="btn btn-secondary"
                        onClick={() => setPrintingSlip(item)}
                      >
                        <Printer size={15} aria-hidden="true" />
                        <span>In phiếu hẹn</span>
                      </button>

                      {isUpcomingStatus && (
                        <>
                          <button
                            type="button"
                            className="btn btn-secondary"
                            disabled={!item.canReschedule && !item.requiresReschedule}
                            onClick={() => openRescheduleModal(item)}
                          >
                            <CalendarClock size={15} aria-hidden="true" />
                            <span>Đổi lịch</span>
                          </button>

                          <button
                            type="button"
                            className="btn btn-danger-outline"
                            disabled={!item.canCancel}
                            onClick={() => openCancelModal(item)}
                          >
                            <XCircle size={15} aria-hidden="true" />
                            <span>Hủy lịch</span>
                          </button>
                        </>
                      )}
                    </>
                  )}

                  {hasEmr && (
                    <button
                      type="button"
                      className="btn btn-primary"
                      onClick={() => openMedicalRecordModal(item)}
                    >
                      <FileText size={15} aria-hidden="true" />
                      <span>Xem bệnh án & đơn thuốc</span>
                    </button>
                  )}
                </div>
              </article>
            );
          })
        )}
      </div>

      {/* Modal Xác nhận Hủy lịch (FR-BOK-03) */}
      {cancellingItem && (
        <div className="modal-backdrop no-print" role="presentation">
          <div
            className="modal-card"
            role="dialog"
            aria-modal="true"
            aria-labelledby="cancel-modal-title"
          >
            <div className="modal-header">
              <h2 id="cancel-modal-title">Xác nhận hủy lịch khám</h2>
              <button
                type="button"
                className="btn btn-ghost"
                aria-label="Đóng hộp thoại hủy lịch"
                onClick={() => setCancellingItem(null)}
                disabled={submittingCancel}
              >
                <X size={18} />
              </button>
            </div>

            <p className="section-subtitle">
              Bạn đang yêu cầu hủy lịch <strong>{cancellingItem.appointmentCode}</strong> với{' '}
              <strong>{cancellingItem.doctorName}</strong> vào lúc{' '}
              <strong>
                {formatSlotTime(cancellingItem.startTime)} ngày{' '}
                {formatDateVN(`${cancellingItem.slotDate}T00:00:00+07:00`)}
              </strong>
              . Khung giờ sẽ được giải phóng ngay sau khi hủy.
            </p>

            {cancelApiError && (
              <AlertBanner variant="error" title="Không thể hủy lịch khám">
                {cancelApiError}
              </AlertBanner>
            )}

            <div className="form-field">
              <label htmlFor="cancel-reason-input" className="form-label">
                Lý do hủy lịch <span className="form-required">*</span>
              </label>
              <textarea
                id="cancel-reason-input"
                rows={3}
                maxLength={500}
                className={`form-input ${cancelFieldError ? 'is-invalid' : ''}`}
                placeholder="Nhập lý do hủy lịch (5–500 ký tự), ví dụ: Bận công việc đột xuất..."
                value={cancelReason}
                onChange={(e) => {
                  setCancelReason(e.target.value);
                  if (cancelFieldError) setCancelFieldError(null);
                }}
                disabled={submittingCancel}
              />
              {cancelFieldError && (
                <p className="field-error" role="alert">
                  {cancelFieldError}
                </p>
              )}
            </div>

            <div className="modal-actions">
              <button
                type="button"
                className="btn btn-secondary"
                onClick={() => setCancellingItem(null)}
                disabled={submittingCancel}
              >
                <span>Giữ lại lịch hẹn</span>
              </button>
              <button
                type="button"
                className="btn btn-danger-outline"
                onClick={() => void handleConfirmCancel()}
                disabled={submittingCancel}
              >
                <span>{submittingCancel ? 'Đang hủy lịch...' : 'Xác nhận hủy'}</span>
              </button>
            </div>
          </div>
        </div>
      )}

      {/* Modal Đổi khung giờ khám (FR-BOK-04) */}
      {reschedulingItem && (
        <div className="modal-backdrop no-print" role="presentation">
          <div
            className="modal-card modal-card-lg"
            role="dialog"
            aria-modal="true"
            aria-labelledby="reschedule-modal-title"
          >
            <div className="modal-header">
              <h2 id="reschedule-modal-title">Đổi khung giờ khám</h2>
              <button
                type="button"
                className="btn btn-ghost"
                aria-label="Đóng hộp thoại đổi lịch"
                onClick={() => setReschedulingItem(null)}
                disabled={submittingReschedule}
              >
                <X size={18} />
              </button>
            </div>

            <p className="section-subtitle">
              Lịch hiện tại: <strong>{reschedulingItem.appointmentCode}</strong> •{' '}
              <strong>{reschedulingItem.doctorName}</strong> ({formatSlotTime(reschedulingItem.startTime)}{' '}
              ngày {formatDateVN(`${reschedulingItem.slotDate}T00:00:00+07:00`)}). Số lần đã đổi:{' '}
              <strong>{reschedulingItem.rescheduleCount}/2</strong>.
            </p>

            {rescheduleError && (
              <AlertBanner variant="error" title="Không thể đổi lịch khám">
                {rescheduleError}
              </AlertBanner>
            )}

            <div className="form-field date-picker-field">
              <label htmlFor="reschedule-date-input" className="form-label">
                Chọn ngày khám mới (trong 30 ngày tới)
              </label>
              <input
                id="reschedule-date-input"
                type="date"
                className="form-input"
                min={minDate}
                max={maxDate}
                value={rescheduleDate}
                onChange={(e) => handleChangeRescheduleDate(e.target.value)}
                disabled={submittingReschedule}
              />
            </div>

            {loadingRescheduleSlots ? (
              <p className="field-hint">Đang tải khung giờ trống...</p>
            ) : rescheduleSlots.length === 0 ? (
              <p className="field-hint">
                Không có ca làm việc vào ngày đã chọn. Vui lòng chọn ngày khác.
              </p>
            ) : (
              <div className="slot-grid">
                {rescheduleSlots.map((slot) => {
                  const isSameOldSlot = slot.id === reschedulingItem.timeSlotId;
                  const isDisabled = slot.status !== 'AVAILABLE' || isSameOldSlot;
                  const isSelected = selectedNewSlotId === slot.id;
                  return (
                    <button
                      key={slot.id}
                      type="button"
                      disabled={isDisabled}
                      aria-pressed={isSelected}
                      onClick={() => setSelectedNewSlotId(slot.id)}
                      className={`slot-btn slot-${slot.status.toLowerCase()} ${isSelected ? 'is-selected' : ''}`}
                    >
                      <span className="slot-time">
                        {formatSlotTime(slot.startTime)} – {formatSlotTime(slot.endTime)}
                      </span>
                      <span className="slot-status-text">
                        {slot.status === 'BLOCKED' && <Lock size={12} aria-hidden="true" />}
                        {isSameOldSlot
                          ? 'Giờ hiện tại'
                          : slot.status === 'AVAILABLE'
                            ? 'Còn trống'
                            : slot.status === 'FULL'
                              ? 'Đã đầy'
                              : 'Tạm khóa'}
                      </span>
                    </button>
                  );
                })}
              </div>
            )}

            <div className="form-field">
              <label htmlFor="reschedule-reason-input" className="form-label">
                Lý do đổi lịch (tùy chọn)
              </label>
              <input
                id="reschedule-reason-input"
                type="text"
                maxLength={500}
                className="form-input"
                placeholder="Ví dụ: Đổi sang khung giờ muộn hơn 30 phút..."
                value={rescheduleReason}
                onChange={(e) => setRescheduleReason(e.target.value)}
                disabled={submittingReschedule}
              />
            </div>

            <div className="modal-actions">
              <button
                type="button"
                className="btn btn-secondary"
                onClick={() => setReschedulingItem(null)}
                disabled={submittingReschedule}
              >
                <span>Đóng</span>
              </button>
              <button
                type="button"
                className="btn btn-primary"
                disabled={!selectedNewSlotId || submittingReschedule}
                onClick={() => void handleConfirmReschedule()}
              >
                <span>
                  {submittingReschedule ? 'Đang chuyển khung giờ...' : 'Xác nhận đổi lịch'}
                </span>
              </button>
            </div>
          </div>
        </div>
      )}

      {/* Modal Xem chi tiết Hồ sơ bệnh án & Đơn thuốc + In A4/A5 (FR-EMR-02) */}
      {viewingRecord && (
        <div className="modal-backdrop printable-modal-backdrop" role="presentation">
          <div
            className="modal-card modal-card-lg printable-modal-card"
            role="dialog"
            aria-modal="true"
            aria-labelledby="emr-modal-title"
          >
            <div className="modal-header no-print">
              <h2 id="emr-modal-title">Hồ sơ bệnh án & Đơn thuốc</h2>
              <button
                type="button"
                className="btn btn-ghost"
                aria-label="Đóng hồ sơ bệnh án"
                onClick={() => setViewingRecord(null)}
              >
                <X size={18} />
              </button>
            </div>

            {viewingRecord.record ? (
              <div className="print-slip-box">
                <div className="print-slip-header">
                  <div>
                    <strong>PHÒNG KHÁM ĐA KHOA CABS</strong>
                    <p>Phiếu tóm tắt Hồ sơ bệnh án & Đơn thuốc ngoại trú</p>
                  </div>
                  <div className="print-slip-code">
                    <span>Mã buổi khám</span>
                    <strong>{viewingRecord.appointment.appointmentCode}</strong>
                  </div>
                </div>

                <dl className="booking-summary-grid">
                  <div>
                    <dt>Ngày khám</dt>
                    <dd>{formatDateVN(`${viewingRecord.record.visitDate}T00:00:00+07:00`)}</dd>
                  </div>
                  <div>
                    <dt>Bác sĩ điều trị</dt>
                    <dd>
                      {viewingRecord.record.doctorName} ({viewingRecord.record.specialtyName})
                    </dd>
                  </div>
                  <div className="summary-full-row">
                    <dt>Triệu chứng lâm sàng</dt>
                    <dd>{viewingRecord.record.chiefComplaint}</dd>
                  </div>
                  <div className="summary-full-row">
                    <dt>Chỉ số sinh hiệu</dt>
                    <dd>{formatVitalSigns(viewingRecord.record.vitalSigns)}</dd>
                  </div>
                  <div className="summary-full-row">
                    <dt>Chẩn đoán xác định</dt>
                    <dd className="emr-diagnosis-text">
                      {viewingRecord.record.diagnosis}
                      {viewingRecord.record.icd10Code
                        ? ` (ICD-10: ${viewingRecord.record.icd10Code})`
                        : ''}
                    </dd>
                  </div>
                  {viewingRecord.record.labResults && (
                    <div className="summary-full-row">
                      <dt>Kết quả cận lâm sàng</dt>
                      <dd>{viewingRecord.record.labResults}</dd>
                    </div>
                  )}
                </dl>

                <div className="emr-prescription-section">
                  <h3>
                    <Pill size={16} aria-hidden="true" /> Đơn thuốc chỉ định
                  </h3>
                  {viewingRecord.record.prescriptions.length === 0 ? (
                    <p className="field-hint">Buổi khám này không kê đơn thuốc.</p>
                  ) : (
                    <div className="table-responsive">
                      <table className="emr-prescription-table">
                        <thead>
                          <tr>
                            <th>#</th>
                            <th>Tên thuốc</th>
                            <th>Liều dùng</th>
                            <th>Tần suất</th>
                            <th>Số ngày</th>
                            <th>Hướng dẫn sử dụng</th>
                          </tr>
                        </thead>
                        <tbody>
                          {viewingRecord.record.prescriptions.map((rx, index) => (
                            <tr key={rx.id || index}>
                              <td>{index + 1}</td>
                              <td>
                                <strong>{rx.medicineName}</strong>
                              </td>
                              <td>{rx.dosage}</td>
                              <td>{rx.frequency}</td>
                              <td>{rx.durationDays} ngày</td>
                              <td>{rx.instructions || 'Theo chỉ dẫn bác sĩ'}</td>
                            </tr>
                          ))}
                        </tbody>
                      </table>
                    </div>
                  )}
                </div>

                <dl className="booking-summary-grid">
                  {viewingRecord.record.doctorNotes && (
                    <div className="summary-full-row">
                      <dt>Lời dặn của bác sĩ</dt>
                      <dd>{viewingRecord.record.doctorNotes}</dd>
                    </div>
                  )}
                  {viewingRecord.record.addendumNotes && (
                    <div className="summary-full-row">
                      <dt>Ghi chú bổ sung (Addendum — BR-17)</dt>
                      <dd style={{ whiteSpace: 'pre-line' }}>
                        {viewingRecord.record.addendumNotes}
                      </dd>
                    </div>
                  )}
                  {viewingRecord.record.followUpDate && (
                    <div>
                      <dt>Ngày hẹn tái khám</dt>
                      <dd>{formatDateVN(`${viewingRecord.record.followUpDate}T00:00:00+07:00`)}</dd>
                    </div>
                  )}
                </dl>
              </div>
            ) : (
              <div className="empty-state">
                <FileText size={32} className="empty-state-icon" aria-hidden="true" />
                <h3>Chưa có bản ghi bệnh án chi tiết</h3>
                <p>Bác sĩ đang hoàn thiện hồ sơ bệnh án cho buổi khám này.</p>
              </div>
            )}

            <div className="modal-actions no-print">
              <button
                type="button"
                className="btn btn-secondary"
                onClick={() => setViewingRecord(null)}
              >
                <span>Đóng</span>
              </button>
              {viewingRecord.record && (
                <button
                  type="button"
                  className="btn btn-primary"
                  onClick={() => window.print()}
                >
                  <Printer size={15} aria-hidden="true" />
                  <span>In bệnh án / đơn thuốc</span>
                </button>
              )}
            </div>
          </div>
        </div>
      )}

      {/* Modal In phiếu hẹn sắp tới (SCR-05 @media print) */}
      {printingSlip && (
        <div className="modal-backdrop printable-modal-backdrop" role="presentation">
          <div
            className="modal-card printable-modal-card"
            role="dialog"
            aria-modal="true"
            aria-labelledby="slip-modal-title"
          >
            <div className="modal-header no-print">
              <h2 id="slip-modal-title">Phiếu hẹn khám bệnh</h2>
              <button
                type="button"
                className="btn btn-ghost"
                aria-label="Đóng phiếu hẹn"
                onClick={() => setPrintingSlip(null)}
              >
                <X size={18} />
              </button>
            </div>

            <div className="print-slip-box">
              <div className="print-slip-header">
                <div>
                  <strong>PHÒNG KHÁM ĐA KHOA CABS</strong>
                  <p>Phiếu hẹn khám bệnh ngoại trú</p>
                </div>
                <div className="print-slip-code">
                  <span>Mã lịch hẹn</span>
                  <strong>{printingSlip.appointmentCode}</strong>
                </div>
              </div>

              <dl className="booking-summary-grid">
                <div>
                  <dt>Trạng thái</dt>
                  <dd>{APPOINTMENT_STATUS_LABELS[printingSlip.status]}</dd>
                </div>
                <div>
                  <dt>Chuyên khoa</dt>
                  <dd>{printingSlip.specialtyName}</dd>
                </div>
                <div>
                  <dt>Bác sĩ</dt>
                  <dd>{printingSlip.doctorName}</dd>
                </div>
                <div>
                  <dt>Phòng khám</dt>
                  <dd>{printingSlip.roomNumber}</dd>
                </div>
                <div>
                  <dt>Ngày khám</dt>
                  <dd>{formatDateVN(`${printingSlip.slotDate}T00:00:00+07:00`)}</dd>
                </div>
                <div>
                  <dt>Giờ hẹn</dt>
                  <dd>
                    {formatSlotTime(printingSlip.startTime)} –{' '}
                    {formatSlotTime(printingSlip.endTime)}
                  </dd>
                </div>
                <div className="summary-full-row">
                  <dt>Lưu ý khi đến khám</dt>
                  <dd>
                    Quý khách vui lòng có mặt tại quầy Lễ tân trước giờ hẹn 15 phút để check-in và
                    mang theo CCCD/giấy tờ tùy thân.
                  </dd>
                </div>
              </dl>
            </div>

            <div className="modal-actions no-print">
              <button
                type="button"
                className="btn btn-secondary"
                onClick={() => setPrintingSlip(null)}
              >
                <span>Đóng</span>
              </button>
              <button
                type="button"
                className="btn btn-primary"
                onClick={() => window.print()}
              >
                <Printer size={15} aria-hidden="true" />
                <span>In phiếu hẹn</span>
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
