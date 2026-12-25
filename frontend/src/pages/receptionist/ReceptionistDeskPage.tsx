import {
  AlertTriangle,
  Ban,
  CalendarClock,
  CalendarDays,
  CheckCircle2,
  ClipboardCheck,
  Clock,
  Edit3,
  FileText,
  Lock,
  Phone,
  Printer,
  RefreshCw,
  Search,
  ShieldCheck,
  UserCheck,
  UserPlus,
  Users,
  UserX,
  X,
  XCircle,
} from 'lucide-react';
import { useCallback, useEffect, useMemo, useState, type FormEvent } from 'react';
import { clinicApi } from '../../api/clinicApi';
import { receptionistApi } from '../../api/receptionistApi';
import { AlertBanner } from '../../components/AlertBanner';
import { useAuth } from '../../hooks/useAuth';
import type { DoctorSummary, Specialty, TimeSlot } from '../../types/clinic';
import {
  APPOINTMENT_STATUS_LABELS,
  type AppointmentStatus,
  type Gender,
} from '../../types/patient';
import type {
  CreateWalkInPatientRequest,
  ReceptionistAppointmentItem,
  ReceptionistPatientItem,
  UpdateAdminPatientRequest,
} from '../../types/receptionist';
import {
  formatCurrencyVND,
  formatDateTimeVN,
  formatDateVN,
  formatSlotTime,
  getClinicDateISO,
} from '../../utils/dateTime';
import { normalizeApiError } from '../../utils/errorHandler';
import {
  validateCancelReason,
  validateCheckInNote,
  validateRejectReason,
  validateUpdateAdminPatientForm,
  validateWalkInPatientForm,
} from '../../utils/validation';

type WorkspaceTab = 'DISPATCH' | 'PATIENTS';
type StatusQuickFilter = 'ALL' | AppointmentStatus | 'CANCELLED_OR_REJECTED';

const GENDER_LABELS: Record<Gender, string> = {
  MALE: 'Nam',
  FEMALE: 'Nữ',
  OTHER: 'Khác',
};

const EMPTY_WALKIN_PATIENT_FORM: CreateWalkInPatientRequest = {
  fullName: '',
  phone: '',
  dateOfBirth: '',
  gender: 'MALE',
  email: '',
  address: '',
};

export function ReceptionistDeskPage() {
  const { user } = useAuth();
  const isAdminReadLimited = user?.role === 'ADMIN';
  const todayISO = useMemo(() => getClinicDateISO(0), []);
  const tomorrowISO = useMemo(() => getClinicDateISO(1), []);
  const maxBookingDateISO = useMemo(() => getClinicDateISO(30), []);

  // Chế độ làm việc: Bảng điều phối lịch khám | Tra cứu hồ sơ Bệnh nhân
  const [workspaceTab, setWorkspaceTab] = useState<WorkspaceTab>('DISPATCH');

  // Danh mục dùng chung
  const [specialties, setSpecialties] = useState<Specialty[]>([]);
  const [doctors, setDoctors] = useState<DoctorSummary[]>([]);

  // Dữ liệu bảng điều phối lịch khám
  const [selectedDate, setSelectedDate] = useState<string>(todayISO);
  const [statusFilter, setStatusFilter] = useState<StatusQuickFilter>('ALL');
  const [selectedDoctorId, setSelectedDoctorId] = useState<number>(0);
  const [keyword, setKeyword] = useState<string>('');

  const [appointments, setAppointments] = useState<ReceptionistAppointmentItem[]>([]);
  const [loadingAppointments, setLoadingAppointments] = useState<boolean>(true);
  const [appointmentsError, setAppointmentsError] = useState<string | null>(null);
  const [isFallbackMode, setIsFallbackMode] = useState<boolean>(false);

  // Thông báo thao tác toàn cục trên màn hình
  const [feedback, setFeedback] = useState<{
    variant: 'success' | 'error' | 'warning' | 'info';
    title?: string;
    message: string;
  } | null>(null);

  // Khoá nút theo ID lịch đang thao tác 1-click
  const [busyAppointmentId, setBusyAppointmentId] = useState<number | null>(null);

  // Modal Từ chối lịch (FR-APT-01)
  const [rejectTarget, setRejectTarget] = useState<ReceptionistAppointmentItem | null>(null);
  const [rejectReason, setRejectReason] = useState<string>('');
  const [rejectError, setRejectError] = useState<string | null>(null);
  const [submittingReject, setSubmittingReject] = useState<boolean>(false);

  // Modal Check-in bệnh nhân (FR-APT-02)
  const [checkInTarget, setCheckInTarget] = useState<ReceptionistAppointmentItem | null>(null);
  const [lateOverride, setLateOverride] = useState<boolean>(false);
  const [checkInNote, setCheckInNote] = useState<string>('');
  const [checkInError, setCheckInError] = useState<string | null>(null);
  const [submittingCheckIn, setSubmittingCheckIn] = useState<boolean>(false);

  // Modal Đánh dấu No-show (FR-APT-03)
  const [noShowTarget, setNoShowTarget] = useState<ReceptionistAppointmentItem | null>(null);
  const [noShowNote, setNoShowNote] = useState<string>('');
  const [noShowError, setNoShowError] = useState<string | null>(null);
  const [submittingNoShow, setSubmittingNoShow] = useState<boolean>(false);

  // Modal Hủy lịch hộ (FR-BOK-03 A1 / BR-11)
  const [cancelTarget, setCancelTarget] = useState<ReceptionistAppointmentItem | null>(null);
  const [cancelReason, setCancelReason] = useState<string>('');
  const [cancelError, setCancelError] = useState<string | null>(null);
  const [submittingCancel, setSubmittingCancel] = useState<boolean>(false);

  // Modal Đổi lịch hộ (FR-BOK-04)
  const [rescheduleTarget, setRescheduleTarget] = useState<ReceptionistAppointmentItem | null>(
    null,
  );
  const [rescheduleDate, setRescheduleDate] = useState<string>(todayISO);
  const [rescheduleSlots, setRescheduleSlots] = useState<TimeSlot[]>([]);
  const [loadingRescheduleSlots, setLoadingRescheduleSlots] = useState<boolean>(false);
  const [newSlotId, setNewSlotId] = useState<number | null>(null);
  const [rescheduleReason, setRescheduleReason] = useState<string>('');
  const [rescheduleError, setRescheduleError] = useState<string | null>(null);
  const [submittingReschedule, setSubmittingReschedule] = useState<boolean>(false);

  // Modal Xem / In phiếu tiếp đón & STT (tuân thủ BR-18: không có dữ liệu bệnh án)
  const [slipTarget, setSlipTarget] = useState<ReceptionistAppointmentItem | null>(null);

  // Dữ liệu Tab Tra cứu & Quản lý Bệnh nhân (FR-PAT-02)
  const [patients, setPatients] = useState<ReceptionistPatientItem[]>([]);
  const [patientSearchInput, setPatientSearchInput] = useState<string>('');
  const [loadingPatients, setLoadingPatients] = useState<boolean>(false);
  const [patientsError, setPatientsError] = useState<string | null>(null);

  // Modal Sửa thông tin hành chính bệnh nhân (FR-PAT-02 A1)
  const [editPatientTarget, setEditPatientTarget] = useState<ReceptionistPatientItem | null>(null);
  const [editPatientForm, setEditPatientForm] = useState<UpdateAdminPatientRequest>({
    fullName: '',
    phone: '',
    dateOfBirth: '',
    gender: 'MALE',
    address: '',
  });
  const [editPatientErrors, setEditPatientErrors] = useState<Record<string, string>>({});
  const [editPatientBannerError, setEditPatientBannerError] = useState<string | null>(null);
  const [submittingEditPatient, setSubmittingEditPatient] = useState<boolean>(false);

  // Modal Tạo nhanh khách Walk-in độc lập (từ tab Bệnh nhân)
  const [standaloneCreatePatientOpen, setStandaloneCreatePatientOpen] = useState<boolean>(false);

  // Modal Đặt lịch Walk-in tại quầy (FR-BOK-01 A1 + FR-PAT-02)
  const [walkInOpen, setWalkInOpen] = useState<boolean>(false);
  const [walkInPatientMode, setWalkInPatientMode] = useState<'EXISTING' | 'CREATE_NEW'>('EXISTING');
  const [walkInPatientKeyword, setWalkInPatientKeyword] = useState<string>('');
  const [selectedWalkInPatient, setSelectedWalkInPatient] =
    useState<ReceptionistPatientItem | null>(null);

  const [newPatientForm, setNewPatientForm] = useState<CreateWalkInPatientRequest>(
    EMPTY_WALKIN_PATIENT_FORM,
  );
  const [newPatientFieldErrors, setNewPatientFieldErrors] = useState<Record<string, string>>({});
  const [newPatientApiError, setNewPatientApiError] = useState<string | null>(null);
  const [newPatientDuplicateConflict, setNewPatientDuplicateConflict] = useState<boolean>(false);
  const [creatingWalkInPatient, setCreatingWalkInPatient] = useState<boolean>(false);

  const [walkInSpecialtyId, setWalkInSpecialtyId] = useState<number>(0);
  const [walkInDoctorId, setWalkInDoctorId] = useState<number>(0);
  const [walkInDate, setWalkInDate] = useState<string>(todayISO);
  const [walkInSlots, setWalkInSlots] = useState<TimeSlot[]>([]);
  const [loadingWalkInSlots, setLoadingWalkInSlots] = useState<boolean>(false);
  const [walkInSlotId, setWalkInSlotId] = useState<number | null>(null);
  const [walkInSymptoms, setWalkInSymptoms] = useState<string>('');
  const [walkInAutoCheckIn, setWalkInAutoCheckIn] = useState<boolean>(false);
  const [walkInBookingError, setWalkInBookingError] = useState<string | null>(null);
  const [submittingWalkInBooking, setSubmittingWalkInBooking] = useState<boolean>(false);

  // Tải danh mục chuyên khoa & bác sĩ
  useEffect(() => {
    let active = true;
    async function loadCatalog() {
      try {
        const [specRes, docRes] = await Promise.all([
          clinicApi.getSpecialties(),
          clinicApi.searchDoctors(),
        ]);
        if (!active) return;
        const activeSpecs = specRes.data.filter((s) => s.isActive);
        setSpecialties(activeSpecs);
        setDoctors(docRes.data);
        if (docRes.data.length > 0) {
          setWalkInDoctorId(docRes.data[0].id);
        }
      } catch {
        // Không chặn bảng điều phối nếu danh mục phụ lỗi tạm thời
      }
    }
    void loadCatalog();
    return () => {
      active = false;
    };
  }, []);

  const loadAppointments = useCallback(async (dateFilter: string) => {
    setLoadingAppointments(true);
    setAppointmentsError(null);
    try {
      const res = await receptionistApi.getAppointments({
        date: dateFilter || undefined,
      });
      setAppointments(res.data);
      setIsFallbackMode(res.isFallback);
    } catch (error) {
      setAppointmentsError(normalizeApiError(error).message);
    } finally {
      setLoadingAppointments(false);
    }
  }, []);

  useEffect(() => {
    void loadAppointments(selectedDate);
  }, [loadAppointments, selectedDate]);

  const loadPatients = useCallback(async (kw?: string) => {
    setLoadingPatients(true);
    setPatientsError(null);
    try {
      const res = await receptionistApi.searchPatients(kw);
      setPatients(res.data);
    } catch (error) {
      setPatientsError(normalizeApiError(error).message);
    } finally {
      setLoadingPatients(false);
    }
  }, []);

  useEffect(() => {
    void loadPatients();
  }, [loadPatients]);

  // Tải slot cho Modal Đặt lịch Walk-in
  const loadWalkInDoctorSlots = useCallback(async (doctorId: number, dateISO: string) => {
    if (!doctorId || !dateISO) {
      setWalkInSlots([]);
      return;
    }
    setLoadingWalkInSlots(true);
    try {
      const res = await clinicApi.getDoctorSlots(doctorId, dateISO);
      setWalkInSlots(res.data);
    } catch (error) {
      setWalkInBookingError(normalizeApiError(error).message);
      setWalkInSlots([]);
    } finally {
      setLoadingWalkInSlots(false);
    }
  }, []);

  useEffect(() => {
    if (walkInOpen && walkInDoctorId && walkInDate) {
      void loadWalkInDoctorSlots(walkInDoctorId, walkInDate);
    }
  }, [walkInOpen, walkInDoctorId, walkInDate, loadWalkInDoctorSlots]);

  // Tải slot cho Modal Đổi lịch hộ
  const loadRescheduleDoctorSlots = useCallback(async (doctorId: number, dateISO: string) => {
    if (!doctorId || !dateISO) {
      setRescheduleSlots([]);
      return;
    }
    setLoadingRescheduleSlots(true);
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

  useEffect(() => {
    if (rescheduleTarget && rescheduleDate) {
      void loadRescheduleDoctorSlots(rescheduleTarget.doctorId, rescheduleDate);
    }
  }, [rescheduleTarget, rescheduleDate, loadRescheduleDoctorSlots]);

  // Thống kê KPI trên tập lịch đang tải theo ngày
  const kpiCounts = useMemo(() => {
    const counts = {
      total: appointments.length,
      pending: 0,
      confirmed: 0,
      checkedIn: 0,
      completed: 0,
      noShow: 0,
      cancelledOrRejected: 0,
    };
    for (const item of appointments) {
      if (item.status === 'PENDING') counts.pending += 1;
      else if (item.status === 'CONFIRMED') counts.confirmed += 1;
      else if (item.status === 'CHECKED_IN') counts.checkedIn += 1;
      else if (item.status === 'COMPLETED') counts.completed += 1;
      else if (item.status === 'NO_SHOW') counts.noShow += 1;
      else if (item.status === 'CANCELLED' || item.status === 'REJECTED') {
        counts.cancelledOrRejected += 1;
      }
    }
    return counts;
  }, [appointments]);

  // Lọc tức thời theo trạng thái, bác sĩ và từ khóa mã hẹn/SĐT/tên/mã BN
  const filteredAppointments = useMemo(() => {
    const trimmedKw = keyword.trim().toLowerCase();
    return appointments.filter((item) => {
      if (statusFilter === 'CANCELLED_OR_REJECTED') {
        if (item.status !== 'CANCELLED' && item.status !== 'REJECTED') return false;
      } else if (statusFilter !== 'ALL' && item.status !== statusFilter) {
        return false;
      }

      if (selectedDoctorId > 0 && item.doctorId !== selectedDoctorId) {
        return false;
      }

      if (trimmedKw) {
        const matched =
          item.appointmentCode.toLowerCase().includes(trimmedKw) ||
          item.patientPhone.toLowerCase().includes(trimmedKw) ||
          item.patientName.toLowerCase().includes(trimmedKw) ||
          item.patientCode.toLowerCase().includes(trimmedKw);
        if (!matched) return false;
      }

      return true;
    });
  }, [appointments, statusFilter, selectedDoctorId, keyword]);

  // Lọc danh sách bác sĩ trong modal Walk-in theo chuyên khoa
  const filteredWalkInDoctors = useMemo(() => {
    if (!walkInSpecialtyId) return doctors;
    return doctors.filter((doc) => doc.specialtyId === walkInSpecialtyId);
  }, [doctors, walkInSpecialtyId]);

  useEffect(() => {
    if (filteredWalkInDoctors.length === 0) return;
    if (!filteredWalkInDoctors.some((d) => d.id === walkInDoctorId)) {
      setWalkInDoctorId(filteredWalkInDoctors[0].id);
      setWalkInSlotId(null);
    }
  }, [filteredWalkInDoctors, walkInDoctorId]);

  // Lọc nhanh bệnh nhân có sẵn trong modal Walk-in
  const filteredWalkInPatients = useMemo(() => {
    const kw = walkInPatientKeyword.trim().toLowerCase();
    if (!kw) return patients.slice(0, 8);
    return patients.filter(
      (p) =>
        p.fullName.toLowerCase().includes(kw) ||
        p.phone.toLowerCase().includes(kw) ||
        p.patientCode.toLowerCase().includes(kw) ||
        (p.email ?? '').toLowerCase().includes(kw),
    );
  }, [patients, walkInPatientKeyword]);

  function replaceAppointmentInState(updated: ReceptionistAppointmentItem) {
    setAppointments((prev) => prev.map((item) => (item.id === updated.id ? updated : item)));
  }

  // 1-click Xác nhận lịch khám chờ duyệt (FR-APT-01)
  async function handleConfirmAppointment(item: ReceptionistAppointmentItem) {
    setBusyAppointmentId(item.id);
    setFeedback(null);
    try {
      const res = await receptionistApi.confirmAppointment(item.id);
      replaceAppointmentInState(res.data);
      setFeedback({
        variant: 'success',
        title: 'Đã xác nhận lịch khám',
        message: `Lịch hẹn ${res.data.appointmentCode} của bệnh nhân ${res.data.patientName} đã chuyển sang trạng thái Đã xác nhận.`,
      });
    } catch (error) {
      const normalized = normalizeApiError(error);
      setFeedback({
        variant: normalized.status === 409 ? 'warning' : 'error',
        title:
          normalized.status === 409
            ? 'Trạng thái lịch khám vừa thay đổi (409 Conflict)'
            : 'Không thể xác nhận lịch khám',
        message: normalized.message,
      });
      if (normalized.status === 409) {
        void loadAppointments(selectedDate);
      }
    } finally {
      setBusyAppointmentId(null);
    }
  }

  // Mở & xử lý Từ chối lịch khám (FR-APT-01 A1 / AC-2)
  function openRejectModal(item: ReceptionistAppointmentItem) {
    setRejectTarget(item);
    setRejectReason('');
    setRejectError(null);
  }

  async function handleRejectSubmit(event: FormEvent) {
    event.preventDefault();
    if (!rejectTarget) return;

    const validationMsg = validateRejectReason(rejectReason);
    if (validationMsg) {
      setRejectError(validationMsg);
      return;
    }

    setSubmittingReject(true);
    setRejectError(null);
    try {
      const res = await receptionistApi.rejectAppointment(rejectTarget.id, {
        rejectReason: rejectReason.trim(),
      });
      replaceAppointmentInState(res.data);
      setFeedback({
        variant: 'info',
        title: 'Đã từ chối lịch khám & giải phóng slot',
        message: `Lịch hẹn ${res.data.appointmentCode} đã chuyển sang Từ chối và gửi thông báo lý do cho bệnh nhân.`,
      });
      setRejectTarget(null);
    } catch (error) {
      const normalized = normalizeApiError(error);
      setRejectError(normalized.message);
      if (normalized.status === 409) {
        void loadAppointments(selectedDate);
      }
    } finally {
      setSubmittingReject(false);
    }
  }

  // Mở & xử lý Check-in bệnh nhân (FR-APT-02, BR-15)
  function openCheckInModal(item: ReceptionistAppointmentItem) {
    setCheckInTarget(item);
    setLateOverride(false);
    setCheckInNote('');
    setCheckInError(null);
  }

  async function handleCheckInSubmit(event: FormEvent) {
    event.preventDefault();
    if (!checkInTarget) return;

    const noteErr = validateCheckInNote(checkInNote);
    if (noteErr) {
      setCheckInError(noteErr);
      return;
    }

    setSubmittingCheckIn(true);
    setCheckInError(null);
    try {
      const res = await receptionistApi.checkInAppointment(checkInTarget.id, {
        lateOverride,
        note: checkInNote.trim() || undefined,
      });
      replaceAppointmentInState(res.data);
      setFeedback({
        variant: 'success',
        title: `Check-in thành công${res.data.queueNumber ? ` • STT #${res.data.queueNumber}` : ''}`,
        message: `Bệnh nhân ${res.data.patientName} đã vào hàng chờ khám ${res.data.roomNumber} (${res.data.doctorName}).`,
      });
      setCheckInTarget(null);
    } catch (error) {
      setCheckInError(normalizeApiError(error).message);
    } finally {
      setSubmittingCheckIn(false);
    }
  }

  // Mở & xử lý Đánh dấu No-show (FR-APT-03 A1, BR-16)
  function openNoShowModal(item: ReceptionistAppointmentItem) {
    setNoShowTarget(item);
    setNoShowNote('');
    setNoShowError(null);
  }

  async function handleNoShowSubmit(event: FormEvent) {
    event.preventDefault();
    if (!noShowTarget) return;

    if (noShowNote.trim().length > 500) {
      setNoShowError('Ghi chú vắng mặt không được vượt quá 500 ký tự.');
      return;
    }

    setSubmittingNoShow(true);
    setNoShowError(null);
    try {
      const res = await receptionistApi.markNoShow(noShowTarget.id, {
        note: noShowNote.trim() || undefined,
      });
      replaceAppointmentInState(res.data);
      setFeedback({
        variant: 'warning',
        title: 'Đã đánh dấu vắng mặt (No-show)',
        message: `Lịch hẹn ${res.data.appointmentCode} của ${res.data.patientName} đã được ghi nhận No-show.`,
      });
      setNoShowTarget(null);
    } catch (error) {
      setNoShowError(normalizeApiError(error).message);
    } finally {
      setSubmittingNoShow(false);
    }
  }

  // Mở & xử lý Hủy lịch hộ tại quầy (FR-BOK-03 A1 / BR-11)
  function openCancelModal(item: ReceptionistAppointmentItem) {
    setCancelTarget(item);
    setCancelReason('');
    setCancelError(null);
  }

  async function handleCancelSubmit(event: FormEvent) {
    event.preventDefault();
    if (!cancelTarget) return;

    const reasonErr = validateCancelReason(cancelReason);
    if (reasonErr) {
      setCancelError(reasonErr);
      return;
    }

    setSubmittingCancel(true);
    setCancelError(null);
    try {
      const res = await receptionistApi.cancelAppointment(cancelTarget.id, {
        cancelReason: cancelReason.trim(),
      });
      replaceAppointmentInState(res.data);
      setFeedback({
        variant: 'info',
        title: 'Đã hủy lịch hẹn & giải phóng khung giờ',
        message: `Lịch hẹn ${res.data.appointmentCode} đã được hủy bởi Lễ tân.`,
      });
      setCancelTarget(null);
    } catch (error) {
      setCancelError(normalizeApiError(error).message);
    } finally {
      setSubmittingCancel(false);
    }
  }

  // Mở & xử lý Đổi lịch hộ tại quầy (FR-BOK-04)
  function openRescheduleModal(item: ReceptionistAppointmentItem) {
    setRescheduleTarget(item);
    setRescheduleDate(item.slotDate >= todayISO ? item.slotDate : todayISO);
    setNewSlotId(null);
    setRescheduleReason('');
    setRescheduleError(null);
  }

  async function handleRescheduleSubmit(event: FormEvent) {
    event.preventDefault();
    if (!rescheduleTarget) return;
    if (!newSlotId) {
      setRescheduleError('Vui lòng chọn một khung giờ còn trống (màu xanh lá).');
      return;
    }
    if (newSlotId === rescheduleTarget.timeSlotId) {
      setRescheduleError('Khung giờ mới phải khác khung giờ hiện tại.');
      return;
    }

    setSubmittingReschedule(true);
    setRescheduleError(null);
    try {
      const res = await receptionistApi.rescheduleAppointment(rescheduleTarget.id, {
        newTimeSlotId: newSlotId,
        reason: rescheduleReason.trim() || undefined,
      });
      replaceAppointmentInState(res.data);
      setFeedback({
        variant: 'success',
        title: 'Đổi khung giờ khám thành công',
        message: `Lịch hẹn ${res.data.appointmentCode} đã chuyển sang ${formatSlotTime(res.data.startTime)} – ${formatSlotTime(res.data.endTime)} ngày ${formatDateVN(res.data.slotDate)}.`,
      });
      setRescheduleTarget(null);
    } catch (error) {
      const normalized = normalizeApiError(error);
      setRescheduleError(normalized.message);
      if (normalized.status === 409) {
        setNewSlotId(null);
        void loadRescheduleDoctorSlots(rescheduleTarget.doctorId, rescheduleDate);
      }
    } finally {
      setSubmittingReschedule(false);
    }
  }

  // Mở Modal Đặt lịch Walk-in (có thể truyền sẵn bệnh nhân từ Tab Tra cứu BN)
  function openWalkInModal(preselectedPatient?: ReceptionistPatientItem) {
    setWalkInOpen(true);
    setWalkInPatientMode('EXISTING');
    setWalkInPatientKeyword('');
    setSelectedWalkInPatient(preselectedPatient ?? null);
    setNewPatientForm(EMPTY_WALKIN_PATIENT_FORM);
    setNewPatientFieldErrors({});
    setNewPatientApiError(null);
    setNewPatientDuplicateConflict(false);
    setWalkInSpecialtyId(0);
    if (doctors.length > 0 && !walkInDoctorId) {
      setWalkInDoctorId(doctors[0].id);
    }
    setWalkInDate(selectedDate || todayISO);
    setWalkInSlotId(null);
    setWalkInSymptoms('');
    setWalkInAutoCheckIn(false);
    setWalkInBookingError(null);
  }

  // Tạo hồ sơ khách Walk-in mới (dùng chung cho trong Modal Walk-in và Tab Bệnh nhân)
  async function handleCreateWalkInPatient(
    event: FormEvent,
    mode: 'SELECT_FOR_BOOKING' | 'STANDALONE',
  ) {
    event.preventDefault();
    const errors = validateWalkInPatientForm(newPatientForm, todayISO);
    if (Object.keys(errors).length > 0) {
      setNewPatientFieldErrors(errors);
      return;
    }

    setCreatingWalkInPatient(true);
    setNewPatientFieldErrors({});
    setNewPatientApiError(null);
    setNewPatientDuplicateConflict(false);
    try {
      const res = await receptionistApi.createWalkInPatient({
        fullName: newPatientForm.fullName.trim(),
        phone: newPatientForm.phone.trim(),
        dateOfBirth: newPatientForm.dateOfBirth,
        gender: newPatientForm.gender,
        email: newPatientForm.email?.trim() ?? '',
        address: newPatientForm.address?.trim() ?? '',
      });
      setPatients((prev) => [res.data, ...prev]);

      if (mode === 'SELECT_FOR_BOOKING') {
        setSelectedWalkInPatient(res.data);
        setWalkInPatientMode('EXISTING');
      } else {
        setStandaloneCreatePatientOpen(false);
        setFeedback({
          variant: 'success',
          title: 'Đã tạo hồ sơ khách Walk-in mới',
          message: `Hồ sơ ${res.data.patientCode} (${res.data.fullName} • ${res.data.phone}) đã sẵn sàng để đặt lịch khám.`,
        });
      }
      setNewPatientForm(EMPTY_WALKIN_PATIENT_FORM);
    } catch (error) {
      const normalized = normalizeApiError(error);
      setNewPatientApiError(normalized.message);
      setNewPatientDuplicateConflict(normalized.status === 409);
      if (Object.keys(normalized.fieldErrors).length > 0) {
        setNewPatientFieldErrors(normalized.fieldErrors);
      }
    } finally {
      setCreatingWalkInPatient(false);
    }
  }

  // Đặt lịch hộ Walk-in (FR-BOK-01 A1: tạo trạng thái CONFIRMED ngay + xử lý 409 Conflict)
  async function handleCreateWalkInBooking(event: FormEvent) {
    event.preventDefault();
    setWalkInBookingError(null);

    if (!selectedWalkInPatient) {
      setWalkInBookingError('Vui lòng chọn bệnh nhân hiện có hoặc tạo mới hồ sơ khách Walk-in trước.');
      return;
    }
    if (!walkInDoctorId) {
      setWalkInBookingError('Vui lòng chọn bác sĩ phụ trách.');
      return;
    }
    if (!walkInSlotId) {
      setWalkInBookingError('Vui lòng chọn một khung giờ còn trống (màu xanh lá).');
      return;
    }
    if (walkInSymptoms.trim().length > 1000) {
      setWalkInBookingError('Triệu chứng / lý do khám không được vượt quá 1000 ký tự.');
      return;
    }

    setSubmittingWalkInBooking(true);
    try {
      const createdRes = await receptionistApi.createWalkInAppointment({
        patientId: selectedWalkInPatient.id,
        doctorId: walkInDoctorId,
        timeSlotId: walkInSlotId,
        symptoms: walkInSymptoms.trim() || undefined,
      });

      let finalAppointment = createdRes.data;
      if (walkInAutoCheckIn && finalAppointment.status === 'CONFIRMED') {
        const checkedInRes = await receptionistApi.checkInAppointment(finalAppointment.id, {
          note: 'Check-in trực tiếp tại quầy Walk-in',
        });
        finalAppointment = checkedInRes.data;
      }

      setAppointments((prev) => [finalAppointment, ...prev]);
      setWalkInOpen(false);
      setFeedback({
        variant: 'success',
        title: `Đã tạo lịch hẹn Walk-in • ${finalAppointment.appointmentCode}`,
        message: `Bệnh nhân ${finalAppointment.patientName} (${finalAppointment.patientCode}) — ${finalAppointment.doctorName} (${finalAppointment.roomNumber}) lúc ${formatSlotTime(finalAppointment.startTime)} ngày ${formatDateVN(finalAppointment.slotDate)} [${APPOINTMENT_STATUS_LABELS[finalAppointment.status]}].`,
      });
    } catch (error) {
      const normalized = normalizeApiError(error);
      setWalkInBookingError(normalized.message);
      if (normalized.status === 409) {
        setWalkInSlotId(null);
        await loadWalkInDoctorSlots(walkInDoctorId, walkInDate);
      }
    } finally {
      setSubmittingWalkInBooking(false);
    }
  }

  // Tìm kiếm & sửa thông tin hành chính bệnh nhân (FR-PAT-02 A1)
  function handlePatientSearchSubmit(event: FormEvent) {
    event.preventDefault();
    void loadPatients(patientSearchInput);
  }

  function openEditPatientModal(patient: ReceptionistPatientItem) {
    setEditPatientTarget(patient);
    setEditPatientForm({
      fullName: patient.fullName,
      phone: patient.phone,
      dateOfBirth: patient.dateOfBirth ?? '',
      gender: patient.gender ?? 'MALE',
      address: patient.address ?? '',
    });
    setEditPatientErrors({});
    setEditPatientBannerError(null);
  }

  async function handleEditPatientSubmit(event: FormEvent) {
    event.preventDefault();
    if (!editPatientTarget) return;

    const errors = validateUpdateAdminPatientForm(editPatientForm, todayISO);
    if (Object.keys(errors).length > 0) {
      setEditPatientErrors(errors);
      return;
    }

    setSubmittingEditPatient(true);
    setEditPatientErrors({});
    setEditPatientBannerError(null);
    try {
      const res = await receptionistApi.updatePatientAdminInfo(editPatientTarget.id, {
        fullName: editPatientForm.fullName.trim(),
        phone: editPatientForm.phone.trim(),
        dateOfBirth: editPatientForm.dateOfBirth || undefined,
        gender: editPatientForm.gender,
        address: editPatientForm.address?.trim() ?? '',
      });

      setPatients((prev) => prev.map((p) => (p.id === res.data.id ? res.data : p)));
      setAppointments((prev) =>
        prev.map((a) =>
          a.patientId === res.data.id
            ? { ...a, patientName: res.data.fullName, patientPhone: res.data.phone }
            : a,
        ),
      );
      setEditPatientTarget(null);
      setFeedback({
        variant: 'success',
        title: 'Đã cập nhật thông tin hành chính',
        message: `Hồ sơ ${res.data.patientCode} (${res.data.fullName}) đã được lưu.`,
      });
    } catch (error) {
      const normalized = normalizeApiError(error);
      setEditPatientBannerError(normalized.message);
      if (Object.keys(normalized.fieldErrors).length > 0) {
        setEditPatientErrors(normalized.fieldErrors);
      }
    } finally {
      setSubmittingEditPatient(false);
    }
  }

  return (
    <div className="page-stack rc-desk-page">
      <div className={slipTarget ? 'no-print page-stack' : 'page-stack'}>
      {/* Header SCR-07 */}
      <section className="card rc-hero-card">
        <div className="rc-hero-top">
          <div>
            <span className="badge badge-teal">SCR-07 • Quầy tiếp đón & Điều phối lịch khám</span>
            <h1 className="rc-page-title">Quầy Lễ tân — Điều phối lịch khám</h1>
            <p className="rc-page-subtitle">
              Xác nhận/từ chối lịch chờ duyệt, Check-in cấp số thứ tự phòng khám, đánh dấu No-show
              và đặt lịch hộ khách Walk-in.
            </p>
          </div>

          <div className="rc-hero-actions">
            <button
              type="button"
              className="btn btn-secondary"
              onClick={() => {
                void loadAppointments(selectedDate);
                void loadPatients(patientSearchInput);
              }}
              disabled={loadingAppointments}
            >
              <RefreshCw size={16} />
              <span>Làm mới</span>
            </button>
            {!isAdminReadLimited && (
              <button
                type="button"
                className="btn btn-primary"
                onClick={() => openWalkInModal()}
              >
                <UserPlus size={17} />
                <span>Đặt lịch Walk-in</span>
              </button>
            )}
          </div>
        </div>

        {isAdminReadLimited && (
          <AlertBanner variant="info" title="Chế độ giám sát Quản trị viên">
            Tài khoản Quản trị viên có quyền Xác nhận / Từ chối lịch chờ duyệt và tra cứu, cập nhật
            thông tin hành chính bệnh nhân. Các thao tác quầy Walk-in, Check-in, Đổi/Hủy lịch và
            đánh dấu No-show thuộc quyền Lễ tân theo SRS.
          </AlertBanner>
        )}

        {/* Chuyển đổi 2 không gian làm việc tại quầy */}
        <div className="rc-workspace-tabs" role="tablist" aria-label="Chế độ làm việc Quầy Lễ tân">
          <button
            type="button"
            role="tab"
            aria-selected={workspaceTab === 'DISPATCH'}
            className={`appointments-tab-btn ${workspaceTab === 'DISPATCH' ? 'is-active' : ''}`}
            onClick={() => setWorkspaceTab('DISPATCH')}
          >
            <ClipboardCheck size={16} />
            <span>Bảng điều phối lịch khám ({appointments.length})</span>
          </button>
          <button
            type="button"
            role="tab"
            aria-selected={workspaceTab === 'PATIENTS'}
            className={`appointments-tab-btn ${workspaceTab === 'PATIENTS' ? 'is-active' : ''}`}
            onClick={() => setWorkspaceTab('PATIENTS')}
          >
            <Users size={16} />
            <span>Tra cứu hồ sơ Bệnh nhân ({patients.length})</span>
          </button>
        </div>
      </section>

      {isFallbackMode && (
        <AlertBanner variant="info" title="Chế độ dữ liệu mô phỏng nội bộ">
          API điều phối Lễ tân trên máy chủ chưa bật; giao diện đang vận hành với dữ liệu mẫu khớp
          seed V4 để kiểm thử đầy đủ quy trình.
        </AlertBanner>
      )}

      {feedback && (
        <AlertBanner variant={feedback.variant} title={feedback.title}>
          {feedback.message}
        </AlertBanner>
      )}

      {workspaceTab === 'DISPATCH' ? (
        <>
          {/* Thanh KPI Vận hành trong ngày */}
          <section className="rc-kpi-grid" aria-label="Thống kê nhanh lịch khám">
            <div className="card rc-kpi-card">
              <span className="rc-kpi-label">Tổng lịch theo ngày</span>
              <strong className="rc-kpi-value">{kpiCounts.total}</strong>
              <span className="rc-kpi-hint">
                {selectedDate ? `Ngày ${formatDateVN(selectedDate)}` : 'Tất cả các ngày'}
              </span>
            </div>
            <div className="card rc-kpi-card rc-kpi-pending">
              <span className="rc-kpi-label">Chờ xác nhận</span>
              <strong className="rc-kpi-value">{kpiCounts.pending}</strong>
              <span className="rc-kpi-hint">Cần duyệt sớm</span>
            </div>
            <div className="card rc-kpi-card rc-kpi-confirmed">
              <span className="rc-kpi-label">Đã xác nhận</span>
              <strong className="rc-kpi-value">{kpiCounts.confirmed}</strong>
              <span className="rc-kpi-hint">Sẵn sàng Check-in</span>
            </div>
            <div className="card rc-kpi-card rc-kpi-checkedin">
              <span className="rc-kpi-label">Đã Check-in</span>
              <strong className="rc-kpi-value">{kpiCounts.checkedIn}</strong>
              <span className="rc-kpi-hint">Đang chờ Bác sĩ khám</span>
            </div>
            <div className="card rc-kpi-card rc-kpi-done">
              <span className="rc-kpi-label">Hoàn thành / No-show</span>
              <strong className="rc-kpi-value">
                {kpiCounts.completed} / {kpiCounts.noShow}
              </strong>
              <span className="rc-kpi-hint">Đã khép vòng đời</span>
            </div>
          </section>

          {/* Bộ lọc nhanh theo Ngày, Bác sĩ, Mã hẹn/SĐT và Chip Trạng thái */}
          <section className="card rc-filter-card" aria-label="Bộ lọc điều phối lịch khám">
            <div className="rc-filter-grid">
              <div className="form-group">
                <label htmlFor="rc-date-filter" className="form-label">
                  Ngày khám
                </label>
                <div className="rc-date-control-row">
                  <input
                    id="rc-date-filter"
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
                <label htmlFor="rc-doctor-filter" className="form-label">
                  Bác sĩ phụ trách
                </label>
                <select
                  id="rc-doctor-filter"
                  className="form-input"
                  value={selectedDoctorId}
                  onChange={(e) => setSelectedDoctorId(Number(e.target.value))}
                >
                  <option value={0}>Tất cả bác sĩ ({doctors.length})</option>
                  {doctors.map((doc) => (
                    <option key={doc.id} value={doc.id}>
                      {doc.title} {doc.fullName} — {doc.specialtyName} ({doc.roomNumber})
                    </option>
                  ))}
                </select>
              </div>

              <div className="form-group">
                <label htmlFor="rc-keyword-filter" className="form-label">
                  Tìm nhanh mã hẹn / SĐT / bệnh nhân
                </label>
                <div className="input-icon-wrap">
                  <input
                    id="rc-keyword-filter"
                    type="search"
                    className="form-input"
                    placeholder="Tìm mã hẹn APT-..., SĐT, tên hoặc mã BN..."
                    value={keyword}
                    onChange={(e) => setKeyword(e.target.value)}
                  />
                </div>
              </div>
            </div>

            <div className="rc-status-chips" role="group" aria-label="Lọc nhanh theo trạng thái">
              <button
                type="button"
                className={`chip-btn ${statusFilter === 'ALL' ? 'is-active' : ''}`}
                onClick={() => setStatusFilter('ALL')}
              >
                Tất cả ({kpiCounts.total})
              </button>
              <button
                type="button"
                className={`chip-btn ${statusFilter === 'PENDING' ? 'is-active' : ''}`}
                onClick={() => setStatusFilter('PENDING')}
              >
                Chờ xác nhận ({kpiCounts.pending})
              </button>
              <button
                type="button"
                className={`chip-btn ${statusFilter === 'CONFIRMED' ? 'is-active' : ''}`}
                onClick={() => setStatusFilter('CONFIRMED')}
              >
                Đã xác nhận ({kpiCounts.confirmed})
              </button>
              <button
                type="button"
                className={`chip-btn ${statusFilter === 'CHECKED_IN' ? 'is-active' : ''}`}
                onClick={() => setStatusFilter('CHECKED_IN')}
              >
                Đã check-in ({kpiCounts.checkedIn})
              </button>
              <button
                type="button"
                className={`chip-btn ${statusFilter === 'COMPLETED' ? 'is-active' : ''}`}
                onClick={() => setStatusFilter('COMPLETED')}
              >
                Hoàn thành ({kpiCounts.completed})
              </button>
              <button
                type="button"
                className={`chip-btn ${statusFilter === 'NO_SHOW' ? 'is-active' : ''}`}
                onClick={() => setStatusFilter('NO_SHOW')}
              >
                No-show ({kpiCounts.noShow})
              </button>
              <button
                type="button"
                className={`chip-btn ${
                  statusFilter === 'CANCELLED_OR_REJECTED' ? 'is-active' : ''
                }`}
                onClick={() => setStatusFilter('CANCELLED_OR_REJECTED')}
              >
                Đã hủy / Từ chối ({kpiCounts.cancelledOrRejected})
              </button>
            </div>
          </section>

          {/* Bảng danh sách điều phối lịch khám (4 trạng thái: loading, error, empty, success) */}
          <section className="card rc-table-card">
            {loadingAppointments ? (
              <div className="rc-loading-box" role="status">
                <div className="skeleton-line skeleton-title" />
                <div className="skeleton-line skeleton-text" />
                <div className="skeleton-line skeleton-text short" />
              </div>
            ) : appointmentsError ? (
              <div className="empty-state">
                <AlertTriangle size={34} className="empty-state-icon" />
                <h3>Không thể tải danh sách lịch khám</h3>
                <p>{appointmentsError}</p>
                <button
                  type="button"
                  className="btn btn-primary"
                  onClick={() => void loadAppointments(selectedDate)}
                >
                  Thử tải lại
                </button>
              </div>
            ) : filteredAppointments.length === 0 ? (
              <div className="empty-state">
                <CalendarDays size={34} className="empty-state-icon" />
                <h3>Không có lịch khám nào khớp bộ lọc</h3>
                <p>
                  Hãy thử xóa từ khóa tìm kiếm, chọn trạng thái &ldquo;Tất cả&rdquo; hoặc tạo lịch
                  mới cho khách Walk-in tại quầy.
                </p>
                <div className="rc-empty-actions">
                  {(statusFilter !== 'ALL' || selectedDoctorId !== 0 || keyword.trim() !== '') && (
                    <button
                      type="button"
                      className="btn btn-secondary"
                      onClick={() => {
                        setStatusFilter('ALL');
                        setSelectedDoctorId(0);
                        setKeyword('');
                      }}
                    >
                      Đặt lại bộ lọc
                    </button>
                  )}
                  {!isAdminReadLimited && (
                    <button
                      type="button"
                      className="btn btn-primary"
                      onClick={() => openWalkInModal()}
                    >
                      <UserPlus size={16} />
                      <span>Đặt lịch Walk-in ngay</span>
                    </button>
                  )}
                </div>
              </div>
            ) : (
              <div className="table-responsive">
                <table className="rc-dispatch-table">
                  <thead>
                    <tr>
                      <th>Giờ khám & Phòng</th>
                      <th>Mã hẹn & Bệnh nhân</th>
                      <th>Bác sĩ & Chuyên khoa</th>
                      <th>Trạng thái</th>
                      <th>Thao tác điều phối</th>
                    </tr>
                  </thead>
                  <tbody>
                    {filteredAppointments.map((item) => {
                      const isRowBusy = busyAppointmentId === item.id;
                      return (
                        <tr
                          key={item.id}
                          data-testid={`rc-appointment-row-${item.id}`}
                          className={
                            item.status === 'CHECKED_IN' ? 'rc-row-checkedin' : undefined
                          }
                        >
                          <td>
                            <div className="rc-slot-cell">
                              <strong className="rc-slot-time">
                                <Clock size={14} />
                                {formatSlotTime(item.startTime)} – {formatSlotTime(item.endTime)}
                              </strong>
                              <span className="rc-slot-date">{formatDateVN(item.slotDate)}</span>
                              <div className="rc-room-badges">
                                <span className="badge badge-neutral">Phòng {item.roomNumber}</span>
                                {typeof item.queueNumber === 'number' && (
                                  <span className="rc-queue-pill">STT #{item.queueNumber}</span>
                                )}
                              </div>
                            </div>
                          </td>

                          <td>
                            <div className="rc-patient-cell">
                              <div className="rc-code-line">
                                <span className="appointment-code">{item.appointmentCode}</span>
                                {item.isWalkIn && (
                                  <span className="rc-walkin-tag">Walk-in</span>
                                )}
                                {item.requiresReschedule && (
                                  <span className="rc-urgent-tag">BS nghỉ • Cần đổi lịch</span>
                                )}
                              </div>
                              <strong className="rc-patient-name">{item.patientName}</strong>
                              <span className="rc-patient-sub">
                                {item.patientCode} • <Phone size={12} /> {item.patientPhone}
                              </span>
                              {item.symptoms && (
                                <span className="rc-symptom-note" title={item.symptoms}>
                                  Lý do khám: {item.symptoms}
                                </span>
                              )}
                            </div>
                          </td>

                          <td>
                            <div className="rc-doctor-cell">
                              <strong>{item.doctorName}</strong>
                              <span>{item.specialtyName}</span>
                            </div>
                          </td>

                          <td>
                            <div className="rc-status-cell">
                              <span className={`appt-badge status-${item.status.toLowerCase()}`}>
                                {APPOINTMENT_STATUS_LABELS[item.status]}
                              </span>
                              {item.rejectReason && (
                                <small className="rc-reason-text">
                                  Lý do từ chối: {item.rejectReason}
                                </small>
                              )}
                              {item.cancelReason && (
                                <small className="rc-reason-text">
                                  Lý do hủy: {item.cancelReason}
                                </small>
                              )}
                              {item.checkInNote && (
                                <small className="rc-note-text">
                                  Ghi chú check-in: {item.checkInNote}
                                </small>
                              )}
                              {item.noShowNote && (
                                <small className="rc-reason-text">
                                  Ghi chú: {item.noShowNote}
                                </small>
                              )}
                            </div>
                          </td>

                          <td>
                            <div className="rc-action-group">
                              {item.status === 'PENDING' && (
                                <>
                                  <button
                                    type="button"
                                    className="btn btn-primary rc-btn-sm"
                                    disabled={isRowBusy}
                                    onClick={() => void handleConfirmAppointment(item)}
                                  >
                                    <CheckCircle2 size={14} />
                                    <span>{isRowBusy ? 'Đang lưu...' : 'Xác nhận'}</span>
                                  </button>
                                  <button
                                    type="button"
                                    className="btn btn-danger-outline rc-btn-sm"
                                    disabled={isRowBusy}
                                    onClick={() => openRejectModal(item)}
                                  >
                                    <XCircle size={14} />
                                    <span>Từ chối</span>
                                  </button>
                                  {!isAdminReadLimited && (
                                    <button
                                      type="button"
                                      className="btn btn-secondary rc-btn-sm"
                                      disabled={isRowBusy}
                                      onClick={() => openRescheduleModal(item)}
                                    >
                                      <CalendarClock size={14} />
                                      <span>Đổi lịch</span>
                                    </button>
                                  )}
                                </>
                              )}

                              {item.status === 'CONFIRMED' && !isAdminReadLimited && (
                                <>
                                  <button
                                    type="button"
                                    className="btn btn-primary rc-btn-sm"
                                    onClick={() => openCheckInModal(item)}
                                  >
                                    <UserCheck size={14} />
                                    <span>Check-in</span>
                                  </button>
                                  <button
                                    type="button"
                                    className="btn btn-secondary rc-btn-sm"
                                    onClick={() => openNoShowModal(item)}
                                  >
                                    <UserX size={14} />
                                    <span>No-show</span>
                                  </button>
                                  <button
                                    type="button"
                                    className="btn btn-secondary rc-btn-sm"
                                    onClick={() => openRescheduleModal(item)}
                                  >
                                    <CalendarClock size={14} />
                                    <span>Đổi lịch</span>
                                  </button>
                                  <button
                                    type="button"
                                    className="btn btn-danger-outline rc-btn-sm"
                                    onClick={() => openCancelModal(item)}
                                  >
                                    <Ban size={14} />
                                    <span>Hủy lịch</span>
                                  </button>
                                </>
                              )}
                              {item.status === 'CONFIRMED' && isAdminReadLimited && (
                                <button
                                  type="button"
                                  className="btn btn-secondary rc-btn-sm"
                                  onClick={() => setSlipTarget(item)}
                                >
                                  <FileText size={14} />
                                  <span>Phiếu hẹn</span>
                                </button>
                              )}

                              {item.status === 'CHECKED_IN' && (
                                <button
                                  type="button"
                                  className="btn btn-secondary rc-btn-sm"
                                  onClick={() => setSlipTarget(item)}
                                >
                                  <Printer size={14} />
                                  <span>In phiếu STT</span>
                                </button>
                              )}

                              {(item.status === 'COMPLETED' ||
                                item.status === 'CANCELLED' ||
                                item.status === 'REJECTED' ||
                                item.status === 'NO_SHOW') && (
                                <button
                                  type="button"
                                  className="btn btn-secondary rc-btn-sm"
                                  onClick={() => setSlipTarget(item)}
                                >
                                  <FileText size={14} />
                                  <span>Phiếu hẹn</span>
                                </button>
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
        </>
      ) : (
        /* Tab Tra cứu & Quản lý Bệnh nhân (FR-PAT-02, tuân thủ BR-18) */
        <section className="card rc-patients-card">
          <div className="rc-patients-header">
            <div>
              <h2>Tra cứu & Quản lý Hồ sơ Bệnh nhân</h2>
              <p className="rc-privacy-notice">
                <ShieldCheck size={16} />
                <span>
                  Lễ tân chỉ truy cập thông tin hành chính (BR-18) — Chi tiết chẩn đoán bệnh án và
                  đơn thuốc được bảo mật riêng cho Bác sĩ điều trị và Bệnh nhân.
                </span>
              </p>
            </div>
            <button
              type="button"
              className="btn btn-primary"
              onClick={() => {
                setNewPatientForm(EMPTY_WALKIN_PATIENT_FORM);
                setNewPatientFieldErrors({});
                setNewPatientApiError(null);
                setStandaloneCreatePatientOpen(true);
              }}
            >
              <UserPlus size={16} />
              <span>Thêm khách Walk-in mới</span>
            </button>
          </div>

          <form className="rc-patient-search-bar" onSubmit={handlePatientSearchSubmit}>
            <input
              type="search"
              className="form-input"
              aria-label="Từ khóa tra cứu bệnh nhân"
              placeholder="Nhập mã bệnh nhân PAT-..., họ tên, số điện thoại hoặc email..."
              value={patientSearchInput}
              onChange={(e) => setPatientSearchInput(e.target.value)}
            />
            <button type="submit" className="btn btn-primary" disabled={loadingPatients}>
              <Search size={16} />
              <span>Tìm kiếm</span>
            </button>
            {patientSearchInput && (
              <button
                type="button"
                className="btn btn-secondary"
                onClick={() => {
                  setPatientSearchInput('');
                  void loadPatients('');
                }}
              >
                Xóa lọc
              </button>
            )}
          </form>

          {loadingPatients ? (
            <div className="rc-loading-box" role="status">
              <div className="skeleton-line skeleton-title" />
              <div className="skeleton-line skeleton-text" />
            </div>
          ) : patientsError ? (
            <AlertBanner variant="error">{patientsError}</AlertBanner>
          ) : patients.length === 0 ? (
            <div className="empty-state">
              <Users size={32} className="empty-state-icon" />
              <h3>Không tìm thấy hồ sơ bệnh nhân</h3>
              <p>Bạn có thể tạo mới hồ sơ khách Walk-in ngay tại quầy để đặt lịch khám.</p>
            </div>
          ) : (
            <div className="table-responsive">
              <table className="rc-dispatch-table">
                <thead>
                  <tr>
                    <th>Mã bệnh nhân</th>
                    <th>Họ và tên</th>
                    <th>Liên hệ</th>
                    <th>Ngày sinh & Giới tính</th>
                    <th>Địa chỉ</th>
                    <th>Thao tác</th>
                  </tr>
                </thead>
                <tbody>
                  {patients.map((pt) => (
                    <tr key={pt.id} data-testid={`rc-patient-row-${pt.id}`}>
                      <td>
                        <div className="rc-code-line">
                          <span className="appointment-code">{pt.patientCode}</span>
                          {pt.isWalkIn ? (
                            <span className="rc-walkin-tag">Walk-in</span>
                          ) : (
                            <span className="badge badge-teal">Tài khoản Web</span>
                          )}
                        </div>
                      </td>
                      <td>
                        <strong>{pt.fullName}</strong>
                      </td>
                      <td>
                        <div className="rc-patient-cell">
                          <span>{pt.phone}</span>
                          <small className="text-muted">{pt.email || 'Chưa đăng ký email'}</small>
                        </div>
                      </td>
                      <td>
                        <span>
                          {pt.dateOfBirth ? formatDateVN(pt.dateOfBirth) : '--/--/----'} •{' '}
                          {pt.gender ? GENDER_LABELS[pt.gender] : '--'}
                        </span>
                      </td>
                      <td>{pt.address || 'Chưa cập nhật'}</td>
                      <td>
                        <div className="rc-action-group">
                          {!isAdminReadLimited && (
                            <button
                              type="button"
                              className="btn btn-primary rc-btn-sm"
                              onClick={() => openWalkInModal(pt)}
                            >
                              <CalendarDays size={14} />
                              <span>Đặt lịch ngay</span>
                            </button>
                          )}
                          <button
                            type="button"
                            className="btn btn-secondary rc-btn-sm"
                            onClick={() => openEditPatientModal(pt)}
                          >
                            <Edit3 size={14} />
                            <span>Sửa hành chính</span>
                          </button>
                        </div>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </section>
      )}
      </div>

      {/* ==================== MODAL 1: TỪ CHỐI LỊCH KHÁM (FR-APT-01) ==================== */}
      {rejectTarget && (
        <div className="modal-backdrop">
          <div
            className="modal-card"
            role="dialog"
            aria-modal="true"
            aria-label="Từ chối lịch khám chờ duyệt"
          >
            <div className="modal-header">
              <h2>Từ chối lịch khám chờ duyệt</h2>
              <button
                type="button"
                className="btn btn-secondary rc-icon-close"
                aria-label="Đóng hộp thoại"
                onClick={() => setRejectTarget(null)}
              >
                <X size={16} />
              </button>
            </div>
            <p className="text-muted">
              Mã hẹn <strong>{rejectTarget.appointmentCode}</strong> • Bệnh nhân{' '}
              <strong>{rejectTarget.patientName}</strong> ({rejectTarget.doctorName} —{' '}
              {formatSlotTime(rejectTarget.startTime)} ngày {formatDateVN(rejectTarget.slotDate)}).
              Khung giờ sẽ được giải phóng ngay sau khi từ chối.
            </p>
            <form onSubmit={handleRejectSubmit} className="page-stack">
              <div className="form-group">
                <label htmlFor="rc-reject-reason" className="form-label">
                  Lý do từ chối (bắt buộc 5–500 ký tự) *
                </label>
                <textarea
                  id="rc-reject-reason"
                  rows={3}
                  className="form-input"
                  placeholder="Ví dụ: Chuyên khoa chưa phù hợp với triệu chứng, đề nghị đặt sang Nội tổng quát..."
                  value={rejectReason}
                  onChange={(e) => {
                    setRejectReason(e.target.value);
                    if (rejectError) setRejectError(null);
                  }}
                />
                {rejectError && <p className="field-error">{rejectError}</p>}
              </div>
              <div className="modal-actions">
                <button
                  type="button"
                  className="btn btn-secondary"
                  onClick={() => setRejectTarget(null)}
                  disabled={submittingReject}
                >
                  Đóng
                </button>
                <button type="submit" className="btn btn-danger" disabled={submittingReject}>
                  {submittingReject ? 'Đang xử lý...' : 'Xác nhận từ chối'}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {/* ==================== MODAL 2: CHECK-IN BỆNH NHÂN (FR-APT-02) ==================== */}
      {checkInTarget && (
        <div className="modal-backdrop">
          <div
            className="modal-card"
            role="dialog"
            aria-modal="true"
            aria-label="Xác nhận Check-in bệnh nhân"
          >
            <div className="modal-header">
              <h2>Xác nhận Check-in bệnh nhân</h2>
              <button
                type="button"
                className="btn btn-secondary rc-icon-close"
                aria-label="Đóng hộp thoại"
                onClick={() => setCheckInTarget(null)}
              >
                <X size={16} />
              </button>
            </div>

            <div className="rc-summary-strip">
              <div>
                <strong>{checkInTarget.patientName}</strong> ({checkInTarget.patientCode} •{' '}
                {checkInTarget.patientPhone})
              </div>
              <div>
                Mã hẹn: <strong>{checkInTarget.appointmentCode}</strong> •{' '}
                {checkInTarget.doctorName} ({checkInTarget.roomNumber}) •{' '}
                {formatSlotTime(checkInTarget.startTime)} – {formatSlotTime(checkInTarget.endTime)}
              </div>
            </div>

            <div className="booking-policy-box">
              <Clock size={18} />
              <div>
                <strong>Quy tắc Check-in (BR-15):</strong> Áp dụng đúng ngày khám, từ 60 phút trước
                đến 15 phút sau giờ bắt đầu slot. Nếu bệnh nhân đến trễ 16–30 phút và bác sĩ đồng ý,
                vui lòng tích chọn xác nhận Check-in trễ bên dưới.
              </div>
            </div>

            <form onSubmit={handleCheckInSubmit} className="page-stack">
              <label className="checkbox-row" htmlFor="rc-late-override">
                <input
                  id="rc-late-override"
                  type="checkbox"
                  checked={lateOverride}
                  onChange={(e) => setLateOverride(e.target.checked)}
                />
                <span>
                  Xác nhận Check-in trễ (16–30 phút sau giờ hẹn, đã được Bác sĩ đồng ý)
                </span>
              </label>

              <div className="form-group">
                <label htmlFor="rc-checkin-note" className="form-label">
                  Ghi chú Check-in (tùy chọn, tối đa 255 ký tự)
                </label>
                <input
                  id="rc-checkin-note"
                  type="text"
                  className="form-input"
                  placeholder="Ví dụ: Bệnh nhân đã đo huyết áp tại quầy tiếp đón..."
                  value={checkInNote}
                  onChange={(e) => {
                    setCheckInNote(e.target.value);
                    if (checkInError) setCheckInError(null);
                  }}
                />
                {checkInError && <p className="field-error">{checkInError}</p>}
              </div>

              <div className="modal-actions">
                <button
                  type="button"
                  className="btn btn-secondary"
                  onClick={() => setCheckInTarget(null)}
                  disabled={submittingCheckIn}
                >
                  Hủy bỏ
                </button>
                <button type="submit" className="btn btn-primary" disabled={submittingCheckIn}>
                  <UserCheck size={16} />
                  <span>{submittingCheckIn ? 'Đang cấp STT...' : 'Hoàn tất Check-in'}</span>
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {/* ==================== MODAL 3: ĐÁNH DẤU NO-SHOW (FR-APT-03 / BR-16) ==================== */}
      {noShowTarget && (
        <div className="modal-backdrop">
          <div
            className="modal-card"
            role="dialog"
            aria-modal="true"
            aria-label="Đánh dấu vắng mặt (No-show)"
          >
            <div className="modal-header">
              <h2>Đánh dấu vắng mặt (No-show)</h2>
              <button
                type="button"
                className="btn btn-secondary rc-icon-close"
                aria-label="Đóng hộp thoại"
                onClick={() => setNoShowTarget(null)}
              >
                <X size={16} />
              </button>
            </div>

            <p className="text-muted">
              Áp dụng cho lịch hẹn <strong>{noShowTarget.appointmentCode}</strong> của bệnh nhân{' '}
              <strong>{noShowTarget.patientName}</strong> đã quá <strong>15 phút</strong> kể từ giờ
              bắt đầu ({formatSlotTime(noShowTarget.startTime)}) mà chưa thực hiện Check-in
              (BR-16).
            </p>

            <form onSubmit={handleNoShowSubmit} className="page-stack">
              <div className="form-group">
                <label htmlFor="rc-noshow-note" className="form-label">
                  Ghi chú vắng mặt (tùy chọn)
                </label>
                <input
                  id="rc-noshow-note"
                  type="text"
                  className="form-input"
                  placeholder="Ví dụ: Đã gọi điện 2 lần lúc 08:20 nhưng bệnh nhân không nghe máy..."
                  value={noShowNote}
                  onChange={(e) => {
                    setNoShowNote(e.target.value);
                    if (noShowError) setNoShowError(null);
                  }}
                />
                {noShowError && <p className="field-error">{noShowError}</p>}
              </div>

              <div className="modal-actions">
                <button
                  type="button"
                  className="btn btn-secondary"
                  onClick={() => setNoShowTarget(null)}
                  disabled={submittingNoShow}
                >
                  Đóng
                </button>
                <button type="submit" className="btn btn-danger" disabled={submittingNoShow}>
                  {submittingNoShow ? 'Đang cập nhật...' : 'Xác nhận No-show'}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {/* ==================== MODAL 4: HỦY LỊCH HỘ TẠI QUẦY (FR-BOK-03 A1 / BR-11) ==================== */}
      {cancelTarget && (
        <div className="modal-backdrop">
          <div
            className="modal-card"
            role="dialog"
            aria-modal="true"
            aria-label="Hủy lịch khám tại quầy Lễ tân"
          >
            <div className="modal-header">
              <h2>Hủy lịch khám tại quầy Lễ tân</h2>
              <button
                type="button"
                className="btn btn-secondary rc-icon-close"
                aria-label="Đóng hộp thoại"
                onClick={() => setCancelTarget(null)}
              >
                <X size={16} />
              </button>
            </div>
            <p className="text-muted">
              Lễ tân được phép hủy lịch hộ bệnh nhân <strong>{cancelTarget.patientName}</strong> (mã{' '}
              <strong>{cancelTarget.appointmentCode}</strong>) kể cả trong vòng 4 giờ trước giờ khám
              theo yêu cầu qua hotline/quầy (BR-11).
            </p>
            <form onSubmit={handleCancelSubmit} className="page-stack">
              <div className="form-group">
                <label htmlFor="rc-cancel-reason" className="form-label">
                  Lý do hủy lịch (bắt buộc 5–500 ký tự) *
                </label>
                <textarea
                  id="rc-cancel-reason"
                  rows={3}
                  className="form-input"
                  placeholder="Ví dụ: Bệnh nhân gọi hotline báo bận việc đột xuất, xin hủy lịch..."
                  value={cancelReason}
                  onChange={(e) => {
                    setCancelReason(e.target.value);
                    if (cancelError) setCancelError(null);
                  }}
                />
                {cancelError && <p className="field-error">{cancelError}</p>}
              </div>
              <div className="modal-actions">
                <button
                  type="button"
                  className="btn btn-secondary"
                  onClick={() => setCancelTarget(null)}
                  disabled={submittingCancel}
                >
                  Đóng
                </button>
                <button type="submit" className="btn btn-danger" disabled={submittingCancel}>
                  {submittingCancel ? 'Đang hủy...' : 'Xác nhận hủy lịch'}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {/* ==================== MODAL 5: ĐỔI LỊCH HỘ TẠI QUẦY (FR-BOK-04) ==================== */}
      {rescheduleTarget && (
        <div className="modal-backdrop">
          <div
            className="modal-card modal-card-lg"
            role="dialog"
            aria-modal="true"
            aria-label="Đổi khung giờ khám tại quầy"
          >
            <div className="modal-header">
              <h2>Đổi khung giờ khám • {rescheduleTarget.appointmentCode}</h2>
              <button
                type="button"
                className="btn btn-secondary rc-icon-close"
                aria-label="Đóng hộp thoại"
                onClick={() => setRescheduleTarget(null)}
              >
                <X size={16} />
              </button>
            </div>

            <p className="text-muted">
              Bệnh nhân <strong>{rescheduleTarget.patientName}</strong> • Bác sĩ{' '}
              <strong>{rescheduleTarget.doctorName}</strong> ({rescheduleTarget.roomNumber}). Lịch
              cũ: {formatSlotTime(rescheduleTarget.startTime)} ngày{' '}
              {formatDateVN(rescheduleTarget.slotDate)}.
            </p>

            {rescheduleError && <AlertBanner variant="error">{rescheduleError}</AlertBanner>}

            <form onSubmit={handleRescheduleSubmit} className="page-stack">
              <div className="form-group">
                <label htmlFor="rc-reschedule-date" className="form-label">
                  Chọn ngày khám mới
                </label>
                <input
                  id="rc-reschedule-date"
                  type="date"
                  className="form-input"
                  min={todayISO}
                  max={maxBookingDateISO}
                  value={rescheduleDate}
                  onChange={(e) => {
                    setRescheduleDate(e.target.value);
                    setNewSlotId(null);
                  }}
                />
              </div>

              <div>
                <span className="form-label">Chọn khung giờ mới còn trống (AVAILABLE)</span>
                {loadingRescheduleSlots ? (
                  <p className="text-muted">Đang tải danh sách khung giờ...</p>
                ) : rescheduleSlots.length === 0 ? (
                  <p className="text-muted">Bác sĩ không có ca làm việc trong ngày này.</p>
                ) : (
                  <div className="slot-grid">
                    {rescheduleSlots.map((slot) => {
                      const disabled = slot.status !== 'AVAILABLE';
                      const selected = newSlotId === slot.id;
                      const label = `${formatSlotTime(slot.startTime)} – ${formatSlotTime(slot.endTime)}`;
                      return (
                        <button
                          key={slot.id}
                          type="button"
                          disabled={disabled}
                          aria-pressed={selected}
                          onClick={() => setNewSlotId(slot.id)}
                          className={`slot-btn slot-${slot.status.toLowerCase()} ${
                            selected ? 'is-selected' : ''
                          }`}
                        >
                          <span className="slot-time">{label}</span>
                          <span className="slot-status-text">
                            {slot.status === 'AVAILABLE' && 'Còn trống'}
                            {slot.status === 'FULL' && (
                              <>
                                <Lock size={12} /> Đã đầy
                              </>
                            )}
                            {slot.status === 'BLOCKED' && (
                              <>
                                <Lock size={12} /> Tạm khóa
                              </>
                            )}
                          </span>
                        </button>
                      );
                    })}
                  </div>
                )}
              </div>

              <div className="form-group">
                <label htmlFor="rc-reschedule-reason" className="form-label">
                  Lý do đổi lịch (tùy chọn)
                </label>
                <input
                  id="rc-reschedule-reason"
                  type="text"
                  className="form-input"
                  placeholder="Ví dụ: Đổi khung giờ theo yêu cầu của bệnh nhân tại quầy..."
                  value={rescheduleReason}
                  onChange={(e) => setRescheduleReason(e.target.value)}
                />
              </div>

              <div className="modal-actions">
                <button
                  type="button"
                  className="btn btn-secondary"
                  onClick={() => setRescheduleTarget(null)}
                  disabled={submittingReschedule}
                >
                  Đóng
                </button>
                <button
                  type="submit"
                  className="btn btn-primary"
                  disabled={submittingReschedule || !newSlotId}
                >
                  {submittingReschedule ? 'Đang đổi lịch...' : 'Xác nhận đổi lịch'}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {/* ==================== MODAL 6: ĐẶT LỊCH WALK-IN TẠI QUẦY (FR-BOK-01 A1 + FR-PAT-02) ==================== */}
      {walkInOpen && (
        <div className="modal-backdrop">
          <div
            className="modal-card modal-card-lg rc-walkin-modal"
            role="dialog"
            aria-modal="true"
            aria-label="Đặt lịch Walk-in tại quầy"
          >
            <div className="modal-header">
              <div>
                <span className="badge badge-teal">FR-BOK-01 A1 • FR-PAT-02</span>
                <h2>Đặt lịch Walk-in (Đặt hộ bệnh nhân tại quầy)</h2>
              </div>
              <button
                type="button"
                className="btn btn-secondary rc-icon-close"
                aria-label="Đóng hộp thoại"
                onClick={() => setWalkInOpen(false)}
              >
                <X size={16} />
              </button>
            </div>

            {/* Bước A: Chọn hoặc tạo hồ sơ bệnh nhân */}
            <div className="rc-walkin-section">
              <div className="rc-walkin-section-head">
                <h3>1. Hồ sơ bệnh nhân</h3>
                <div className="rc-mode-switch">
                  <button
                    type="button"
                    className={`chip-btn ${walkInPatientMode === 'EXISTING' ? 'is-active' : ''}`}
                    onClick={() => setWalkInPatientMode('EXISTING')}
                  >
                    Chọn bệnh nhân đã có hồ sơ
                  </button>
                  <button
                    type="button"
                    className={`chip-btn ${walkInPatientMode === 'CREATE_NEW' ? 'is-active' : ''}`}
                    onClick={() => {
                      setWalkInPatientMode('CREATE_NEW');
                      setNewPatientApiError(null);
                    }}
                  >
                    Tạo hồ sơ Walk-in mới
                  </button>
                </div>
              </div>

              {selectedWalkInPatient && walkInPatientMode === 'EXISTING' ? (
                <div className="rc-selected-patient-box">
                  <div>
                    <span className="badge badge-teal">{selectedWalkInPatient.patientCode}</span>
                    <strong> {selectedWalkInPatient.fullName}</strong> • SĐT:{' '}
                    {selectedWalkInPatient.phone}
                    {selectedWalkInPatient.dateOfBirth && (
                      <span> • NS: {formatDateVN(selectedWalkInPatient.dateOfBirth)}</span>
                    )}
                  </div>
                  <button
                    type="button"
                    className="btn btn-secondary rc-btn-sm"
                    onClick={() => setSelectedWalkInPatient(null)}
                  >
                    Đổi bệnh nhân khác
                  </button>
                </div>
              ) : walkInPatientMode === 'EXISTING' ? (
                <div className="page-stack">
                  <input
                    type="search"
                    className="form-input"
                    aria-label="Tìm bệnh nhân đã có hồ sơ"
                    placeholder="Nhập SĐT, họ tên hoặc mã PAT-... để chọn nhanh..."
                    value={walkInPatientKeyword}
                    onChange={(e) => setWalkInPatientKeyword(e.target.value)}
                  />
                  <div className="rc-patient-pick-list">
                    {filteredWalkInPatients.length === 0 ? (
                      <p className="text-muted">
                        Chưa có hồ sơ khớp từ khóa. Hãy chuyển sang &ldquo;Tạo hồ sơ Walk-in
                        mới&rdquo;.
                      </p>
                    ) : (
                      filteredWalkInPatients.map((pt) => (
                        <div key={pt.id} className="rc-patient-pick-item">
                          <div>
                            <strong>{pt.fullName}</strong> ({pt.patientCode}) • {pt.phone}
                          </div>
                          <button
                            type="button"
                            className="btn btn-secondary rc-btn-sm"
                            onClick={() => setSelectedWalkInPatient(pt)}
                          >
                            Chọn
                          </button>
                        </div>
                      ))
                    )}
                  </div>
                </div>
              ) : (
                /* Form tạo nhanh hồ sơ khách Walk-in mới ngay trong Modal */
                <form
                  className="rc-new-patient-form"
                  onSubmit={(e) => void handleCreateWalkInPatient(e, 'SELECT_FOR_BOOKING')}
                >
                  {newPatientApiError && (
                    <AlertBanner variant="warning" title="Không thể tạo hồ sơ mới">
                      <div className="rc-conflict-suggest">
                        <span>{newPatientApiError}</span>
                        {newPatientDuplicateConflict && (
                          <button
                            type="button"
                            className="btn btn-secondary rc-btn-sm"
                            onClick={() => {
                              setWalkInPatientKeyword(
                                newPatientForm.email?.trim() || newPatientForm.phone.trim(),
                              );
                              setWalkInPatientMode('EXISTING');
                            }}
                          >
                            Chuyển sang chọn hồ sơ hiện có
                          </button>
                        )}
                      </div>
                    </AlertBanner>
                  )}
                  <div className="profile-two-cols">
                    <div className="form-group">
                      <label htmlFor="walkin-pt-fullname" className="form-label">
                        Họ và tên bệnh nhân *
                      </label>
                      <input
                        id="walkin-pt-fullname"
                        type="text"
                        className="form-input"
                        placeholder="Ví dụ: Phạm Quốc Bảo"
                        value={newPatientForm.fullName}
                        onChange={(e) =>
                          setNewPatientForm((prev) => ({ ...prev, fullName: e.target.value }))
                        }
                      />
                      {newPatientFieldErrors.fullName && (
                        <p className="field-error">{newPatientFieldErrors.fullName}</p>
                      )}
                    </div>

                    <div className="form-group">
                      <label htmlFor="walkin-pt-phone" className="form-label">
                        Số điện thoại *
                      </label>
                      <input
                        id="walkin-pt-phone"
                        type="tel"
                        className="form-input"
                        placeholder="0913000003"
                        value={newPatientForm.phone}
                        onChange={(e) =>
                          setNewPatientForm((prev) => ({ ...prev, phone: e.target.value }))
                        }
                      />
                      {newPatientFieldErrors.phone && (
                        <p className="field-error">{newPatientFieldErrors.phone}</p>
                      )}
                    </div>

                    <div className="form-group">
                      <label htmlFor="walkin-pt-dob" className="form-label">
                        Ngày sinh *
                      </label>
                      <input
                        id="walkin-pt-dob"
                        type="date"
                        className="form-input"
                        max={todayISO}
                        value={newPatientForm.dateOfBirth}
                        onChange={(e) =>
                          setNewPatientForm((prev) => ({ ...prev, dateOfBirth: e.target.value }))
                        }
                      />
                      {newPatientFieldErrors.dateOfBirth && (
                        <p className="field-error">{newPatientFieldErrors.dateOfBirth}</p>
                      )}
                    </div>

                    <div className="form-group">
                      <label htmlFor="walkin-pt-gender" className="form-label">
                        Giới tính *
                      </label>
                      <select
                        id="walkin-pt-gender"
                        className="form-input"
                        value={newPatientForm.gender}
                        onChange={(e) =>
                          setNewPatientForm((prev) => ({
                            ...prev,
                            gender: e.target.value as Gender,
                          }))
                        }
                      >
                        <option value="MALE">Nam</option>
                        <option value="FEMALE">Nữ</option>
                        <option value="OTHER">Khác</option>
                      </select>
                      {newPatientFieldErrors.gender && (
                        <p className="field-error">{newPatientFieldErrors.gender}</p>
                      )}
                    </div>

                    <div className="form-group">
                      <label htmlFor="walkin-pt-email" className="form-label">
                        Email (tùy chọn)
                      </label>
                      <input
                        id="walkin-pt-email"
                        type="email"
                        className="form-input"
                        placeholder="Để trống nếu khách không dùng email"
                        value={newPatientForm.email ?? ''}
                        onChange={(e) =>
                          setNewPatientForm((prev) => ({ ...prev, email: e.target.value }))
                        }
                      />
                      {newPatientFieldErrors.email && (
                        <p className="field-error">{newPatientFieldErrors.email}</p>
                      )}
                    </div>

                    <div className="form-group">
                      <label htmlFor="walkin-pt-address" className="form-label">
                        Địa chỉ
                      </label>
                      <input
                        id="walkin-pt-address"
                        type="text"
                        className="form-input"
                        placeholder="Số nhà, đường, quận/huyện..."
                        value={newPatientForm.address ?? ''}
                        onChange={(e) =>
                          setNewPatientForm((prev) => ({ ...prev, address: e.target.value }))
                        }
                      />
                      {newPatientFieldErrors.address && (
                        <p className="field-error">{newPatientFieldErrors.address}</p>
                      )}
                    </div>
                  </div>

                  <div className="rc-inline-submit">
                    <button
                      type="submit"
                      className="btn btn-primary"
                      disabled={creatingWalkInPatient}
                    >
                      <UserPlus size={16} />
                      <span>
                        {creatingWalkInPatient
                          ? 'Đang tạo mã PAT...'
                          : 'Lưu hồ sơ & Chọn bệnh nhân này'}
                      </span>
                    </button>
                  </div>
                </form>
              )}
            </div>

            {/* Bước B: Chọn bác sĩ, ngày, khung giờ & xác nhận tạo lịch CONFIRMED */}
            <form className="rc-walkin-section page-stack" onSubmit={handleCreateWalkInBooking}>
              <h3>2. Chọn bác sĩ & khung giờ khám (Lịch tạo mới ở trạng thái Đã xác nhận ngay)</h3>

              {walkInBookingError && (
                <AlertBanner variant="error" title="Không thể tạo lịch hẹn Walk-in">
                  {walkInBookingError}
                </AlertBanner>
              )}

              <div className="profile-three-cols">
                <div className="form-group">
                  <label htmlFor="walkin-specialty" className="form-label">
                    Chuyên khoa
                  </label>
                  <select
                    id="walkin-specialty"
                    className="form-input"
                    value={walkInSpecialtyId}
                    onChange={(e) => {
                      setWalkInSpecialtyId(Number(e.target.value));
                      setWalkInSlotId(null);
                    }}
                  >
                    <option value={0}>Tất cả chuyên khoa</option>
                    {specialties.map((sp) => (
                      <option key={sp.id} value={sp.id}>
                        {sp.name}
                      </option>
                    ))}
                  </select>
                </div>

                <div className="form-group">
                  <label htmlFor="walkin-doctor" className="form-label">
                    Bác sĩ khám *
                  </label>
                  <select
                    id="walkin-doctor"
                    className="form-input"
                    value={walkInDoctorId}
                    onChange={(e) => {
                      setWalkInDoctorId(Number(e.target.value));
                      setWalkInSlotId(null);
                    }}
                  >
                    {filteredWalkInDoctors.map((doc) => (
                      <option key={doc.id} value={doc.id}>
                        {doc.title} {doc.fullName} ({doc.roomNumber} •{' '}
                        {formatCurrencyVND(doc.consultationFee)})
                      </option>
                    ))}
                  </select>
                </div>

                <div className="form-group">
                  <label htmlFor="walkin-date" className="form-label">
                    Ngày khám (BR-08) *
                  </label>
                  <input
                    id="walkin-date"
                    type="date"
                    className="form-input"
                    min={todayISO}
                    max={maxBookingDateISO}
                    value={walkInDate}
                    onChange={(e) => {
                      setWalkInDate(e.target.value);
                      setWalkInSlotId(null);
                    }}
                  />
                </div>
              </div>

              <div>
                <div className="slot-legend">
                  <span className="slot-legend-item">
                    <span className="slot-dot slot-dot-available" /> Còn trống (AVAILABLE)
                  </span>
                  <span className="slot-legend-item">
                    <span className="slot-dot slot-dot-full" /> Đã đầy (FULL)
                  </span>
                  <span className="slot-legend-item">
                    <span className="slot-dot slot-dot-blocked" /> Tạm khóa / Bác sĩ nghỉ (BLOCKED)
                  </span>
                </div>

                {loadingWalkInSlots ? (
                  <p className="text-muted">Đang tải khung giờ trống...</p>
                ) : walkInSlots.length === 0 ? (
                  <p className="text-muted">
                    Bác sĩ chưa có lịch phân công hoặc không còn khung giờ trong ngày này.
                  </p>
                ) : (
                  <div className="slot-grid rc-walkin-slot-grid">
                    {walkInSlots.map((slot) => {
                      const disabled = slot.status !== 'AVAILABLE';
                      const selected = walkInSlotId === slot.id;
                      const timeLabel = `${formatSlotTime(slot.startTime)} – ${formatSlotTime(slot.endTime)}`;
                      return (
                        <button
                          key={slot.id}
                          type="button"
                          disabled={disabled}
                          aria-pressed={selected}
                          onClick={() => setWalkInSlotId(slot.id)}
                          className={`slot-btn slot-${slot.status.toLowerCase()} ${
                            selected ? 'is-selected' : ''
                          }`}
                        >
                          <span className="slot-time">{timeLabel}</span>
                          <span className="slot-status-text">
                            {slot.status === 'AVAILABLE' && 'Còn trống'}
                            {slot.status === 'FULL' && (
                              <>
                                <Lock size={12} /> Đã đầy
                              </>
                            )}
                            {slot.status === 'BLOCKED' && (
                              <>
                                <Lock size={12} /> Đã khóa
                              </>
                            )}
                          </span>
                        </button>
                      );
                    })}
                  </div>
                )}
              </div>

              <div className="form-group">
                <label htmlFor="walkin-symptoms" className="form-label">
                  Triệu chứng / Lý do khám ({walkInSymptoms.length}/1000)
                </label>
                <textarea
                  id="walkin-symptoms"
                  rows={2}
                  maxLength={1000}
                  className="form-input"
                  placeholder="Mô tả ngắn triệu chứng ban đầu bệnh nhân khai tại quầy..."
                  value={walkInSymptoms}
                  onChange={(e) => setWalkInSymptoms(e.target.value)}
                />
              </div>

              {walkInDate === todayISO && (
                <label className="checkbox-row" htmlFor="walkin-auto-checkin">
                  <input
                    id="walkin-auto-checkin"
                    type="checkbox"
                    checked={walkInAutoCheckIn}
                    onChange={(e) => setWalkInAutoCheckIn(e.target.checked)}
                  />
                  <span>
                    Thực hiện Check-in cấp số thứ tự ngay sau khi đặt (dành cho khách đang có mặt
                    tại quầy)
                  </span>
                </label>
              )}

              <div className="modal-actions">
                <button
                  type="button"
                  className="btn btn-secondary"
                  onClick={() => setWalkInOpen(false)}
                  disabled={submittingWalkInBooking}
                >
                  Đóng
                </button>
                <button
                  type="submit"
                  className="btn btn-primary"
                  disabled={
                    submittingWalkInBooking || !selectedWalkInPatient || !walkInSlotId
                  }
                >
                  <CheckCircle2 size={16} />
                  <span>
                    {submittingWalkInBooking ? 'Đang giữ chỗ slot...' : 'Tạo lịch hẹn Walk-in'}
                  </span>
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {/* ==================== MODAL 7: TẠO HỒ SƠ WALK-IN ĐỘC LẬP (FR-PAT-02) ==================== */}
      {standaloneCreatePatientOpen && (
        <div className="modal-backdrop">
          <div
            className="modal-card modal-card-lg"
            role="dialog"
            aria-modal="true"
            aria-label="Thêm hồ sơ khách Walk-in mới"
          >
            <div className="modal-header">
              <h2>Thêm hồ sơ khách Walk-in mới</h2>
              <button
                type="button"
                className="btn btn-secondary rc-icon-close"
                aria-label="Đóng hộp thoại"
                onClick={() => setStandaloneCreatePatientOpen(false)}
              >
                <X size={16} />
              </button>
            </div>

            {newPatientApiError && <AlertBanner variant="warning">{newPatientApiError}</AlertBanner>}

            <form
              className="page-stack"
              onSubmit={(e) => void handleCreateWalkInPatient(e, 'STANDALONE')}
            >
              <div className="profile-two-cols">
                <div className="form-group">
                  <label htmlFor="standalone-pt-fullname" className="form-label">
                    Họ và tên bệnh nhân *
                  </label>
                  <input
                    id="standalone-pt-fullname"
                    type="text"
                    className="form-input"
                    value={newPatientForm.fullName}
                    onChange={(e) =>
                      setNewPatientForm((prev) => ({ ...prev, fullName: e.target.value }))
                    }
                  />
                  {newPatientFieldErrors.fullName && (
                    <p className="field-error">{newPatientFieldErrors.fullName}</p>
                  )}
                </div>

                <div className="form-group">
                  <label htmlFor="standalone-pt-phone" className="form-label">
                    Số điện thoại *
                  </label>
                  <input
                    id="standalone-pt-phone"
                    type="tel"
                    className="form-input"
                    value={newPatientForm.phone}
                    onChange={(e) =>
                      setNewPatientForm((prev) => ({ ...prev, phone: e.target.value }))
                    }
                  />
                  {newPatientFieldErrors.phone && (
                    <p className="field-error">{newPatientFieldErrors.phone}</p>
                  )}
                </div>

                <div className="form-group">
                  <label htmlFor="standalone-pt-dob" className="form-label">
                    Ngày sinh *
                  </label>
                  <input
                    id="standalone-pt-dob"
                    type="date"
                    className="form-input"
                    max={todayISO}
                    value={newPatientForm.dateOfBirth}
                    onChange={(e) =>
                      setNewPatientForm((prev) => ({ ...prev, dateOfBirth: e.target.value }))
                    }
                  />
                  {newPatientFieldErrors.dateOfBirth && (
                    <p className="field-error">{newPatientFieldErrors.dateOfBirth}</p>
                  )}
                </div>

                <div className="form-group">
                  <label htmlFor="standalone-pt-gender" className="form-label">
                    Giới tính *
                  </label>
                  <select
                    id="standalone-pt-gender"
                    className="form-input"
                    value={newPatientForm.gender}
                    onChange={(e) =>
                      setNewPatientForm((prev) => ({
                        ...prev,
                        gender: e.target.value as Gender,
                      }))
                    }
                  >
                    <option value="MALE">Nam</option>
                    <option value="FEMALE">Nữ</option>
                    <option value="OTHER">Khác</option>
                  </select>
                </div>

                <div className="form-group">
                  <label htmlFor="standalone-pt-email" className="form-label">
                    Email (tùy chọn)
                  </label>
                  <input
                    id="standalone-pt-email"
                    type="email"
                    className="form-input"
                    value={newPatientForm.email ?? ''}
                    onChange={(e) =>
                      setNewPatientForm((prev) => ({ ...prev, email: e.target.value }))
                    }
                  />
                  {newPatientFieldErrors.email && (
                    <p className="field-error">{newPatientFieldErrors.email}</p>
                  )}
                </div>

                <div className="form-group">
                  <label htmlFor="standalone-pt-address" className="form-label">
                    Địa chỉ
                  </label>
                  <input
                    id="standalone-pt-address"
                    type="text"
                    className="form-input"
                    value={newPatientForm.address ?? ''}
                    onChange={(e) =>
                      setNewPatientForm((prev) => ({ ...prev, address: e.target.value }))
                    }
                  />
                </div>
              </div>

              <div className="modal-actions">
                <button
                  type="button"
                  className="btn btn-secondary"
                  onClick={() => setStandaloneCreatePatientOpen(false)}
                  disabled={creatingWalkInPatient}
                >
                  Hủy
                </button>
                <button type="submit" className="btn btn-primary" disabled={creatingWalkInPatient}>
                  {creatingWalkInPatient ? 'Đang lưu...' : 'Tạo hồ sơ bệnh nhân'}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {/* ==================== MODAL 8: SỬA THÔNG TIN HÀNH CHÍNH BỆNH NHÂN (FR-PAT-02 A1) ==================== */}
      {editPatientTarget && (
        <div className="modal-backdrop">
          <div
            className="modal-card"
            role="dialog"
            aria-modal="true"
            aria-label="Cập nhật thông tin hành chính bệnh nhân"
          >
            <div className="modal-header">
              <h2>Cập nhật hành chính • {editPatientTarget.patientCode}</h2>
              <button
                type="button"
                className="btn btn-secondary rc-icon-close"
                aria-label="Đóng hộp thoại"
                onClick={() => setEditPatientTarget(null)}
              >
                <X size={16} />
              </button>
            </div>

            {editPatientBannerError && (
              <AlertBanner variant="error">{editPatientBannerError}</AlertBanner>
            )}

            <form onSubmit={handleEditPatientSubmit} className="page-stack">
              <div className="form-group">
                <label htmlFor="edit-pt-fullname" className="form-label">
                  Họ và tên *
                </label>
                <input
                  id="edit-pt-fullname"
                  type="text"
                  className="form-input"
                  value={editPatientForm.fullName}
                  onChange={(e) =>
                    setEditPatientForm((prev) => ({ ...prev, fullName: e.target.value }))
                  }
                />
                {editPatientErrors.fullName && (
                  <p className="field-error">{editPatientErrors.fullName}</p>
                )}
              </div>

              <div className="profile-two-cols">
                <div className="form-group">
                  <label htmlFor="edit-pt-phone" className="form-label">
                    Số điện thoại *
                  </label>
                  <input
                    id="edit-pt-phone"
                    type="tel"
                    className="form-input"
                    value={editPatientForm.phone}
                    onChange={(e) =>
                      setEditPatientForm((prev) => ({ ...prev, phone: e.target.value }))
                    }
                  />
                  {editPatientErrors.phone && (
                    <p className="field-error">{editPatientErrors.phone}</p>
                  )}
                </div>

                <div className="form-group">
                  <label htmlFor="edit-pt-dob" className="form-label">
                    Ngày sinh
                  </label>
                  <input
                    id="edit-pt-dob"
                    type="date"
                    className="form-input"
                    max={todayISO}
                    value={editPatientForm.dateOfBirth ?? ''}
                    onChange={(e) =>
                      setEditPatientForm((prev) => ({ ...prev, dateOfBirth: e.target.value }))
                    }
                  />
                  {editPatientErrors.dateOfBirth && (
                    <p className="field-error">{editPatientErrors.dateOfBirth}</p>
                  )}
                </div>
              </div>

              <div className="form-group">
                <label htmlFor="edit-pt-gender" className="form-label">
                  Giới tính
                </label>
                <select
                  id="edit-pt-gender"
                  className="form-input"
                  value={editPatientForm.gender ?? 'MALE'}
                  onChange={(e) =>
                    setEditPatientForm((prev) => ({ ...prev, gender: e.target.value as Gender }))
                  }
                >
                  <option value="MALE">Nam</option>
                  <option value="FEMALE">Nữ</option>
                  <option value="OTHER">Khác</option>
                </select>
              </div>

              <div className="form-group">
                <label htmlFor="edit-pt-address" className="form-label">
                  Địa chỉ liên hệ
                </label>
                <input
                  id="edit-pt-address"
                  type="text"
                  className="form-input"
                  value={editPatientForm.address ?? ''}
                  onChange={(e) =>
                    setEditPatientForm((prev) => ({ ...prev, address: e.target.value }))
                  }
                />
                {editPatientErrors.address && (
                  <p className="field-error">{editPatientErrors.address}</p>
                )}
              </div>

              <div className="modal-actions">
                <button
                  type="button"
                  className="btn btn-secondary"
                  onClick={() => setEditPatientTarget(null)}
                  disabled={submittingEditPatient}
                >
                  Hủy
                </button>
                <button type="submit" className="btn btn-primary" disabled={submittingEditPatient}>
                  {submittingEditPatient ? 'Đang lưu...' : 'Lưu thông tin hành chính'}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {/* ==================== MODAL 9: PHIẾU TIẾP ĐÓN / SỐ THỨ TỰ IN A4-A5 (BR-18 SAFE) ==================== */}
      {slipTarget && (
        <div className="modal-backdrop printable-modal-backdrop">
          <div
            className="modal-card modal-card-lg printable-modal-card"
            role="dialog"
            aria-modal="true"
            aria-label="Phiếu tiếp đón & Số thứ tự khám"
          >
            <div className="modal-header no-print">
              <h2>Phiếu tiếp đón & Số thứ tự khám</h2>
              <button
                type="button"
                className="btn btn-secondary rc-icon-close"
                aria-label="Đóng hộp thoại"
                onClick={() => setSlipTarget(null)}
              >
                <X size={16} />
              </button>
            </div>

            <div className="print-slip-box">
              <div className="print-slip-header">
                <div>
                  <strong>PHÒNG KHÁM ĐA KHOA CABS</strong>
                  <p>Phiếu tiếp đón hành chính tại Quầy Lễ tân</p>
                </div>
                <div className="print-slip-code">
                  <span>Mã lịch hẹn</span>
                  <strong>{slipTarget.appointmentCode}</strong>
                </div>
              </div>

              {typeof slipTarget.queueNumber === 'number' && (
                <div className="rc-print-queue-banner">
                  <span>SỐ THỨ TỰ PHÒNG {slipTarget.roomNumber}</span>
                  <strong>STT #{slipTarget.queueNumber}</strong>
                </div>
              )}

              <div className="booking-summary-grid">
                <div>
                  <span className="text-muted">Bệnh nhân</span>
                  <p>
                    <strong>{slipTarget.patientName}</strong> ({slipTarget.patientCode})
                  </p>
                </div>
                <div>
                  <span className="text-muted">Số điện thoại</span>
                  <p>
                    <strong>{slipTarget.patientPhone}</strong>
                  </p>
                </div>
                <div>
                  <span className="text-muted">Bác sĩ & Chuyên khoa</span>
                  <p>
                    <strong>{slipTarget.doctorName}</strong> — {slipTarget.specialtyName}
                  </p>
                </div>
                <div>
                  <span className="text-muted">Thời gian & Phòng khám</span>
                  <p>
                    <strong>
                      {formatSlotTime(slipTarget.startTime)} – {formatSlotTime(slipTarget.endTime)}
                    </strong>{' '}
                    ngày {formatDateVN(slipTarget.slotDate)} • Phòng {slipTarget.roomNumber}
                  </p>
                </div>
                <div>
                  <span className="text-muted">Trạng thái</span>
                  <p>
                    <span className={`appt-badge status-${slipTarget.status.toLowerCase()}`}>
                      {APPOINTMENT_STATUS_LABELS[slipTarget.status]}
                    </span>
                  </p>
                </div>
                {slipTarget.checkedInAt && (
                  <div>
                    <span className="text-muted">Thời điểm Check-in</span>
                    <p>
                      <strong>{formatDateTimeVN(slipTarget.checkedInAt)}</strong>
                    </p>
                  </div>
                )}
              </div>
            </div>

            <div className="modal-actions no-print">
              <button
                type="button"
                className="btn btn-secondary"
                onClick={() => setSlipTarget(null)}
              >
                Đóng
              </button>
              <button
                type="button"
                className="btn btn-primary"
                onClick={() => window.print()}
              >
                <Printer size={16} />
                <span>In phiếu tiếp đón</span>
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
