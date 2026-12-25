import {
  AlertTriangle,
  Calendar,
  CalendarOff,
  CheckCircle2,
  Clock,
  FileText,
  Phone,
  RefreshCw,
  Search,
  Sparkles,
  Stethoscope,
  UserCheck,
  X,
} from 'lucide-react';
import { useCallback, useEffect, useMemo, useState, type FormEvent } from 'react';
import { useNavigate } from 'react-router-dom';
import { doctorApi } from '../../api/doctorApi';
import { AlertBanner } from '../../components/AlertBanner';
import { useAuth } from '../../hooks/useAuth';
import type {
  CreateDoctorLeaveRequest,
  DoctorAppointmentItem,
  DoctorLeaveItem,
  LeaveType,
} from '../../types/doctor';
import {
  APPOINTMENT_STATUS_LABELS,
  type AppointmentStatus,
} from '../../types/patient';
import {
  formatDateTimeVN,
  formatDateVN,
  formatSlotTime,
  getClinicDateISO,
} from '../../utils/dateTime';
import { normalizeApiError } from '../../utils/errorHandler';
import { validateDoctorLeaveForm } from '../../utils/validation';

type StatusChip = 'ALL' | AppointmentStatus;

const STATUS_CHIPS: Array<{ value: StatusChip; label: string }> = [
  { value: 'ALL', label: 'Tất cả ca' },
  { value: 'CHECKED_IN', label: 'Đang chờ khám (Checked-in)' },
  { value: 'CONFIRMED', label: 'Sắp tới (Đã xác nhận)' },
  { value: 'COMPLETED', label: 'Đã hoàn thành' },
  { value: 'PENDING', label: 'Chờ lễ tân duyệt' },
  { value: 'NO_SHOW', label: 'Vắng mặt (No-show)' },
];

const LEAVE_STATUS_LABELS: Record<DoctorLeaveItem['status'], string> = {
  PENDING: 'Chờ Admin duyệt',
  APPROVED: 'Đã áp dụng',
  REJECTED: 'Từ chối',
};

function hasNotableAllergy(allergies?: string | null): boolean {
  const trimmed = allergies?.trim() ?? '';
  if (!trimmed) return false;
  return !trimmed.toLowerCase().includes('không ghi nhận');
}

function getGenderLabel(gender?: string | null): string {
  if (gender === 'MALE') return 'Nam';
  if (gender === 'FEMALE') return 'Nữ';
  if (gender === 'OTHER') return 'Khác';
  return 'Chưa rõ';
}

export function DoctorSchedulePage() {
  const { user } = useAuth();
  const navigate = useNavigate();
  const todayISO = getClinicDateISO(0);
  const tomorrowISO = getClinicDateISO(1);

  const [selectedDate, setSelectedDate] = useState<string>('');
  const [statusFilter, setStatusFilter] = useState<StatusChip>('ALL');
  const [keyword, setKeyword] = useState<string>('');

  const [appointments, setAppointments] = useState<DoctorAppointmentItem[]>([]);
  const [leaves, setLeaves] = useState<DoctorLeaveItem[]>([]);
  const [loading, setLoading] = useState<boolean>(true);
  const [errorMsg, setErrorMsg] = useState<string | null>(null);
  const [feedbackMsg, setFeedbackMsg] = useState<string | null>(null);
  const [isFallbackMode, setIsFallbackMode] = useState<boolean>(false);

  // Modal Đăng ký lịch nghỉ (FR-SCH-02)
  const [leaveModalOpen, setLeaveModalOpen] = useState<boolean>(false);
  const [leaveForm, setLeaveForm] = useState<CreateDoctorLeaveRequest>({
    leaveType: 'PLANNED',
    startDateTime: `${tomorrowISO}T08:00`,
    endDateTime: `${tomorrowISO}T17:00`,
    reason: '',
  });
  const [leaveFieldErrors, setLeaveFieldErrors] = useState<Record<string, string>>({});
  const [leaveApiError, setLeaveApiError] = useState<string | null>(null);
  const [submittingLeave, setSubmittingLeave] = useState<boolean>(false);

  const loadScheduleData = useCallback(async () => {
    setLoading(true);
    setErrorMsg(null);
    try {
      const [apptRes, leaveRes] = await Promise.all([
        doctorApi.getAppointments({
          date: selectedDate || undefined,
        }),
        doctorApi.getMyLeaves(),
      ]);
      setAppointments(apptRes.data);
      setLeaves(leaveRes.data);
      setIsFallbackMode(apptRes.isFallback || leaveRes.isFallback);
    } catch (error) {
      setErrorMsg(normalizeApiError(error).message);
    } finally {
      setLoading(false);
    }
  }, [selectedDate]);

  useEffect(() => {
    void loadScheduleData();
  }, [loadScheduleData]);

  const kpiCounts = useMemo(() => {
    const total = appointments.length;
    const checkedIn = appointments.filter((a) => a.status === 'CHECKED_IN').length;
    const confirmed = appointments.filter((a) => a.status === 'CONFIRMED').length;
    const completed = appointments.filter((a) => a.status === 'COMPLETED').length;
    const allergyCases = appointments.filter((a) => hasNotableAllergy(a.patient.allergies)).length;
    return { total, checkedIn, confirmed, completed, allergyCases };
  }, [appointments]);

  const filteredAppointments = useMemo(() => {
    let list = [...appointments];

    if (statusFilter !== 'ALL') {
      list = list.filter((item) => item.status === statusFilter);
    }

    const kw = keyword.trim().toLowerCase();
    if (kw) {
      list = list.filter(
        (item) =>
          item.appointmentCode.toLowerCase().includes(kw) ||
          item.patient.fullName.toLowerCase().includes(kw) ||
          item.patient.patientCode.toLowerCase().includes(kw) ||
          item.patient.phone.toLowerCase().includes(kw),
      );
    }

    const priority: Record<AppointmentStatus, number> = {
      CHECKED_IN: 0,
      CONFIRMED: 1,
      PENDING: 2,
      COMPLETED: 3,
      NO_SHOW: 4,
      CANCELLED: 5,
      REJECTED: 6,
    };

    return list.sort((a, b) => {
      const pDiff = priority[a.status] - priority[b.status];
      if (pDiff !== 0) return pDiff;
      if (a.status === 'CHECKED_IN' && b.status === 'CHECKED_IN') {
        return (a.queueNumber ?? 999) - (b.queueNumber ?? 999);
      }
      return `${a.slotDate}T${formatSlotTime(a.startTime)}`.localeCompare(
        `${b.slotDate}T${formatSlotTime(b.startTime)}`,
      );
    });
  }, [appointments, statusFilter, keyword]);

  // Ước tính số lịch hẹn bị ảnh hưởng trong khoảng nghỉ đang chọn (FR-SCH-02 Bước 3)
  const affectedLeavePreview = useMemo(() => {
    const start = leaveForm.startDateTime.trim();
    const end = leaveForm.endDateTime.trim();
    if (!start || !end || end <= start) {
      return { affectedPendingOrConfirmed: 0, hasCheckedInConflict: false };
    }

    let affectedPendingOrConfirmed = 0;
    let hasCheckedInConflict = false;

    appointments.forEach((appt) => {
      const apptStart = `${appt.slotDate}T${formatSlotTime(appt.startTime)}`;
      const apptEnd = `${appt.slotDate}T${formatSlotTime(appt.endTime)}`;
      if (apptStart < end && apptEnd > start) {
        if (appt.status === 'CHECKED_IN') {
          hasCheckedInConflict = true;
        } else if (appt.status === 'PENDING' || appt.status === 'CONFIRMED') {
          affectedPendingOrConfirmed += 1;
        }
      }
    });

    return { affectedPendingOrConfirmed, hasCheckedInConflict };
  }, [appointments, leaveForm.startDateTime, leaveForm.endDateTime]);

  function openLeaveModal() {
    setLeaveFieldErrors({});
    setLeaveApiError(null);
    setLeaveForm({
      leaveType: 'PLANNED',
      startDateTime: `${tomorrowISO}T08:00`,
      endDateTime: `${tomorrowISO}T17:00`,
      reason: '',
    });
    setLeaveModalOpen(true);
  }

  async function handleSubmitLeave(event: FormEvent) {
    event.preventDefault();
    setLeaveApiError(null);

    const errors = validateDoctorLeaveForm(leaveForm);
    if (Object.keys(errors).length > 0) {
      setLeaveFieldErrors(errors);
      return;
    }
    setLeaveFieldErrors({});

    setSubmittingLeave(true);
    try {
      const { data } = await doctorApi.requestLeave(leaveForm);
      setLeaves((prev) => [data, ...prev]);
      setLeaveModalOpen(false);
      setFeedbackMsg(
        data.status === 'APPROVED'
          ? `Lịch nghỉ đã được áp dụng (${data.affectedAppointmentCount} lịch hẹn liên quan được thông báo đổi lịch theo BR-13).`
          : 'Đã gửi yêu cầu đăng ký lịch nghỉ (PENDING). Quản trị viên sẽ phê duyệt và khóa khung giờ tương ứng.',
      );
    } catch (error) {
      const normalized = normalizeApiError(error);
      setLeaveApiError(normalized.message);
      if (Object.keys(normalized.fieldErrors).length > 0) {
        setLeaveFieldErrors(normalized.fieldErrors);
      }
    } finally {
      setSubmittingLeave(false);
    }
  }

  return (
    <div className="appointments-stack">
      <section className="card rc-hero-card">
        <div className="rc-hero-top">
          <div>
            <span className="badge badge-info">SCR-08 • Không gian làm việc Bác sĩ</span>
            <h1 className="rc-page-title">Lịch khám của Bác sĩ</h1>
            <p className="rc-page-subtitle">
              Xin chào <strong>{user?.fullName ?? 'Bác sĩ'}</strong> — Theo dõi hàng chờ bệnh nhân đã
              Check-in theo số thứ tự, xem trước cảnh báo dị ứng, tóm tắt bệnh án bằng AI và lập hồ sơ
              bệnh án điện tử (EMR).
            </p>
          </div>

          <div className="rc-hero-actions">
            <button
              type="button"
              className="btn btn-secondary"
              onClick={() => void loadScheduleData()}
              disabled={loading}
            >
              <RefreshCw size={16} />
              <span>Làm mới ca khám</span>
            </button>
            <button type="button" className="btn btn-primary" onClick={openLeaveModal}>
              <CalendarOff size={16} />
              <span>Đăng ký lịch nghỉ</span>
            </button>
          </div>
        </div>

        {isFallbackMode && (
          <AlertBanner variant="info" title="Chế độ dữ liệu mẫu cục bộ">
            API lịch khám Bác sĩ chưa kết nối Backend nên hệ thống hiển thị dữ liệu ca khám mẫu khớp
            CSDL V4 để kiểm thử đầy đủ luồng khám bệnh.
          </AlertBanner>
        )}

        {feedbackMsg && <AlertBanner variant="success">{feedbackMsg}</AlertBanner>}
        {errorMsg && (
          <AlertBanner variant="error" title="Không thể tải lịch khám">
            {errorMsg}
          </AlertBanner>
        )}

        <div className="rc-kpi-grid" aria-label="Thống kê nhanh ca khám bác sĩ">
          <div className="card rc-kpi-card">
            <span className="rc-kpi-label">Tổng số lịch hiển thị</span>
            <strong className="rc-kpi-value">{kpiCounts.total}</strong>
            <span className="rc-kpi-hint">
              {selectedDate ? `Ngày ${formatDateVN(selectedDate)}` : 'Toàn bộ ca khám'}
            </span>
          </div>
          <div className="card rc-kpi-card rc-kpi-checkedin">
            <span className="rc-kpi-label">Đang chờ khám (Checked-in)</span>
            <strong className="rc-kpi-value">{kpiCounts.checkedIn}</strong>
            <span className="rc-kpi-hint">Ưu tiên gọi theo STT phòng khám</span>
          </div>
          <div className="card rc-kpi-card rc-kpi-confirmed">
            <span className="rc-kpi-label">Sắp tới (Đã xác nhận)</span>
            <strong className="rc-kpi-value">{kpiCounts.confirmed}</strong>
            <span className="rc-kpi-hint">Có thể xem trước Tóm tắt AI</span>
          </div>
          <div className="card rc-kpi-card rc-kpi-done">
            <span className="rc-kpi-label">Đã hoàn thành khám</span>
            <strong className="rc-kpi-value">{kpiCounts.completed}</strong>
            <span className="rc-kpi-hint">Đã lưu bệnh án & đơn thuốc</span>
          </div>
          <div className="card rc-kpi-card dr-kpi-allergy">
            <span className="rc-kpi-label">Ca có tiền sử dị ứng</span>
            <strong className="rc-kpi-value">{kpiCounts.allergyCases}</strong>
            <span className="rc-kpi-hint">Cảnh báo đỏ khi kê đơn thuốc</span>
          </div>
        </div>
      </section>

      <section className="card rc-filter-card" aria-label="Bộ lọc ca khám bác sĩ">
        <div className="dr-filter-grid">
          <div className="form-group">
            <label className="form-label" htmlFor="dr-date-filter">
              Ngày khám
            </label>
            <div className="rc-date-control-row">
              <input
                id="dr-date-filter"
                type="date"
                className="form-input"
                value={selectedDate}
                onChange={(e) => setSelectedDate(e.target.value)}
              />
              <div className="rc-quick-date-pills">
                <button
                  type="button"
                  className={`chip-btn ${selectedDate === todayISO ? 'is-active' : ''}`}
                  onClick={() => setSelectedDate(todayISO)}
                >
                  Hôm nay
                </button>
                <button
                  type="button"
                  className={`chip-btn ${selectedDate === tomorrowISO ? 'is-active' : ''}`}
                  onClick={() => setSelectedDate(tomorrowISO)}
                >
                  Ngày mai
                </button>
                <button
                  type="button"
                  className={`chip-btn ${selectedDate === '' ? 'is-active' : ''}`}
                  onClick={() => setSelectedDate('')}
                >
                  Tất cả ngày
                </button>
              </div>
            </div>
          </div>

          <div className="form-group">
            <label className="form-label" htmlFor="dr-keyword-search">
              Tìm nhanh bệnh nhân trong ca
            </label>
            <div className="dr-search-input-wrap">
              <Search size={16} className="dr-search-icon" aria-hidden="true" />
              <input
                id="dr-keyword-search"
                type="search"
                className="form-input dr-search-input"
                placeholder="Tìm mã hẹn APT-..., tên BN, mã PAT-... hoặc SĐT"
                value={keyword}
                onChange={(e) => setKeyword(e.target.value)}
              />
            </div>
          </div>
        </div>

        <div className="rc-status-chips" role="group" aria-label="Lọc theo trạng thái lịch khám">
          {STATUS_CHIPS.map((chip) => (
            <button
              key={chip.value}
              type="button"
              className={`chip-btn ${statusFilter === chip.value ? 'is-active' : ''}`}
              onClick={() => setStatusFilter(chip.value)}
            >
              {chip.label}
            </button>
          ))}
        </div>
      </section>

      <section className="card rc-table-card" aria-label="Danh sách bệnh nhân theo lịch khám">
        {loading ? (
          <div className="rc-loading-box">
            <p>Đang tải danh sách bệnh nhân theo ca khám...</p>
          </div>
        ) : filteredAppointments.length === 0 ? (
          <div className="empty-state-box">
            <Stethoscope size={36} aria-hidden="true" />
            <h3>Không có lịch khám nào khớp bộ lọc</h3>
            <p>
              Hãy chọn &ldquo;Tất cả ngày&rdquo; hoặc xóa từ khóa tìm kiếm để xem toàn bộ danh sách ca
              khám được phân công.
            </p>
            <div className="rc-empty-actions">
              <button
                type="button"
                className="btn btn-secondary"
                onClick={() => {
                  setSelectedDate('');
                  setStatusFilter('ALL');
                  setKeyword('');
                }}
              >
                Đặt lại bộ lọc
              </button>
            </div>
          </div>
        ) : (
          <div className="table-responsive">
            <table className="rc-dispatch-table">
              <thead>
                <tr>
                  <th>STT & Khung giờ</th>
                  <th>Bệnh nhân & Cảnh báo y tế</th>
                  <th>Lý do khám / Triệu chứng</th>
                  <th>Trạng thái</th>
                  <th>Thao tác lâm sàng</th>
                </tr>
              </thead>
              <tbody>
                {filteredAppointments.map((appt) => {
                  const notableAllergy = hasNotableAllergy(appt.patient.allergies);
                  const isCheckedIn = appt.status === 'CHECKED_IN';

                  return (
                    <tr
                      key={appt.id}
                      data-testid={`dr-appointment-row-${appt.id}`}
                      className={isCheckedIn ? 'rc-row-checkedin dr-row-checkedin-priority' : undefined}
                    >
                      <td>
                        <div className="rc-slot-cell">
                          {typeof appt.queueNumber === 'number' && (
                            <span className="rc-queue-pill">
                              <UserCheck size={13} style={{ marginRight: 4 }} />
                              STT #{appt.queueNumber}
                            </span>
                          )}
                          <strong className="rc-slot-time">
                            <Clock size={14} aria-hidden="true" />
                            {formatSlotTime(appt.startTime)} – {formatSlotTime(appt.endTime)}
                          </strong>
                          <span className="rc-slot-date">
                            <Calendar size={12} style={{ marginRight: 4, verticalAlign: 'middle' }} />
                            {formatDateVN(appt.slotDate)} • Phòng {appt.roomNumber}
                          </span>
                        </div>
                      </td>

                      <td>
                        <div className="rc-patient-cell">
                          <div className="rc-code-line">
                            <strong className="rc-patient-name">{appt.patient.fullName}</strong>
                            <span className="badge badge-neutral">{appt.patient.patientCode}</span>
                          </div>
                          <span className="rc-patient-sub">
                            {getGenderLabel(appt.patient.gender)}
                            {appt.patient.age ? ` • ${appt.patient.age} tuổi` : ''} • Nhóm máu:{' '}
                            <strong>{appt.patient.bloodType || 'UNKNOWN'}</strong>
                          </span>
                          <span className="rc-patient-sub">
                            <Phone size={12} aria-hidden="true" /> {appt.patient.phone} • Mã hẹn:{' '}
                            <strong>{appt.appointmentCode}</strong>
                          </span>
                          {notableAllergy && (
                            <span className="dr-allergy-pill" title={appt.patient.allergies ?? ''}>
                              <AlertTriangle size={12} aria-hidden="true" />
                              <span>Có tiền sử dị ứng: {appt.patient.allergies}</span>
                            </span>
                          )}
                        </div>
                      </td>

                      <td>
                        <div className="rc-doctor-cell">
                          <span className="rc-symptom-note">
                            {appt.symptoms || 'Chưa ghi nhận mô tả triệu chứng khi đặt lịch.'}
                          </span>
                          {appt.patient.chronicConditions && (
                            <span className="rc-note-text">
                              Bệnh nền: {appt.patient.chronicConditions}
                            </span>
                          )}
                        </div>
                      </td>

                      <td>
                        <div className="rc-status-cell">
                          <span className={`appt-badge status-${appt.status.toLowerCase()}`}>
                            {APPOINTMENT_STATUS_LABELS[appt.status]}
                          </span>
                          {appt.hasMedicalRecord && (
                            <span className="dr-emr-ready-tag">
                              <CheckCircle2 size={12} /> Đã lưu EMR
                            </span>
                          )}
                          {appt.isLockedAfter24h && (
                            <span className="rc-slot-date">Đã khóa sửa sau 24h (BR-17)</span>
                          )}
                        </div>
                      </td>

                      <td>
                        <div className="rc-action-group">
                          {isCheckedIn ? (
                            <button
                              type="button"
                              className="btn btn-primary rc-btn-sm"
                              onClick={() => navigate(`/doctor/emr/${appt.id}`)}
                            >
                              <Stethoscope size={14} />
                              <span>Vào khám</span>
                            </button>
                          ) : appt.status === 'CONFIRMED' ? (
                            <button
                              type="button"
                              className="btn btn-secondary rc-btn-sm"
                              onClick={() => navigate(`/doctor/emr/${appt.id}`)}
                            >
                              <Sparkles size={14} />
                              <span>Tóm tắt AI & Chuẩn bị</span>
                            </button>
                          ) : appt.status === 'COMPLETED' ? (
                            <button
                              type="button"
                              className="btn btn-secondary rc-btn-sm"
                              onClick={() => navigate(`/doctor/emr/${appt.id}`)}
                            >
                              <FileText size={14} />
                              <span>Xem Bệnh án / Đơn thuốc</span>
                            </button>
                          ) : (
                            <span className="rc-slot-date">Chờ Lễ tân điều phối</span>
                          )}
                        </div>
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
        )}
      </section>

      {leaves.length > 0 && (
        <section className="card dr-leaves-history-card" aria-label="Danh sách lịch nghỉ đã đăng ký">
          <h2 className="dr-section-heading">
            <CalendarOff size={18} /> Lịch nghỉ Bác sĩ đã đăng ký ({leaves.length})
          </h2>
          <div className="dr-leave-list">
            {leaves.map((lv) => (
              <div key={lv.id} className="dr-leave-item">
                <div>
                  <strong>
                    {lv.leaveType === 'EMERGENCY' ? 'Nghỉ đột xuất' : 'Nghỉ có kế hoạch'}
                  </strong>{' '}
                  • {formatDateTimeVN(lv.startDateTime)} → {formatDateTimeVN(lv.endDateTime)}
                  <p className="dr-leave-reason">Lý do: {lv.reason}</p>
                </div>
                <div className="dr-leave-meta">
                  <span
                    className={`badge ${
                      lv.status === 'APPROVED'
                        ? 'badge-success'
                        : lv.status === 'REJECTED'
                          ? 'badge-danger'
                          : 'badge-warning'
                    }`}
                  >
                    {LEAVE_STATUS_LABELS[lv.status]}
                  </span>
                  {lv.affectedAppointmentCount > 0 && (
                    <span className="rc-slot-date">
                      Ảnh hưởng {lv.affectedAppointmentCount} lịch hẹn
                    </span>
                  )}
                </div>
              </div>
            ))}
          </div>
        </section>
      )}

      {leaveModalOpen && (
        <div className="modal-backdrop" role="presentation">
          <div
            className="modal-card"
            role="dialog"
            aria-modal="true"
            aria-labelledby="dr-leave-dialog-title"
          >
            <div className="modal-header">
              <h2 id="dr-leave-dialog-title">Đăng ký lịch nghỉ Bác sĩ</h2>
              <button
                type="button"
                className="btn btn-secondary rc-icon-close"
                aria-label="Đóng hộp thoại"
                onClick={() => setLeaveModalOpen(false)}
              >
                <X size={16} />
              </button>
            </div>

            <p className="rc-page-subtitle">
              Hệ thống sẽ kiểm tra các khung giờ và lịch hẹn bị ảnh hưởng theo <strong>FR-SCH-02</strong>{' '}
              &amp; <strong>BR-13</strong> để tự động khóa slot và thông báo đổi lịch cho bệnh nhân.
            </p>

            {leaveApiError && <AlertBanner variant="error">{leaveApiError}</AlertBanner>}

            {affectedLeavePreview.hasCheckedInConflict && (
              <AlertBanner
                variant="error"
                title="Cảnh báo khung giờ đang có bệnh nhân Checked-in"
              >
                Khoảng thời gian này trùng với ca khám đang ở trạng thái Đã check-in (FR-SCH-02 E2).
                Vui lòng hoàn thành ca khám hoặc điều chỉnh giờ bắt đầu nghỉ.
              </AlertBanner>
            )}

            {!affectedLeavePreview.hasCheckedInConflict &&
              affectedLeavePreview.affectedPendingOrConfirmed > 0 && (
                <AlertBanner
                  variant="warning"
                  title={`Ảnh hưởng ${affectedLeavePreview.affectedPendingOrConfirmed} lịch hẹn đã đặt`}
                >
                  Khi lịch nghỉ được duyệt, các khung giờ liên quan sẽ chuyển sang BLOCKED và bệnh
                  nhân sẽ nhận thông báo ưu tiên đổi lịch miễn trừ giới hạn (BR-13).
                </AlertBanner>
              )}

            <form onSubmit={handleSubmitLeave} className="rc-new-patient-form" noValidate>
              <div className="form-group">
                <label className="form-label" htmlFor="dr-leave-type">
                  Loại lịch nghỉ
                </label>
                <select
                  id="dr-leave-type"
                  className="form-input"
                  value={leaveForm.leaveType}
                  onChange={(e) =>
                    setLeaveForm((prev) => ({
                      ...prev,
                      leaveType: e.target.value as LeaveType,
                    }))
                  }
                >
                  <option value="PLANNED">Nghỉ phép có kế hoạch (chờ Quản trị viên duyệt)</option>
                  <option value="EMERGENCY">Nghỉ đột xuất / Khẩn cấp (báo ngay cho Lễ tân & Admin)</option>
                </select>
              </div>

              <div className="profile-two-cols">
                <div className="form-group">
                  <label className="form-label" htmlFor="dr-leave-start">
                    Thời gian bắt đầu nghỉ *
                  </label>
                  <input
                    id="dr-leave-start"
                    type="datetime-local"
                    className="form-input"
                    value={leaveForm.startDateTime}
                    onChange={(e) =>
                      setLeaveForm((prev) => ({ ...prev, startDateTime: e.target.value }))
                    }
                  />
                  {leaveFieldErrors.startDateTime && (
                    <span className="field-error">{leaveFieldErrors.startDateTime}</span>
                  )}
                </div>

                <div className="form-group">
                  <label className="form-label" htmlFor="dr-leave-end">
                    Thời gian kết thúc nghỉ *
                  </label>
                  <input
                    id="dr-leave-end"
                    type="datetime-local"
                    className="form-input"
                    value={leaveForm.endDateTime}
                    onChange={(e) =>
                      setLeaveForm((prev) => ({ ...prev, endDateTime: e.target.value }))
                    }
                  />
                  {leaveFieldErrors.endDateTime && (
                    <span className="field-error">{leaveFieldErrors.endDateTime}</span>
                  )}
                </div>
              </div>

              <div className="form-group">
                <label className="form-label" htmlFor="dr-leave-reason">
                  Lý do xin nghỉ * (5–500 ký tự)
                </label>
                <textarea
                  id="dr-leave-reason"
                  rows={3}
                  className="form-input"
                  placeholder="Ví dụ: Tham dự hội nghị chuyên khoa hoặc công tác chuyên môn..."
                  value={leaveForm.reason}
                  onChange={(e) =>
                    setLeaveForm((prev) => ({ ...prev, reason: e.target.value }))
                  }
                />
                {leaveFieldErrors.reason && (
                  <span className="field-error">{leaveFieldErrors.reason}</span>
                )}
              </div>

              <div className="modal-actions">
                <button
                  type="button"
                  className="btn btn-secondary"
                  onClick={() => setLeaveModalOpen(false)}
                  disabled={submittingLeave}
                >
                  Hủy bỏ
                </button>
                <button
                  type="submit"
                  className="btn btn-primary"
                  disabled={submittingLeave}
                >
                  {submittingLeave ? 'Đang gửi...' : 'Gửi đăng ký nghỉ'}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}
    </div>
  );
}
