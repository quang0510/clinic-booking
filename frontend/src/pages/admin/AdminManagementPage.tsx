import {
  AlertTriangle,
  Building2,
  CalendarClock,
  CalendarOff,
  CheckCircle2,
  Edit3,
  Lock,
  Plus,
  RefreshCw,
  Search,
  ShieldCheck,
  Stethoscope,
  Unlock,
  UserPlus,
  Users,
  X,
  XCircle,
} from 'lucide-react';
import { useCallback, useEffect, useMemo, useState, type FormEvent } from 'react';
import { adminApi } from '../../api/adminApi';
import { clinicApi } from '../../api/clinicApi';
import { AlertBanner } from '../../components/AlertBanner';
import { useAuth } from '../../hooks/useAuth';
import type {
  AdminDoctorItem,
  AdminDoctorLeaveItem,
  AdminSpecialtyItem,
  AdminUserItem,
  CreateAdminDoctorLeavePayload,
  CreateDoctorSchedulePayload,
  CreateStaffUserPayload,
  DoctorScheduleItem,
  SaveDoctorProfilePayload,
  SaveSpecialtyPayload,
  SlotDurationOption,
  StaffRole,
  UserStatus,
} from '../../types/admin';
import { ROLE_LABELS, type Role } from '../../types/auth';
import type { DoctorStatus } from '../../types/clinic';
import type { LeaveStatus, LeaveType } from '../../types/doctor';
import {
  formatCurrencyVND,
  formatDateTimeVN,
  formatDateVN,
  getClinicDateISO,
} from '../../utils/dateTime';
import { normalizeApiError } from '../../utils/errorHandler';
import {
  validateAdminDoctorLeaveForm,
  validateDoctorProfileForm,
  validateDoctorScheduleForm,
  validateSpecialtyForm,
  validateStaffUserForm,
} from '../../utils/validation';

type AdminTabKey = 'USERS' | 'SPECIALTIES' | 'DOCTORS' | 'SCHEDULES' | 'LEAVES';

const WEEKDAY_OPTIONS: Array<{ day: number; label: string }> = [
  { day: 1, label: 'T2' },
  { day: 2, label: 'T3' },
  { day: 3, label: 'T4' },
  { day: 4, label: 'T5' },
  { day: 5, label: 'T6' },
  { day: 6, label: 'T7' },
  { day: 0, label: 'CN' },
];

const DOCTOR_STATUS_LABELS: Record<DoctorStatus, string> = {
  ACTIVE: 'Đang nhận lịch',
  ON_LEAVE: 'Đang nghỉ phép',
  INACTIVE: 'Ngừng hoạt động',
};

const LEAVE_STATUS_LABELS: Record<LeaveStatus, string> = {
  PENDING: 'Chờ duyệt',
  APPROVED: 'Đã duyệt',
  REJECTED: 'Đã từ chối',
};

const LEAVE_TYPE_LABELS: Record<LeaveType, string> = {
  PLANNED: 'Nghỉ có kế hoạch',
  EMERGENCY: 'Nghỉ đột xuất',
};

export function AdminManagementPage() {
  const { user: currentUser } = useAuth();
  const isAdmin = currentUser?.role !== 'RECEPTIONIST';
  const [activeTab, setActiveTab] = useState<AdminTabKey>(isAdmin ? 'USERS' : 'SCHEDULES');

  const [users, setUsers] = useState<AdminUserItem[]>([]);
  const [specialties, setSpecialties] = useState<AdminSpecialtyItem[]>([]);
  const [doctors, setDoctors] = useState<AdminDoctorItem[]>([]);
  const [schedules, setSchedules] = useState<DoctorScheduleItem[]>([]);
  const [leaves, setLeaves] = useState<AdminDoctorLeaveItem[]>([]);

  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [isFallbackMode, setIsFallbackMode] = useState(false);

  const [feedbackSuccess, setFeedbackSuccess] = useState<string | null>(null);
  const [feedbackError, setFeedbackError] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState(false);

  // Filters — Tab 1: Users
  const [userRoleFilter, setUserRoleFilter] = useState<Role | 'ALL'>('ALL');
  const [userStatusFilter, setUserStatusFilter] = useState<UserStatus | 'ALL'>('ALL');
  const [userKeyword, setUserKeyword] = useState('');

  // Filters — Tab 2: Specialties
  const [specialtyStatusFilter, setSpecialtyStatusFilter] = useState<'ALL' | 'ACTIVE' | 'INACTIVE'>(
    'ALL',
  );
  const [specialtyKeyword, setSpecialtyKeyword] = useState('');

  // Filters — Tab 3: Doctors
  const [doctorSpecialtyFilter, setDoctorSpecialtyFilter] = useState<number>(0);
  const [doctorStatusFilter, setDoctorStatusFilter] = useState<DoctorStatus | 'ALL'>('ALL');
  const [doctorKeyword, setDoctorKeyword] = useState('');

  // Filters — Tab 4: Schedules
  const [scheduleDoctorFilter, setScheduleDoctorFilter] = useState<number>(0);
  const [scheduleDateFilter, setScheduleDateFilter] = useState<string>('');

  // Filters — Tab 5: Leaves
  const [leaveStatusFilter, setLeaveStatusFilter] = useState<LeaveStatus | 'ALL'>('ALL');
  const [leaveDoctorFilter, setLeaveDoctorFilter] = useState<number>(0);

  // Modal states — Tab 1: Create Staff User & Confirm Lock & Edit Role
  const [createUserOpen, setCreateUserOpen] = useState(false);
  const [staffForm, setStaffForm] = useState<CreateStaffUserPayload>({
    fullName: '',
    email: '',
    phone: '',
    role: 'DOCTOR',
    password: '',
  });
  const [staffFieldErrors, setStaffFieldErrors] = useState<Record<string, string>>({});
  const [staffModalError, setStaffModalError] = useState<string | null>(null);
  const [confirmLockUser, setConfirmLockUser] = useState<AdminUserItem | null>(null);
  const [editingRoleUser, setEditingRoleUser] = useState<AdminUserItem | null>(null);
  const [nextRoleValue, setNextRoleValue] = useState<StaffRole>('DOCTOR');

  // Modal states — Tab 2: Create / Edit Specialty
  const [specialtyModalOpen, setSpecialtyModalOpen] = useState(false);
  const [editingSpecialty, setEditingSpecialty] = useState<AdminSpecialtyItem | null>(null);
  const [specialtyForm, setSpecialtyForm] = useState<SaveSpecialtyPayload>({
    code: '',
    name: '',
    description: '',
  });
  const [specialtyFieldErrors, setSpecialtyFieldErrors] = useState<Record<string, string>>({});
  const [specialtyModalError, setSpecialtyModalError] = useState<string | null>(null);

  // Modal states — Tab 3: Create / Edit Doctor
  const [doctorModalOpen, setDoctorModalOpen] = useState(false);
  const [editingDoctor, setEditingDoctor] = useState<AdminDoctorItem | null>(null);
  const [doctorForm, setDoctorForm] = useState<SaveDoctorProfilePayload>({
    userId: 0,
    specialtyId: 0,
    title: '',
    licenseNumber: '',
    yearsOfExperience: 5,
    consultationFee: 250000,
    roomNumber: '',
    bio: '',
    status: 'ACTIVE',
  });
  const [doctorFieldErrors, setDoctorFieldErrors] = useState<Record<string, string>>({});
  const [doctorModalError, setDoctorModalError] = useState<string | null>(null);

  // Modal states — Tab 4: Create Schedule
  const [scheduleModalOpen, setScheduleModalOpen] = useState(false);
  const [scheduleForm, setScheduleForm] = useState<CreateDoctorSchedulePayload>({
    doctorId: 0,
    mode: 'SINGLE',
    workDate: getClinicDateISO(1),
    toDate: getClinicDateISO(7),
    daysOfWeek: [1, 2, 3, 4, 5],
    startTime: '08:00',
    endTime: '12:00',
    slotDurationMinutes: 30,
    maxPatientsPerSlot: 1,
  });
  const [scheduleFieldErrors, setScheduleFieldErrors] = useState<Record<string, string>>({});
  const [scheduleModalError, setScheduleModalError] = useState<string | null>(null);

  // Modal states — Tab 5: Confirm Approve Leave & Direct Admin Leave
  const [confirmApproveLeave, setConfirmApproveLeave] = useState<AdminDoctorLeaveItem | null>(null);
  const [leaveModalOpen, setLeaveModalOpen] = useState(false);
  const [leaveForm, setLeaveForm] = useState<CreateAdminDoctorLeavePayload>({
    doctorId: 0,
    leaveType: 'EMERGENCY',
    startDateTime: `${getClinicDateISO(1)}T08:00`,
    endDateTime: `${getClinicDateISO(1)}T12:00`,
    reason: '',
  });
  const [leaveFieldErrors, setLeaveFieldErrors] = useState<Record<string, string>>({});
  const [leaveModalError, setLeaveModalError] = useState<string | null>(null);

  const loadAllAdminData = useCallback(async () => {
    setLoading(true);
    setLoadError(null);
    try {
      if (!isAdmin) {
        // RECEPTIONIST chỉ có quyền xem/quản lý Ca làm việc & Lịch nghỉ (FR-SCH-01, FR-SCH-02)
        const [docsRes, schRes, leavesRes] = await Promise.all([
          clinicApi.searchDoctors(),
          adminApi.getSchedules(),
          adminApi.getDoctorLeaves(),
        ]);
        const mappedDoctors: AdminDoctorItem[] = docsRes.data.map((doc) => ({
          id: doc.id,
          userId: 0,
          userEmail: '',
          userPhone: '',
          fullName: doc.fullName,
          specialtyId: doc.specialtyId,
          specialtyCode: doc.specialtyCode ?? '',
          specialtyName: doc.specialtyName,
          title: doc.title,
          licenseNumber: '',
          yearsOfExperience: doc.yearsOfExperience,
          consultationFee: doc.consultationFee,
          roomNumber: doc.roomNumber ?? '',
          bio: doc.bio ?? '',
          status: 'ACTIVE',
          createdAt: '',
        }));
        setUsers([]);
        setSpecialties([]);
        setDoctors(mappedDoctors);
        setSchedules(schRes.data);
        setLeaves(leavesRes.data);
        setIsFallbackMode(docsRes.isFallback || schRes.isFallback || leavesRes.isFallback);
        return;
      }

      const [usersRes, specsRes, docsRes, schRes, leavesRes] = await Promise.all([
        adminApi.getUsers(),
        adminApi.getSpecialties(),
        adminApi.getDoctors(),
        adminApi.getSchedules(),
        adminApi.getDoctorLeaves(),
      ]);
      setUsers(usersRes.data);
      setSpecialties(specsRes.data);
      setDoctors(docsRes.data);
      setSchedules(schRes.data);
      setLeaves(leavesRes.data);
      setIsFallbackMode(
        usersRes.isFallback ||
          specsRes.isFallback ||
          docsRes.isFallback ||
          schRes.isFallback ||
          leavesRes.isFallback,
      );
    } catch (error) {
      const normalized = normalizeApiError(error);
      setLoadError(normalized.message);
    } finally {
      setLoading(false);
    }
  }, [isAdmin]);

  useEffect(() => {
    void loadAllAdminData();
  }, [loadAllAdminData]);

  function clearPageFeedback() {
    setFeedbackSuccess(null);
    setFeedbackError(null);
  }

  function switchTab(tab: AdminTabKey) {
    clearPageFeedback();
    setActiveTab(tab);
  }

  // Derived KPIs
  const activeSpecialties = useMemo(
    () => specialties.filter((s) => s.isActive),
    [specialties],
  );
  const activeDoctors = useMemo(
    () => doctors.filter((d) => d.status === 'ACTIVE'),
    [doctors],
  );
  const pendingLeaveCount = useMemo(
    () => leaves.filter((lv) => lv.status === 'PENDING').length,
    [leaves],
  );
  const totalSlotsCount = useMemo(
    () => schedules.reduce((acc, s) => acc + s.generatedSlotCount, 0),
    [schedules],
  );

  // Filtered collections
  const filteredUsers = useMemo(() => {
    const kw = userKeyword.trim().toLowerCase();
    return users.filter((u) => {
      if (userRoleFilter !== 'ALL' && u.role !== userRoleFilter) return false;
      if (userStatusFilter !== 'ALL' && u.status !== userStatusFilter) return false;
      if (kw) {
        const hay = `${u.fullName} ${u.email} ${u.phone}`.toLowerCase();
        if (!hay.includes(kw)) return false;
      }
      return true;
    });
  }, [users, userRoleFilter, userStatusFilter, userKeyword]);

  const filteredSpecialties = useMemo(() => {
    const kw = specialtyKeyword.trim().toLowerCase();
    return specialties.filter((s) => {
      if (specialtyStatusFilter === 'ACTIVE' && !s.isActive) return false;
      if (specialtyStatusFilter === 'INACTIVE' && s.isActive) return false;
      if (kw) {
        const hay = `${s.code} ${s.name} ${s.description}`.toLowerCase();
        if (!hay.includes(kw)) return false;
      }
      return true;
    });
  }, [specialties, specialtyStatusFilter, specialtyKeyword]);

  const filteredDoctors = useMemo(() => {
    const kw = doctorKeyword.trim().toLowerCase();
    return doctors.filter((d) => {
      if (doctorSpecialtyFilter > 0 && d.specialtyId !== doctorSpecialtyFilter) return false;
      if (doctorStatusFilter !== 'ALL' && d.status !== doctorStatusFilter) return false;
      if (kw) {
        const hay = `${d.title} ${d.fullName} ${d.licenseNumber} ${d.specialtyName} ${d.roomNumber} ${d.userEmail}`.toLowerCase();
        if (!hay.includes(kw)) return false;
      }
      return true;
    });
  }, [doctors, doctorSpecialtyFilter, doctorStatusFilter, doctorKeyword]);

  const filteredSchedules = useMemo(() => {
    return schedules.filter((sch) => {
      if (scheduleDoctorFilter > 0 && sch.doctorId !== scheduleDoctorFilter) return false;
      if (scheduleDateFilter && sch.workDate !== scheduleDateFilter) return false;
      return true;
    });
  }, [schedules, scheduleDoctorFilter, scheduleDateFilter]);

  const filteredLeaves = useMemo(() => {
    return leaves.filter((lv) => {
      if (leaveStatusFilter !== 'ALL' && lv.status !== leaveStatusFilter) return false;
      if (leaveDoctorFilter > 0 && lv.doctorId !== leaveDoctorFilter) return false;
      return true;
    });
  }, [leaves, leaveStatusFilter, leaveDoctorFilter]);

  const unlinkedDoctorUsers = useMemo(() => {
    const linkedIds = new Set(doctors.map((d) => d.userId));
    return users.filter(
      (u) =>
        u.role === 'DOCTOR' &&
        (editingDoctor ? u.id === editingDoctor.userId || !linkedIds.has(u.id) : !linkedIds.has(u.id)),
    );
  }, [users, doctors, editingDoctor]);

  // ==========================================
  // Handlers — Tab 1: Users & RBAC (FR-AUTH-04)
  // ==========================================
  function isCurrentAdminAccount(item: AdminUserItem): boolean {
    if (!currentUser) return false;
    return (
      item.id === currentUser.id ||
      item.email.trim().toLowerCase() === currentUser.email.trim().toLowerCase()
    );
  }

  function openCreateStaffModal() {
    clearPageFeedback();
    setStaffForm({
      fullName: '',
      email: '',
      phone: '',
      role: 'DOCTOR',
      password: '',
    });
    setStaffFieldErrors({});
    setStaffModalError(null);
    setCreateUserOpen(true);
  }

  async function handleCreateStaffSubmit(event: FormEvent) {
    event.preventDefault();
    setStaffModalError(null);
    const errors = validateStaffUserForm(staffForm);
    setStaffFieldErrors(errors);
    if (Object.keys(errors).length > 0) return;

    setSubmitting(true);
    try {
      const res = await adminApi.createStaffUser(staffForm);
      setUsers((prev) => [res.data, ...prev]);
      setCreateUserOpen(false);
      setFeedbackSuccess(
        `Đã tạo tài khoản nhân sự "${res.data.fullName}" (${ROLE_LABELS[res.data.role]}).`,
      );
    } catch (error) {
      const normalized = normalizeApiError(error);
      setStaffFieldErrors(normalized.fieldErrors);
      setStaffModalError(normalized.message);
    } finally {
      setSubmitting(false);
    }
  }

  async function handleUpdateUserStatus(target: AdminUserItem, nextStatus: UserStatus) {
    clearPageFeedback();
    if (isCurrentAdminAccount(target) && nextStatus === 'INACTIVE') {
      setFeedbackError('Không thể tự khóa tài khoản quản trị đang sử dụng (FR-AUTH-04 E1).');
      setConfirmLockUser(null);
      return;
    }

    setSubmitting(true);
    try {
      const res = await adminApi.updateUserStatus(target.id, { status: nextStatus });
      setUsers((prev) => prev.map((u) => (u.id === target.id ? res.data : u)));
      setConfirmLockUser(null);
      setFeedbackSuccess(
        nextStatus === 'INACTIVE'
          ? `Đã khóa tài khoản "${res.data.fullName}" và thu hồi toàn bộ phiên Refresh Token.`
          : `Đã mở khóa tài khoản "${res.data.fullName}".`,
      );
    } catch (error) {
      const normalized = normalizeApiError(error);
      setConfirmLockUser(null);
      setFeedbackError(normalized.message);
    } finally {
      setSubmitting(false);
    }
  }

  async function handleConfirmUpdateRole(event: FormEvent) {
    event.preventDefault();
    if (!editingRoleUser) return;
    clearPageFeedback();
    setSubmitting(true);
    try {
      const res = await adminApi.updateUserRole(editingRoleUser.id, { role: nextRoleValue });
      setUsers((prev) => prev.map((u) => (u.id === editingRoleUser.id ? res.data : u)));
      setEditingRoleUser(null);
      setFeedbackSuccess(
        `Đã cập nhật vai trò của "${res.data.fullName}" sang ${ROLE_LABELS[res.data.role]}.`,
      );
    } catch (error) {
      const normalized = normalizeApiError(error);
      setFeedbackError(normalized.message);
    } finally {
      setSubmitting(false);
    }
  }

  // ==========================================
  // Handlers — Tab 2: Specialties (FR-DOC-01)
  // ==========================================
  function openCreateSpecialtyModal() {
    clearPageFeedback();
    setEditingSpecialty(null);
    setSpecialtyForm({ code: '', name: '', description: '' });
    setSpecialtyFieldErrors({});
    setSpecialtyModalError(null);
    setSpecialtyModalOpen(true);
  }

  function openEditSpecialtyModal(spec: AdminSpecialtyItem) {
    clearPageFeedback();
    setEditingSpecialty(spec);
    setSpecialtyForm({
      code: spec.code,
      name: spec.name,
      description: spec.description,
    });
    setSpecialtyFieldErrors({});
    setSpecialtyModalError(null);
    setSpecialtyModalOpen(true);
  }

  async function handleSaveSpecialtySubmit(event: FormEvent) {
    event.preventDefault();
    setSpecialtyModalError(null);
    const normalizedForm: SaveSpecialtyPayload = {
      code: specialtyForm.code.trim().toUpperCase(),
      name: specialtyForm.name,
      description: specialtyForm.description,
    };
    const errors = validateSpecialtyForm(normalizedForm);
    setSpecialtyFieldErrors(errors);
    if (Object.keys(errors).length > 0) return;

    setSubmitting(true);
    try {
      if (editingSpecialty) {
        const res = await adminApi.updateSpecialty(editingSpecialty.id, normalizedForm);
        setSpecialties((prev) => prev.map((s) => (s.id === editingSpecialty.id ? res.data : s)));
        setFeedbackSuccess(`Đã cập nhật chuyên khoa "${res.data.name}" (${res.data.code}).`);
      } else {
        const res = await adminApi.createSpecialty(normalizedForm);
        setSpecialties((prev) => [...prev, res.data]);
        setFeedbackSuccess(
          `Đã thêm chuyên khoa "${res.data.name}" (${res.data.code}) và đồng bộ cho Đặt lịch & AI 1.`,
        );
      }
      setSpecialtyModalOpen(false);
    } catch (error) {
      const normalized = normalizeApiError(error);
      setSpecialtyFieldErrors(normalized.fieldErrors);
      setSpecialtyModalError(normalized.message);
    } finally {
      setSubmitting(false);
    }
  }

  async function handleToggleSpecialtyStatus(spec: AdminSpecialtyItem) {
    clearPageFeedback();
    setSubmitting(true);
    try {
      const res = await adminApi.updateSpecialtyStatus(spec.id, !spec.isActive);
      setSpecialties((prev) => prev.map((s) => (s.id === spec.id ? res.data : s)));
      setFeedbackSuccess(
        res.data.isActive
          ? `Đã kích hoạt lại chuyên khoa "${res.data.name}".`
          : `Đã ngừng hoạt động chuyên khoa "${res.data.name}".`,
      );
    } catch (error) {
      const normalized = normalizeApiError(error);
      setFeedbackError(normalized.message);
    } finally {
      setSubmitting(false);
    }
  }

  // ==========================================
  // Handlers — Tab 3: Doctors (FR-DOC-02)
  // ==========================================
  function openCreateDoctorModal() {
    clearPageFeedback();
    setEditingDoctor(null);
    setDoctorForm({
      userId: unlinkedDoctorUsers[0]?.id ?? 0,
      specialtyId: activeSpecialties[0]?.id ?? 0,
      title: '',
      licenseNumber: '',
      yearsOfExperience: 5,
      consultationFee: 250000,
      roomNumber: '',
      bio: '',
      status: 'ACTIVE',
    });
    setDoctorFieldErrors({});
    setDoctorModalError(null);
    setDoctorModalOpen(true);
  }

  function openEditDoctorModal(doc: AdminDoctorItem) {
    clearPageFeedback();
    setEditingDoctor(doc);
    setDoctorForm({
      userId: doc.userId,
      specialtyId: doc.specialtyId,
      title: doc.title,
      licenseNumber: doc.licenseNumber,
      yearsOfExperience: doc.yearsOfExperience,
      consultationFee: doc.consultationFee,
      roomNumber: doc.roomNumber,
      bio: doc.bio,
      status: doc.status,
    });
    setDoctorFieldErrors({});
    setDoctorModalError(null);
    setDoctorModalOpen(true);
  }

  async function handleSaveDoctorSubmit(event: FormEvent) {
    event.preventDefault();
    setDoctorModalError(null);
    const errors = validateDoctorProfileForm(doctorForm);
    setDoctorFieldErrors(errors);
    if (Object.keys(errors).length > 0) return;

    setSubmitting(true);
    try {
      if (editingDoctor) {
        const res = await adminApi.updateDoctor(editingDoctor.id, doctorForm);
        setDoctors((prev) => prev.map((d) => (d.id === editingDoctor.id ? res.data : d)));
        setFeedbackSuccess(
          `Đã cập nhật hồ sơ bác sĩ "${res.data.title} ${res.data.fullName}".`,
        );
      } else {
        const res = await adminApi.createDoctor(doctorForm);
        setDoctors((prev) => [res.data, ...prev]);
        setSpecialties((prev) =>
          prev.map((s) =>
            s.id === res.data.specialtyId ? { ...s, doctorCount: s.doctorCount + 1 } : s,
          ),
        );
        setFeedbackSuccess(
          `Đã thêm hồ sơ bác sĩ "${res.data.title} ${res.data.fullName}" (CCHN: ${res.data.licenseNumber}).`,
        );
      }
      setDoctorModalOpen(false);
    } catch (error) {
      const normalized = normalizeApiError(error);
      setDoctorFieldErrors(normalized.fieldErrors);
      setDoctorModalError(normalized.message);
    } finally {
      setSubmitting(false);
    }
  }

  async function handleToggleDoctorStatus(doc: AdminDoctorItem) {
    clearPageFeedback();
    const nextStatus: DoctorStatus = doc.status === 'ACTIVE' ? 'INACTIVE' : 'ACTIVE';
    setSubmitting(true);
    try {
      const res = await adminApi.updateDoctorStatus(doc.id, nextStatus);
      setDoctors((prev) => prev.map((d) => (d.id === doc.id ? res.data : d)));
      setFeedbackSuccess(
        `Đã chuyển trạng thái "${res.data.title} ${res.data.fullName}" sang ${DOCTOR_STATUS_LABELS[res.data.status]}.`,
      );
    } catch (error) {
      const normalized = normalizeApiError(error);
      setFeedbackError(normalized.message);
    } finally {
      setSubmitting(false);
    }
  }

  // ==========================================
  // Handlers — Tab 4: Schedules & Slots (FR-SCH-01)
  // ==========================================
  function openCreateScheduleModal() {
    clearPageFeedback();
    setScheduleForm({
      doctorId: activeDoctors[0]?.id ?? doctors[0]?.id ?? 0,
      mode: 'SINGLE',
      workDate: getClinicDateISO(1),
      toDate: getClinicDateISO(7),
      daysOfWeek: [1, 2, 3, 4, 5],
      startTime: '08:00',
      endTime: '12:00',
      slotDurationMinutes: 30,
      maxPatientsPerSlot: 1,
    });
    setScheduleFieldErrors({});
    setScheduleModalError(null);
    setScheduleModalOpen(true);
  }

  function toggleWeekdaySelection(day: number) {
    setScheduleForm((prev) => {
      const current = prev.daysOfWeek ?? [];
      const next = current.includes(day)
        ? current.filter((item) => item !== day)
        : [...current, day];
      return { ...prev, daysOfWeek: next };
    });
  }

  async function handleCreateScheduleSubmit(event: FormEvent) {
    event.preventDefault();
    setScheduleModalError(null);
    const errors = validateDoctorScheduleForm(scheduleForm);
    setScheduleFieldErrors(errors);
    if (Object.keys(errors).length > 0) return;

    setSubmitting(true);
    try {
      const res = await adminApi.createSchedule(scheduleForm);
      setSchedules((prev) =>
        [...prev, ...res.data.schedules].sort((a, b) =>
          `${a.workDate}T${a.startTime}`.localeCompare(`${b.workDate}T${b.startTime}`),
        ),
      );
      setScheduleModalOpen(false);
      setFeedbackSuccess(
        `Đã tạo ${res.data.schedules.length} ca làm việc và sinh ${res.data.totalGeneratedSlots} khung giờ khám mới.`,
      );
    } catch (error) {
      const normalized = normalizeApiError(error);
      setScheduleFieldErrors(normalized.fieldErrors);
      setScheduleModalError(normalized.message);
    } finally {
      setSubmitting(false);
    }
  }

  async function handleToggleSlotBlock(scheduleId: number, slotId: number, blocked: boolean) {
    clearPageFeedback();
    setSubmitting(true);
    try {
      const res = await adminApi.toggleSlotBlock(scheduleId, slotId, blocked);
      setSchedules((prev) =>
        prev.map((sch) => {
          if (sch.id !== scheduleId) return sch;
          const nextSlots = sch.slots.map((sl) => (sl.id === slotId ? res.data : sl));
          return {
            ...sch,
            slots: nextSlots,
            availableSlotCount: nextSlots.filter((s) => s.status === 'AVAILABLE').length,
            blockedSlotCount: nextSlots.filter((s) => s.status === 'BLOCKED').length,
          };
        }),
      );
      setFeedbackSuccess(
        blocked
          ? `Đã khóa thủ công khung giờ ${res.data.startTime.slice(0, 5)} – ${res.data.endTime.slice(0, 5)}.`
          : `Đã mở lại khung giờ ${res.data.startTime.slice(0, 5)} – ${res.data.endTime.slice(0, 5)}.`,
      );
    } catch (error) {
      const normalized = normalizeApiError(error);
      setFeedbackError(normalized.message);
    } finally {
      setSubmitting(false);
    }
  }

  // ==========================================
  // Handlers — Tab 5: Doctor Leaves (FR-SCH-02)
  // ==========================================
  function openCreateLeaveModal() {
    clearPageFeedback();
    setLeaveForm({
      doctorId: activeDoctors[0]?.id ?? doctors[0]?.id ?? 0,
      leaveType: 'EMERGENCY',
      startDateTime: `${getClinicDateISO(1)}T08:00`,
      endDateTime: `${getClinicDateISO(1)}T12:00`,
      reason: '',
    });
    setLeaveFieldErrors({});
    setLeaveModalError(null);
    setLeaveModalOpen(true);
  }

  async function handleApproveLeaveConfirm() {
    if (!confirmApproveLeave) return;
    clearPageFeedback();
    setSubmitting(true);
    try {
      const res = await adminApi.approveDoctorLeave(confirmApproveLeave.id);
      setLeaves((prev) => prev.map((lv) => (lv.id === confirmApproveLeave.id ? res.data : lv)));
      setConfirmApproveLeave(null);
      const blockedText =
        res.data.blockedSlotCount !== undefined
          ? ` và khóa ${res.data.blockedSlotCount} khung giờ liên quan`
          : '';
      const notifyText =
        res.data.affectedAppointmentCount > 0
          ? `; đã kích hoạt thông báo Email & In-app cho ${res.data.affectedAppointmentCount} lịch hẹn bị ảnh hưởng (BR-13).`
          : '.';
      setFeedbackSuccess(
        `Đã duyệt lịch nghỉ${blockedText} của ${res.data.doctorName}${notifyText}`,
      );
    } catch (error) {
      const normalized = normalizeApiError(error);
      setConfirmApproveLeave(null);
      setFeedbackError(normalized.message);
    } finally {
      setSubmitting(false);
    }
  }

  async function handleRejectLeave(leave: AdminDoctorLeaveItem) {
    clearPageFeedback();
    setSubmitting(true);
    try {
      const res = await adminApi.rejectDoctorLeave(leave.id);
      setLeaves((prev) => prev.map((lv) => (lv.id === leave.id ? res.data : lv)));
      setFeedbackSuccess(`Đã từ chối yêu cầu nghỉ của ${res.data.doctorName}.`);
    } catch (error) {
      const normalized = normalizeApiError(error);
      setFeedbackError(normalized.message);
    } finally {
      setSubmitting(false);
    }
  }

  async function handleCreateLeaveSubmit(event: FormEvent) {
    event.preventDefault();
    setLeaveModalError(null);
    const errors = validateAdminDoctorLeaveForm(leaveForm);
    setLeaveFieldErrors(errors);
    if (Object.keys(errors).length > 0) return;

    setSubmitting(true);
    try {
      const res = await adminApi.createDoctorLeave(leaveForm);
      setLeaves((prev) => [res.data, ...prev]);
      setLeaveModalOpen(false);
      setFeedbackSuccess(
        `Đã áp dụng lịch nghỉ (${LEAVE_TYPE_LABELS[res.data.leaveType]}) cho ${res.data.doctorName} và tự động khóa các khung giờ bị ảnh hưởng.`,
      );
    } catch (error) {
      const normalized = normalizeApiError(error);
      setLeaveFieldErrors(normalized.fieldErrors);
      setLeaveModalError(normalized.message);
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <div className="page-stack admin-management-page">
      <section className="card admin-hero-card">
        <div className="admin-hero-top">
          <div>
            <span className="screen-tag">SCR-10 • Phân hệ Quản trị viên</span>
            <h1 className="admin-page-title">Quản trị Danh mục, Nhân sự & Lịch làm việc</h1>
            <p className="admin-page-subtitle">
              Quản lý tập trung tài khoản nhân sự & phân quyền RBAC, danh mục chuyên khoa, hồ sơ bác
              sĩ, lưới ca làm việc tự sinh slot khám và phê duyệt lịch nghỉ bác sĩ.
            </p>
          </div>
          <button
            type="button"
            className="btn btn-secondary"
            onClick={() => void loadAllAdminData()}
            disabled={loading || submitting}
          >
            <RefreshCw size={16} aria-hidden="true" />
            <span>Làm mới dữ liệu</span>
          </button>
        </div>

        <div className="admin-kpi-grid" aria-label="Chỉ số tổng quan danh mục">
          <div className="admin-kpi-card">
            <span className="admin-kpi-icon is-blue" aria-hidden="true">
              <Users size={20} />
            </span>
            <div>
              <span className="admin-kpi-label">Tài khoản hệ thống</span>
              <strong className="admin-kpi-value">{users.length}</strong>
            </div>
          </div>

          <div className="admin-kpi-card">
            <span className="admin-kpi-icon is-teal" aria-hidden="true">
              <Building2 size={20} />
            </span>
            <div>
              <span className="admin-kpi-label">Chuyên khoa hoạt động</span>
              <strong className="admin-kpi-value">
                {activeSpecialties.length}/{specialties.length}
              </strong>
            </div>
          </div>

          <div className="admin-kpi-card">
            <span className="admin-kpi-icon is-green" aria-hidden="true">
              <Stethoscope size={20} />
            </span>
            <div>
              <span className="admin-kpi-label">Bác sĩ đang nhận lịch</span>
              <strong className="admin-kpi-value">
                {activeDoctors.length}/{doctors.length}
              </strong>
            </div>
          </div>

          <div className="admin-kpi-card">
            <span className="admin-kpi-icon is-purple" aria-hidden="true">
              <CalendarClock size={20} />
            </span>
            <div>
              <span className="admin-kpi-label">Ca làm & Tổng slot</span>
              <strong className="admin-kpi-value">
                {schedules.length} ca ({totalSlotsCount} slot)
              </strong>
            </div>
          </div>

          <div className="admin-kpi-card">
            <span className="admin-kpi-icon is-amber" aria-hidden="true">
              <CalendarOff size={20} />
            </span>
            <div>
              <span className="admin-kpi-label">Lịch nghỉ chờ duyệt</span>
              <strong className="admin-kpi-value">{pendingLeaveCount}</strong>
            </div>
          </div>
        </div>

        <div className="admin-tabs-bar" role="tablist" aria-label="Phân mục quản trị SCR-10">
          {isAdmin && (
            <>
              <button
                type="button"
                role="tab"
                aria-selected={activeTab === 'USERS'}
                className={`admin-tab-btn ${activeTab === 'USERS' ? 'is-active' : ''}`}
                onClick={() => switchTab('USERS')}
              >
                <ShieldCheck size={17} aria-hidden="true" />
                <span>Tài khoản & RBAC</span>
              </button>

              <button
                type="button"
                role="tab"
                aria-selected={activeTab === 'SPECIALTIES'}
                className={`admin-tab-btn ${activeTab === 'SPECIALTIES' ? 'is-active' : ''}`}
                onClick={() => switchTab('SPECIALTIES')}
              >
                <Building2 size={17} aria-hidden="true" />
                <span>Chuyên khoa</span>
              </button>

              <button
                type="button"
                role="tab"
                aria-selected={activeTab === 'DOCTORS'}
                className={`admin-tab-btn ${activeTab === 'DOCTORS' ? 'is-active' : ''}`}
                onClick={() => switchTab('DOCTORS')}
              >
                <Stethoscope size={17} aria-hidden="true" />
                <span>Hồ sơ Bác sĩ</span>
              </button>
            </>
          )}

          <button
            type="button"
            role="tab"
            aria-selected={activeTab === 'SCHEDULES'}
            className={`admin-tab-btn ${activeTab === 'SCHEDULES' ? 'is-active' : ''}`}
            onClick={() => switchTab('SCHEDULES')}
          >
            <CalendarClock size={17} aria-hidden="true" />
            <span>Ca làm việc & Slot</span>
          </button>

          <button
            type="button"
            role="tab"
            aria-selected={activeTab === 'LEAVES'}
            className={`admin-tab-btn ${activeTab === 'LEAVES' ? 'is-active' : ''}`}
            onClick={() => switchTab('LEAVES')}
          >
            <CalendarOff size={17} aria-hidden="true" />
            <span>{isAdmin ? 'Duyệt lịch nghỉ' : 'Lịch nghỉ bác sĩ'}</span>
            {pendingLeaveCount > 0 && (
              <span className="admin-tab-badge">{pendingLeaveCount}</span>
            )}
          </button>
        </div>
      </section>

      {isFallbackMode && (
        <AlertBanner variant="info" title="Chế độ dữ liệu mô phỏng phiên cục bộ">
          Một số API quản trị trên máy chủ chưa bật; hệ thống đang sử dụng kho dữ liệu mẫu trong
          phiên để kiểm thử đầy đủ quy tắc nghiệp vụ.
        </AlertBanner>
      )}

      {loadError && (
        <AlertBanner variant="error" title="Không tải được dữ liệu quản trị">
          {loadError}
        </AlertBanner>
      )}

      {feedbackSuccess && (
        <AlertBanner variant="success" title="Thao tác thành công">
          {feedbackSuccess}
        </AlertBanner>
      )}

      {feedbackError && (
        <AlertBanner variant="error" title="Không thể thực hiện thao tác">
          {feedbackError}
        </AlertBanner>
      )}

      {loading ? (
        <section className="card empty-state-box" aria-live="polite">
          <p>Đang tải dữ liệu quản trị phòng khám...</p>
        </section>
      ) : (
        <>
          {/* =====================================================
              TAB 1: TÀI KHOẢN & PHÂN QUYỀN RBAC (FR-AUTH-04)
             ===================================================== */}
          {activeTab === 'USERS' && (
            <section className="card admin-section-card" aria-label="Quản lý tài khoản nhân sự và RBAC">
              <div className="admin-toolbar">
                <div className="admin-filter-group">
                  <div className="admin-search-input-wrap">
                    <Search size={16} aria-hidden="true" />
                    <input
                      type="search"
                      className="form-input"
                      aria-label="Tìm kiếm tài khoản"
                      placeholder="Tìm họ tên, email hoặc SĐT..."
                      value={userKeyword}
                      onChange={(e) => setUserKeyword(e.target.value)}
                    />
                  </div>

                  <select
                    className="form-input admin-filter-select"
                    aria-label="Lọc theo vai trò"
                    value={userRoleFilter}
                    onChange={(e) => setUserRoleFilter(e.target.value as Role | 'ALL')}
                  >
                    <option value="ALL">Tất cả vai trò (4 RBAC)</option>
                    <option value="ADMIN">Quản trị viên (ADMIN)</option>
                    <option value="DOCTOR">Bác sĩ (DOCTOR)</option>
                    <option value="RECEPTIONIST">Lễ tân (RECEPTIONIST)</option>
                    <option value="PATIENT">Bệnh nhân (PATIENT)</option>
                  </select>

                  <select
                    className="form-input admin-filter-select"
                    aria-label="Lọc trạng thái tài khoản"
                    value={userStatusFilter}
                    onChange={(e) => setUserStatusFilter(e.target.value as UserStatus | 'ALL')}
                  >
                    <option value="ALL">Mọi trạng thái</option>
                    <option value="ACTIVE">Đang hoạt động</option>
                    <option value="INACTIVE">Đã khóa (INACTIVE)</option>
                  </select>
                </div>

                <button type="button" className="btn btn-primary" onClick={openCreateStaffModal}>
                  <UserPlus size={16} aria-hidden="true" />
                  <span>Tạo tài khoản nhân sự</span>
                </button>
              </div>

              {filteredUsers.length === 0 ? (
                <div className="empty-state-box">
                  <h3>Không có tài khoản khớp bộ lọc</h3>
                  <p>Hãy thử xóa từ khóa tìm kiếm hoặc chọn lại vai trò / trạng thái.</p>
                </div>
              ) : (
                <div className="table-responsive">
                  <table className="admin-data-table">
                    <thead>
                      <tr>
                        <th>Họ tên & Liên hệ</th>
                        <th>Vai trò RBAC</th>
                        <th>Trạng thái</th>
                        <th>Đăng nhập gần nhất</th>
                        <th>Thao tác</th>
                      </tr>
                    </thead>
                    <tbody>
                      {filteredUsers.map((item) => {
                        const isSelf = isCurrentAdminAccount(item);
                        return (
                          <tr key={item.id} data-testid={`admin-user-row-${item.id}`}>
                            <td>
                              <div className="admin-cell-primary">
                                <strong>{item.fullName}</strong>
                                {isSelf && <span className="admin-self-pill">Tài khoản của bạn</span>}
                              </div>
                              <div className="admin-cell-sub">
                                {item.email} • {item.phone}
                              </div>
                            </td>
                            <td>
                              <span className={`admin-role-badge role-${item.role.toLowerCase()}`}>
                                {ROLE_LABELS[item.role]}
                              </span>
                            </td>
                            <td>
                              <span
                                className={`admin-status-pill ${
                                  item.status === 'ACTIVE' ? 'is-active' : 'is-inactive'
                                }`}
                              >
                                {item.status === 'ACTIVE' ? 'Đang hoạt động' : 'Đã khóa'}
                              </span>
                            </td>
                            <td>
                              {item.lastLoginAt ? formatDateTimeVN(item.lastLoginAt) : 'Chưa đăng nhập'}
                            </td>
                            <td>
                              <div className="admin-row-actions">
                                {item.role !== 'PATIENT' && !isSelf && (
                                  <button
                                    type="button"
                                    className="btn btn-secondary btn-sm"
                                    disabled={submitting}
                                    onClick={() => {
                                      setEditingRoleUser(item);
                                      setNextRoleValue(item.role as StaffRole);
                                    }}
                                  >
                                    <Edit3 size={14} aria-hidden="true" />
                                    <span>Đổi vai trò</span>
                                  </button>
                                )}

                                {isSelf ? (
                                  <button
                                    type="button"
                                    className="btn btn-secondary btn-sm"
                                    disabled
                                    title="Không thể tự khóa tài khoản quản trị đang sử dụng (FR-AUTH-04 E1)"
                                  >
                                    <ShieldCheck size={14} aria-hidden="true" />
                                    <span>Đang dùng</span>
                                  </button>
                                ) : item.status === 'ACTIVE' ? (
                                  <button
                                    type="button"
                                    className="btn btn-danger-outline btn-sm"
                                    disabled={submitting}
                                    onClick={() => setConfirmLockUser(item)}
                                  >
                                    <Lock size={14} aria-hidden="true" />
                                    <span>Khóa tài khoản</span>
                                  </button>
                                ) : (
                                  <button
                                    type="button"
                                    className="btn btn-primary btn-sm"
                                    disabled={submitting}
                                    onClick={() => void handleUpdateUserStatus(item, 'ACTIVE')}
                                  >
                                    <Unlock size={14} aria-hidden="true" />
                                    <span>Mở khóa</span>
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
          )}

          {/* =====================================================
              TAB 2: QUẢN LÝ CHUYÊN KHOA (FR-DOC-01, BR-06)
             ===================================================== */}
          {activeTab === 'SPECIALTIES' && (
            <section className="card admin-section-card" aria-label="Quản lý danh mục chuyên khoa">
              <div className="admin-toolbar">
                <div className="admin-filter-group">
                  <div className="admin-search-input-wrap">
                    <Search size={16} aria-hidden="true" />
                    <input
                      type="search"
                      className="form-input"
                      aria-label="Tìm kiếm chuyên khoa"
                      placeholder="Tìm theo mã hoặc tên chuyên khoa..."
                      value={specialtyKeyword}
                      onChange={(e) => setSpecialtyKeyword(e.target.value)}
                    />
                  </div>

                  <select
                    className="form-input admin-filter-select"
                    aria-label="Lọc trạng thái chuyên khoa"
                    value={specialtyStatusFilter}
                    onChange={(e) =>
                      setSpecialtyStatusFilter(e.target.value as 'ALL' | 'ACTIVE' | 'INACTIVE')
                    }
                  >
                    <option value="ALL">Tất cả chuyên khoa</option>
                    <option value="ACTIVE">Đang hoạt động</option>
                    <option value="INACTIVE">Ngừng hoạt động</option>
                  </select>
                </div>

                <button
                  type="button"
                  className="btn btn-primary"
                  onClick={openCreateSpecialtyModal}
                >
                  <Plus size={16} aria-hidden="true" />
                  <span>Thêm chuyên khoa</span>
                </button>
              </div>

              {filteredSpecialties.length === 0 ? (
                <div className="empty-state-box">
                  <h3>Chưa có chuyên khoa phù hợp</h3>
                  <p>Bạn có thể xóa bộ lọc hoặc thêm chuyên khoa khám bệnh mới.</p>
                </div>
              ) : (
                <div className="table-responsive">
                  <table className="admin-data-table">
                    <thead>
                      <tr>
                        <th>Mã & Tên chuyên khoa</th>
                        <th>Mô tả phạm vi khám (Ngữ cảnh AI 1)</th>
                        <th>Nhân sự & Lịch chờ</th>
                        <th>Trạng thái</th>
                        <th>Thao tác</th>
                      </tr>
                    </thead>
                    <tbody>
                      {filteredSpecialties.map((spec) => (
                        <tr key={spec.id} data-testid={`admin-specialty-row-${spec.id}`}>
                          <td>
                            <div className="admin-cell-primary">
                              <strong>{spec.name}</strong>
                            </div>
                            <code className="admin-code-chip">{spec.code}</code>
                          </td>
                          <td className="admin-desc-col">{spec.description}</td>
                          <td>
                            <div className="admin-cell-stack">
                              <span>{spec.doctorCount} bác sĩ</span>
                              {spec.upcomingAppointmentCount > 0 ? (
                                <span className="admin-warn-chip">
                                  {spec.upcomingAppointmentCount} lịch chờ tương lai
                                </span>
                              ) : (
                                <span className="admin-muted-note">0 lịch chờ</span>
                              )}
                            </div>
                          </td>
                          <td>
                            <span
                              className={`admin-status-pill ${
                                spec.isActive ? 'is-active' : 'is-inactive'
                              }`}
                            >
                              {spec.isActive ? 'Đang hoạt động' : 'Ngừng hoạt động'}
                            </span>
                          </td>
                          <td>
                            <div className="admin-row-actions">
                              <button
                                type="button"
                                className="btn btn-secondary btn-sm"
                                disabled={submitting}
                                onClick={() => openEditSpecialtyModal(spec)}
                              >
                                <Edit3 size={14} aria-hidden="true" />
                                <span>Sửa</span>
                              </button>
                              <button
                                type="button"
                                className={`btn btn-sm ${
                                  spec.isActive ? 'btn-danger-outline' : 'btn-primary'
                                }`}
                                disabled={submitting}
                                onClick={() => void handleToggleSpecialtyStatus(spec)}
                              >
                                <span>
                                  {spec.isActive ? 'Ngừng hoạt động' : 'Kích hoạt lại'}
                                </span>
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

          {/* =====================================================
              TAB 3: HỒ SƠ BÁC SĨ (FR-DOC-02, BR-06)
             ===================================================== */}
          {activeTab === 'DOCTORS' && (
            <section className="card admin-section-card" aria-label="Quản lý hồ sơ chuyên môn bác sĩ">
              <div className="admin-toolbar">
                <div className="admin-filter-group">
                  <div className="admin-search-input-wrap">
                    <Search size={16} aria-hidden="true" />
                    <input
                      type="search"
                      className="form-input"
                      aria-label="Tìm kiếm hồ sơ bác sĩ"
                      placeholder="Tìm tên BS, số CCHN, phòng khám..."
                      value={doctorKeyword}
                      onChange={(e) => setDoctorKeyword(e.target.value)}
                    />
                  </div>

                  <select
                    className="form-input admin-filter-select"
                    aria-label="Lọc bác sĩ theo chuyên khoa"
                    value={doctorSpecialtyFilter}
                    onChange={(e) => setDoctorSpecialtyFilter(Number(e.target.value))}
                  >
                    <option value={0}>Tất cả chuyên khoa</option>
                    {specialties.map((s) => (
                      <option key={s.id} value={s.id}>
                        {s.name}
                      </option>
                    ))}
                  </select>

                  <select
                    className="form-input admin-filter-select"
                    aria-label="Lọc trạng thái bác sĩ"
                    value={doctorStatusFilter}
                    onChange={(e) => setDoctorStatusFilter(e.target.value as DoctorStatus | 'ALL')}
                  >
                    <option value="ALL">Mọi trạng thái</option>
                    <option value="ACTIVE">Đang nhận lịch</option>
                    <option value="ON_LEAVE">Đang nghỉ phép</option>
                    <option value="INACTIVE">Ngừng hoạt động</option>
                  </select>
                </div>

                <button
                  type="button"
                  className="btn btn-primary"
                  onClick={openCreateDoctorModal}
                >
                  <Plus size={16} aria-hidden="true" />
                  <span>Thêm hồ sơ bác sĩ</span>
                </button>
              </div>

              {filteredDoctors.length === 0 ? (
                <div className="empty-state-box">
                  <h3>Không tìm thấy hồ sơ bác sĩ</h3>
                  <p>Hãy điều chỉnh bộ lọc hoặc gắn hồ sơ chuyên môn cho tài khoản Bác sĩ mới.</p>
                </div>
              ) : (
                <div className="table-responsive">
                  <table className="admin-data-table">
                    <thead>
                      <tr>
                        <th>Học vị & Bác sĩ</th>
                        <th>Chuyên khoa & Phòng</th>
                        <th>Số CCHN & Kinh nghiệm</th>
                        <th>Phí khám</th>
                        <th>Trạng thái</th>
                        <th>Thao tác</th>
                      </tr>
                    </thead>
                    <tbody>
                      {filteredDoctors.map((doc) => (
                        <tr key={doc.id} data-testid={`admin-doctor-row-${doc.id}`}>
                          <td>
                            <div className="admin-cell-primary">
                              <strong>
                                {doc.title} {doc.fullName}
                              </strong>
                            </div>
                            <div className="admin-cell-sub">{doc.userEmail}</div>
                          </td>
                          <td>
                            <div className="admin-cell-primary">{doc.specialtyName}</div>
                            <div className="admin-cell-sub">Phòng {doc.roomNumber || 'Chưa xếp'}</div>
                          </td>
                          <td>
                            <code className="admin-code-chip">{doc.licenseNumber}</code>
                            <div className="admin-cell-sub">{doc.yearsOfExperience} năm kinh nghiệm</div>
                          </td>
                          <td>
                            <strong>{formatCurrencyVND(doc.consultationFee)}</strong>
                          </td>
                          <td>
                            <span
                              className={`admin-status-pill ${
                                doc.status === 'ACTIVE'
                                  ? 'is-active'
                                  : doc.status === 'ON_LEAVE'
                                    ? 'is-warning'
                                    : 'is-inactive'
                              }`}
                            >
                              {DOCTOR_STATUS_LABELS[doc.status]}
                            </span>
                          </td>
                          <td>
                            <div className="admin-row-actions">
                              <button
                                type="button"
                                className="btn btn-secondary btn-sm"
                                disabled={submitting}
                                onClick={() => openEditDoctorModal(doc)}
                              >
                                <Edit3 size={14} aria-hidden="true" />
                                <span>Sửa hồ sơ</span>
                              </button>
                              <button
                                type="button"
                                className={`btn btn-sm ${
                                  doc.status === 'ACTIVE' ? 'btn-danger-outline' : 'btn-primary'
                                }`}
                                disabled={submitting}
                                onClick={() => void handleToggleDoctorStatus(doc)}
                              >
                                <span>
                                  {doc.status === 'ACTIVE' ? 'Ngừng nhận lịch' : 'Mở nhận lịch'}
                                </span>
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

          {/* =====================================================
              TAB 4: CA LÀM VIỆC & SINH KHUNG GIỜ SLOT (FR-SCH-01)
             ===================================================== */}
          {activeTab === 'SCHEDULES' && (
            <section className="card admin-section-card" aria-label="Quản lý ca làm việc và khung giờ khám">
              <div className="admin-toolbar">
                <div className="admin-filter-group">
                  <select
                    className="form-input admin-filter-select"
                    aria-label="Lọc ca theo bác sĩ"
                    value={scheduleDoctorFilter}
                    onChange={(e) => setScheduleDoctorFilter(Number(e.target.value))}
                  >
                    <option value={0}>Tất cả bác sĩ</option>
                    {doctors.map((d) => (
                      <option key={d.id} value={d.id}>
                        {d.title} {d.fullName} ({d.specialtyName})
                      </option>
                    ))}
                  </select>

                  <input
                    type="date"
                    className="form-input admin-filter-date"
                    aria-label="Lọc theo ngày làm việc"
                    value={scheduleDateFilter}
                    onChange={(e) => setScheduleDateFilter(e.target.value)}
                  />

                  {scheduleDateFilter && (
                    <button
                      type="button"
                      className="btn btn-secondary btn-sm"
                      onClick={() => setScheduleDateFilter('')}
                    >
                      Tất cả ngày
                    </button>
                  )}
                </div>

                <button
                  type="button"
                  className="btn btn-primary"
                  onClick={openCreateScheduleModal}
                >
                  <Plus size={16} aria-hidden="true" />
                  <span>Tạo ca làm việc</span>
                </button>
              </div>

              <div className="admin-slot-legend" aria-label="Chú giải màu trạng thái khung giờ">
                <span className="admin-legend-item is-available">
                  AVAILABLE — Còn chỗ trống (có thể khóa thủ công)
                </span>
                <span className="admin-legend-item is-full">
                  FULL — Đã có người đặt (không khóa thủ công)
                </span>
                <span className="admin-legend-item is-blocked">
                  BLOCKED — Đã khóa (nghỉ phép hoặc Admin khóa)
                </span>
              </div>

              {filteredSchedules.length === 0 ? (
                <div className="empty-state-box">
                  <h3>Chưa có ca làm việc nào trong bộ lọc</h3>
                  <p>Nhấn &ldquo;Tạo ca làm việc&rdquo; để hệ thống tự động sinh lưới khung giờ khám.</p>
                </div>
              ) : (
                <div className="admin-schedules-stack">
                  {filteredSchedules.map((sch) => (
                    <article
                      key={sch.id}
                      className="admin-schedule-card"
                      data-testid={`admin-schedule-card-${sch.id}`}
                    >
                      <div className="admin-schedule-head">
                        <div>
                          <h3>
                            {sch.doctorName} — <span>{sch.specialtyName}</span>
                          </h3>
                          <p className="admin-schedule-meta">
                            Ngày <strong>{formatDateVN(sch.workDate)}</strong> • Ca{' '}
                            <strong>
                              {sch.startTime.slice(0, 5)} – {sch.endTime.slice(0, 5)}
                            </strong>{' '}
                            • Phòng {sch.roomNumber} • {sch.slotDurationMinutes} phút/slot • Tối đa{' '}
                            {sch.maxPatientsPerSlot} BN/slot
                          </p>
                        </div>
                        <div className="admin-schedule-stats">
                          <span className="admin-stat-chip">Tổng {sch.generatedSlotCount} slot</span>
                          <span className="admin-stat-chip is-green">
                            Trống {sch.availableSlotCount}
                          </span>
                          <span className="admin-stat-chip is-gray">
                            Đã đặt {sch.bookedSlotCount}
                          </span>
                          <span className="admin-stat-chip is-red">
                            Đã khóa {sch.blockedSlotCount}
                          </span>
                        </div>
                      </div>

                      <div className="admin-slot-grid">
                        {sch.slots.map((slot) => {
                          const hasBooking = slot.bookedCount > 0;
                          return (
                            <div
                              key={slot.id}
                              data-testid={`admin-slot-chip-${slot.id}`}
                              className={`admin-slot-tile status-${slot.status.toLowerCase()}`}
                            >
                              <div className="admin-slot-time">
                                {slot.startTime.slice(0, 5)} – {slot.endTime.slice(0, 5)}
                              </div>
                              <div className="admin-slot-cap">
                                {slot.bookedCount}/{slot.maxPatients} chỗ • {slot.status}
                              </div>
                              {hasBooking ? (
                                <button
                                  type="button"
                                  className="admin-slot-action-btn"
                                  disabled
                                  title="Không thể khóa thủ công khung giờ đã có bệnh nhân đặt (FR-SCH-01 A1)"
                                >
                                  Đã có lịch
                                </button>
                              ) : slot.status === 'AVAILABLE' ? (
                                <button
                                  type="button"
                                  className="admin-slot-action-btn"
                                  disabled={submitting}
                                  onClick={() =>
                                    void handleToggleSlotBlock(sch.id, slot.id, true)
                                  }
                                >
                                  Khóa slot
                                </button>
                              ) : (
                                <button
                                  type="button"
                                  className="admin-slot-action-btn"
                                  disabled={submitting}
                                  onClick={() =>
                                    void handleToggleSlotBlock(sch.id, slot.id, false)
                                  }
                                >
                                  Mở khóa
                                </button>
                              )}
                            </div>
                          );
                        })}
                      </div>
                    </article>
                  ))}
                </div>
              )}
            </section>
          )}

          {/* =====================================================
              TAB 5: DUYỆT LỊCH NGHỈ BÁC SĨ (FR-SCH-02, BR-13)
             ===================================================== */}
          {activeTab === 'LEAVES' && (
            <section className="card admin-section-card" aria-label="Quản lý và phê duyệt lịch nghỉ bác sĩ">
              <div className="admin-toolbar">
                <div className="admin-filter-group">
                  <select
                    className="form-input admin-filter-select"
                    aria-label="Lọc trạng thái lịch nghỉ"
                    value={leaveStatusFilter}
                    onChange={(e) => setLeaveStatusFilter(e.target.value as LeaveStatus | 'ALL')}
                  >
                    <option value="ALL">Mọi trạng thái duyệt</option>
                    <option value="PENDING">Chờ duyệt (PENDING)</option>
                    <option value="APPROVED">Đã duyệt & Khóa slot</option>
                    <option value="REJECTED">Đã từ chối</option>
                  </select>

                  <select
                    className="form-input admin-filter-select"
                    aria-label="Lọc lịch nghỉ theo bác sĩ"
                    value={leaveDoctorFilter}
                    onChange={(e) => setLeaveDoctorFilter(Number(e.target.value))}
                  >
                    <option value={0}>Tất cả bác sĩ</option>
                    {doctors.map((d) => (
                      <option key={d.id} value={d.id}>
                        {d.title} {d.fullName}
                      </option>
                    ))}
                  </select>
                </div>

                <button type="button" className="btn btn-primary" onClick={openCreateLeaveModal}>
                  <CalendarOff size={16} aria-hidden="true" />
                  <span>Nhập lịch nghỉ / Nghỉ đột xuất</span>
                </button>
              </div>

              {filteredLeaves.length === 0 ? (
                <div className="empty-state-box">
                  <h3>Không có yêu cầu nghỉ phép nào</h3>
                  <p>Danh sách lịch nghỉ phép và nghỉ đột xuất của bác sĩ hiện đang trống.</p>
                </div>
              ) : (
                <div className="table-responsive">
                  <table className="admin-data-table">
                    <thead>
                      <tr>
                        <th>Bác sĩ & Chuyên khoa</th>
                        <th>Hình thức & Thời gian nghỉ</th>
                        <th>Lý do nghỉ</th>
                        <th>Ảnh hưởng lịch hẹn (BR-13)</th>
                        <th>Trạng thái</th>
                        <th>Thao tác</th>
                      </tr>
                    </thead>
                    <tbody>
                      {filteredLeaves.map((lv) => (
                        <tr key={lv.id} data-testid={`admin-leave-row-${lv.id}`}>
                          <td>
                            <div className="admin-cell-primary">
                              <strong>{lv.doctorName}</strong>
                            </div>
                            <div className="admin-cell-sub">{lv.specialtyName}</div>
                          </td>
                          <td>
                            <span
                              className={`admin-leave-type-badge ${
                                lv.leaveType === 'EMERGENCY' ? 'is-emergency' : 'is-planned'
                              }`}
                            >
                              {LEAVE_TYPE_LABELS[lv.leaveType]}
                            </span>
                            <div className="admin-cell-sub">
                              {formatDateTimeVN(lv.startDateTime)} → {formatDateTimeVN(lv.endDateTime)}
                            </div>
                          </td>
                          <td className="admin-desc-col">{lv.reason}</td>
                          <td>
                            {lv.affectedAppointmentCount > 0 ? (
                              <span className="admin-warn-chip">
                                <AlertTriangle size={13} aria-hidden="true" />
                                {lv.affectedAppointmentCount} lịch hẹn bị ảnh hưởng
                              </span>
                            ) : (
                              <span className="admin-muted-note">Không ảnh hưởng lịch hẹn</span>
                            )}
                          </td>
                          <td>
                            <span
                              className={`admin-status-pill ${
                                lv.status === 'APPROVED'
                                  ? 'is-active'
                                  : lv.status === 'PENDING'
                                    ? 'is-warning'
                                    : 'is-inactive'
                              }`}
                            >
                              {LEAVE_STATUS_LABELS[lv.status]}
                            </span>
                          </td>
                          <td>
                            {lv.status === 'PENDING' && isAdmin ? (
                              <div className="admin-row-actions">
                                <button
                                  type="button"
                                  className="btn btn-primary btn-sm"
                                  disabled={submitting}
                                  onClick={() => setConfirmApproveLeave(lv)}
                                >
                                  <CheckCircle2 size={14} aria-hidden="true" />
                                  <span>Duyệt nghỉ</span>
                                </button>
                                <button
                                  type="button"
                                  className="btn btn-danger-outline btn-sm"
                                  disabled={submitting}
                                  onClick={() => void handleRejectLeave(lv)}
                                >
                                  <XCircle size={14} aria-hidden="true" />
                                  <span>Từ chối</span>
                                </button>
                              </div>
                            ) : lv.status === 'PENDING' ? (
                              <span className="admin-muted-note">Chờ Quản trị viên duyệt</span>
                            ) : (
                              <span className="admin-muted-note">
                                {lv.approvedByName ? `Xử lý bởi ${lv.approvedByName}` : 'Đã xử lý'}
                              </span>
                            )}
                          </td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              )}
            </section>
          )}
        </>
      )}

      {/* =========================================================
          MODAL 1: TẠO TÀI KHOẢN NHÂN SỰ (FR-AUTH-04)
         ========================================================= */}
      {createUserOpen && (
        <div className="modal-backdrop">
          <div
            className="modal-card"
            role="dialog"
            aria-modal="true"
            aria-label="Tạo tài khoản nhân sự mới"
          >
            <div className="modal-header">
              <h2>Tạo tài khoản nhân sự mới</h2>
              <button
                type="button"
                className="btn btn-secondary btn-sm"
                aria-label="Đóng hộp thoại"
                onClick={() => setCreateUserOpen(false)}
              >
                <X size={16} />
              </button>
            </div>

            {staffModalError && (
              <AlertBanner variant="error" title="Không thể tạo tài khoản">
                {staffModalError}
              </AlertBanner>
            )}

            <form onSubmit={(e) => void handleCreateStaffSubmit(e)} noValidate className="form-stack">
              <div className="form-group">
                <label className="form-label" htmlFor="staff-fullname">
                  Họ và tên nhân sự *
                </label>
                <input
                  id="staff-fullname"
                  type="text"
                  className="form-input"
                  placeholder="Ví dụ: ThS.BS Hoàng Minh Đức"
                  value={staffForm.fullName}
                  onChange={(e) => setStaffForm((prev) => ({ ...prev, fullName: e.target.value }))}
                />
                {staffFieldErrors.fullName && (
                  <p className="field-error">{staffFieldErrors.fullName}</p>
                )}
              </div>

              <div className="form-group">
                <label className="form-label" htmlFor="staff-email">
                  Email đăng nhập *
                </label>
                <input
                  id="staff-email"
                  type="email"
                  className="form-input"
                  placeholder="nhanvien@clinic.local"
                  value={staffForm.email}
                  onChange={(e) => setStaffForm((prev) => ({ ...prev, email: e.target.value }))}
                />
                {staffFieldErrors.email && <p className="field-error">{staffFieldErrors.email}</p>}
              </div>

              <div className="admin-two-col-grid">
                <div className="form-group">
                  <label className="form-label" htmlFor="staff-phone">
                    Số điện thoại *
                  </label>
                  <input
                    id="staff-phone"
                    type="tel"
                    className="form-input"
                    placeholder="0912345678"
                    value={staffForm.phone}
                    onChange={(e) => setStaffForm((prev) => ({ ...prev, phone: e.target.value }))}
                  />
                  {staffFieldErrors.phone && (
                    <p className="field-error">{staffFieldErrors.phone}</p>
                  )}
                </div>

                <div className="form-group">
                  <label className="form-label" htmlFor="staff-role">
                    Vai trò nhân sự *
                  </label>
                  <select
                    id="staff-role"
                    className="form-input"
                    value={staffForm.role}
                    onChange={(e) =>
                      setStaffForm((prev) => ({ ...prev, role: e.target.value as StaffRole }))
                    }
                  >
                    <option value="DOCTOR">Bác sĩ (DOCTOR)</option>
                    <option value="RECEPTIONIST">Lễ tân (RECEPTIONIST)</option>
                    <option value="ADMIN">Quản trị viên (ADMIN)</option>
                  </select>
                  {staffFieldErrors.role && <p className="field-error">{staffFieldErrors.role}</p>}
                </div>
              </div>

              <div className="form-group">
                <label className="form-label" htmlFor="staff-password">
                  Mật khẩu khởi tạo (để trống để tự sinh & gửi email)
                </label>
                <input
                  id="staff-password"
                  type="password"
                  className="form-input"
                  placeholder="Tùy chọn — chuẩn BR-02 từ 8–64 ký tự"
                  value={staffForm.password ?? ''}
                  onChange={(e) => setStaffForm((prev) => ({ ...prev, password: e.target.value }))}
                />
                {staffFieldErrors.password && (
                  <p className="field-error">{staffFieldErrors.password}</p>
                )}
              </div>

              <div className="modal-actions">
                <button
                  type="button"
                  className="btn btn-secondary"
                  onClick={() => setCreateUserOpen(false)}
                  disabled={submitting}
                >
                  Hủy
                </button>
                <button type="submit" className="btn btn-primary" disabled={submitting}>
                  {submitting ? 'Đang tạo...' : 'Tạo tài khoản'}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {/* =========================================================
          MODAL 1B: XÁC NHẬN KHÓA TÀI KHOẢN (FR-AUTH-04)
         ========================================================= */}
      {confirmLockUser && (
        <div className="modal-backdrop">
          <div
            className="modal-card"
            role="dialog"
            aria-modal="true"
            aria-label="Xác nhận khóa tài khoản"
          >
            <div className="modal-header">
              <h2>Xác nhận khóa tài khoản</h2>
              <button
                type="button"
                className="btn btn-secondary btn-sm"
                aria-label="Đóng hộp thoại"
                onClick={() => setConfirmLockUser(null)}
              >
                <X size={16} />
              </button>
            </div>
            <p className="admin-confirm-text">
              Bạn có chắc chắn muốn chuyển tài khoản{' '}
              <strong>{confirmLockUser.fullName}</strong> ({confirmLockUser.email}) sang trạng thái{' '}
              <strong>INACTIVE</strong>? Toàn bộ Refresh Token đang hoạt động của tài khoản này sẽ bị
              thu hồi ngay lập tức.
            </p>
            <div className="modal-actions">
              <button
                type="button"
                className="btn btn-secondary"
                onClick={() => setConfirmLockUser(null)}
                disabled={submitting}
              >
                Giữ nguyên
              </button>
              <button
                type="button"
                className="btn btn-danger"
                disabled={submitting}
                onClick={() => void handleUpdateUserStatus(confirmLockUser, 'INACTIVE')}
              >
                {submitting ? 'Đang xử lý...' : 'Xác nhận khóa'}
              </button>
            </div>
          </div>
        </div>
      )}

      {/* =========================================================
          MODAL 1C: ĐỔI VAI TRÒ NHÂN SỰ (FR-AUTH-04)
         ========================================================= */}
      {editingRoleUser && (
        <div className="modal-backdrop">
          <div
            className="modal-card"
            role="dialog"
            aria-modal="true"
            aria-label="Cập nhật vai trò nhân sự"
          >
            <div className="modal-header">
              <h2>Cập nhật vai trò nhân sự</h2>
              <button
                type="button"
                className="btn btn-secondary btn-sm"
                aria-label="Đóng hộp thoại"
                onClick={() => setEditingRoleUser(null)}
              >
                <X size={16} />
              </button>
            </div>
            <form onSubmit={(e) => void handleConfirmUpdateRole(e)} className="form-stack">
              <p className="admin-confirm-text">
                Tài khoản: <strong>{editingRoleUser.fullName}</strong> ({editingRoleUser.email})
              </p>
              <div className="form-group">
                <label className="form-label" htmlFor="edit-user-role">
                  Vai trò mới *
                </label>
                <select
                  id="edit-user-role"
                  className="form-input"
                  value={nextRoleValue}
                  onChange={(e) => setNextRoleValue(e.target.value as StaffRole)}
                >
                  <option value="DOCTOR">Bác sĩ (DOCTOR)</option>
                  <option value="RECEPTIONIST">Lễ tân (RECEPTIONIST)</option>
                  <option value="ADMIN">Quản trị viên (ADMIN)</option>
                </select>
              </div>
              <div className="modal-actions">
                <button
                  type="button"
                  className="btn btn-secondary"
                  onClick={() => setEditingRoleUser(null)}
                  disabled={submitting}
                >
                  Hủy
                </button>
                <button type="submit" className="btn btn-primary" disabled={submitting}>
                  Lưu vai trò
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {/* =========================================================
          MODAL 2: THÊM / SỬA CHUYÊN KHOA (FR-DOC-01)
         ========================================================= */}
      {specialtyModalOpen && (
        <div className="modal-backdrop">
          <div
            className="modal-card"
            role="dialog"
            aria-modal="true"
            aria-label={editingSpecialty ? 'Chỉnh sửa chuyên khoa' : 'Thêm chuyên khoa mới'}
          >
            <div className="modal-header">
              <h2>{editingSpecialty ? 'Chỉnh sửa chuyên khoa' : 'Thêm chuyên khoa mới'}</h2>
              <button
                type="button"
                className="btn btn-secondary btn-sm"
                aria-label="Đóng hộp thoại"
                onClick={() => setSpecialtyModalOpen(false)}
              >
                <X size={16} />
              </button>
            </div>

            {specialtyModalError && (
              <AlertBanner variant="error" title="Không thể lưu chuyên khoa">
                {specialtyModalError}
              </AlertBanner>
            )}

            <form
              onSubmit={(e) => void handleSaveSpecialtySubmit(e)}
              noValidate
              className="form-stack"
            >
              <div className="form-group">
                <label className="form-label" htmlFor="spec-code">
                  Mã chuyên khoa (IN HOA) *
                </label>
                <input
                  id="spec-code"
                  type="text"
                  className="form-input"
                  placeholder="Ví dụ: NEUROLOGY"
                  value={specialtyForm.code}
                  onChange={(e) =>
                    setSpecialtyForm((prev) => ({ ...prev, code: e.target.value.toUpperCase() }))
                  }
                />
                {specialtyFieldErrors.code && (
                  <p className="field-error">{specialtyFieldErrors.code}</p>
                )}
              </div>

              <div className="form-group">
                <label className="form-label" htmlFor="spec-name">
                  Tên chuyên khoa *
                </label>
                <input
                  id="spec-name"
                  type="text"
                  className="form-input"
                  placeholder="Ví dụ: Nội Thần kinh"
                  value={specialtyForm.name}
                  onChange={(e) => setSpecialtyForm((prev) => ({ ...prev, name: e.target.value }))}
                />
                {specialtyFieldErrors.name && (
                  <p className="field-error">{specialtyFieldErrors.name}</p>
                )}
              </div>

              <div className="form-group">
                <label className="form-label" htmlFor="spec-description">
                  Mô tả phạm vi khám (Ngữ cảnh tham chiếu cho AI 1) *
                </label>
                <textarea
                  id="spec-description"
                  rows={3}
                  className="form-input"
                  placeholder="Mô tả triệu chứng và bệnh lý chuyên khoa tiếp nhận (10–1000 ký tự)..."
                  value={specialtyForm.description}
                  onChange={(e) =>
                    setSpecialtyForm((prev) => ({ ...prev, description: e.target.value }))
                  }
                />
                {specialtyFieldErrors.description && (
                  <p className="field-error">{specialtyFieldErrors.description}</p>
                )}
              </div>

              <div className="modal-actions">
                <button
                  type="button"
                  className="btn btn-secondary"
                  onClick={() => setSpecialtyModalOpen(false)}
                  disabled={submitting}
                >
                  Hủy
                </button>
                <button type="submit" className="btn btn-primary" disabled={submitting}>
                  {submitting ? 'Đang lưu...' : 'Lưu chuyên khoa'}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {/* =========================================================
          MODAL 3: THÊM / SỬA HỒ SƠ BÁC SĨ (FR-DOC-02, BR-06)
         ========================================================= */}
      {doctorModalOpen && (
        <div className="modal-backdrop">
          <div
            className="modal-card modal-card-lg"
            role="dialog"
            aria-modal="true"
            aria-label={editingDoctor ? 'Cập nhật hồ sơ Bác sĩ' : 'Thêm hồ sơ Bác sĩ'}
          >
            <div className="modal-header">
              <h2>{editingDoctor ? 'Cập nhật hồ sơ Bác sĩ' : 'Thêm hồ sơ Bác sĩ'}</h2>
              <button
                type="button"
                className="btn btn-secondary btn-sm"
                aria-label="Đóng hộp thoại"
                onClick={() => setDoctorModalOpen(false)}
              >
                <X size={16} />
              </button>
            </div>

            {doctorModalError && (
              <AlertBanner variant="error" title="Không thể lưu hồ sơ bác sĩ">
                {doctorModalError}
              </AlertBanner>
            )}

            <form onSubmit={(e) => void handleSaveDoctorSubmit(e)} noValidate className="form-stack">
              <div className="admin-two-col-grid">
                <div className="form-group">
                  <label className="form-label" htmlFor="doc-user">
                    Tài khoản Bác sĩ *
                  </label>
                  <select
                    id="doc-user"
                    className="form-input"
                    disabled={Boolean(editingDoctor)}
                    value={doctorForm.userId}
                    onChange={(e) =>
                      setDoctorForm((prev) => ({ ...prev, userId: Number(e.target.value) }))
                    }
                  >
                    <option value={0}>-- Chọn tài khoản DOCTOR --</option>
                    {unlinkedDoctorUsers.map((u) => (
                      <option key={u.id} value={u.id}>
                        {u.fullName} ({u.email})
                      </option>
                    ))}
                  </select>
                  {doctorFieldErrors.userId && (
                    <p className="field-error">{doctorFieldErrors.userId}</p>
                  )}
                </div>

                <div className="form-group">
                  <label className="form-label" htmlFor="doc-specialty">
                    Chuyên khoa hoạt động *
                  </label>
                  <select
                    id="doc-specialty"
                    className="form-input"
                    value={doctorForm.specialtyId}
                    onChange={(e) =>
                      setDoctorForm((prev) => ({ ...prev, specialtyId: Number(e.target.value) }))
                    }
                  >
                    <option value={0}>-- Chọn chuyên khoa ACTIVE --</option>
                    {activeSpecialties.map((s) => (
                      <option key={s.id} value={s.id}>
                        {s.name}
                      </option>
                    ))}
                  </select>
                  {doctorFieldErrors.specialtyId && (
                    <p className="field-error">{doctorFieldErrors.specialtyId}</p>
                  )}
                </div>
              </div>

              <div className="admin-two-col-grid">
                <div className="form-group">
                  <label className="form-label" htmlFor="doc-title">
                    Học vị / Chức danh *
                  </label>
                  <input
                    id="doc-title"
                    type="text"
                    className="form-input"
                    placeholder="Ví dụ: BS.CKI, ThS.BS, TS.BS"
                    value={doctorForm.title}
                    onChange={(e) => setDoctorForm((prev) => ({ ...prev, title: e.target.value }))}
                  />
                  {doctorFieldErrors.title && (
                    <p className="field-error">{doctorFieldErrors.title}</p>
                  )}
                </div>

                <div className="form-group">
                  <label className="form-label" htmlFor="doc-license">
                    Số chứng chỉ hành nghề *
                  </label>
                  <input
                    id="doc-license"
                    type="text"
                    className="form-input"
                    placeholder="Ví dụ: CCHN-HN-12345"
                    value={doctorForm.licenseNumber}
                    onChange={(e) =>
                      setDoctorForm((prev) => ({ ...prev, licenseNumber: e.target.value }))
                    }
                  />
                  {doctorFieldErrors.licenseNumber && (
                    <p className="field-error">{doctorFieldErrors.licenseNumber}</p>
                  )}
                </div>
              </div>

              <div className="admin-three-col-grid">
                <div className="form-group">
                  <label className="form-label" htmlFor="doc-exp">
                    Số năm kinh nghiệm *
                  </label>
                  <input
                    id="doc-exp"
                    type="number"
                    min={0}
                    max={60}
                    className="form-input"
                    value={doctorForm.yearsOfExperience}
                    onChange={(e) =>
                      setDoctorForm((prev) => ({
                        ...prev,
                        yearsOfExperience: Number(e.target.value),
                      }))
                    }
                  />
                  {doctorFieldErrors.yearsOfExperience && (
                    <p className="field-error">{doctorFieldErrors.yearsOfExperience}</p>
                  )}
                </div>

                <div className="form-group">
                  <label className="form-label" htmlFor="doc-fee">
                    Phí khám tham khảo (VNĐ) *
                  </label>
                  <input
                    id="doc-fee"
                    type="number"
                    min={0}
                    step={10000}
                    className="form-input"
                    value={doctorForm.consultationFee}
                    onChange={(e) =>
                      setDoctorForm((prev) => ({
                        ...prev,
                        consultationFee: Number(e.target.value),
                      }))
                    }
                  />
                  {doctorFieldErrors.consultationFee && (
                    <p className="field-error">{doctorFieldErrors.consultationFee}</p>
                  )}
                </div>

                <div className="form-group">
                  <label className="form-label" htmlFor="doc-room">
                    Phòng khám số
                  </label>
                  <input
                    id="doc-room"
                    type="text"
                    className="form-input"
                    placeholder="Ví dụ: P.205"
                    value={doctorForm.roomNumber ?? ''}
                    onChange={(e) =>
                      setDoctorForm((prev) => ({ ...prev, roomNumber: e.target.value }))
                    }
                  />
                  {doctorFieldErrors.roomNumber && (
                    <p className="field-error">{doctorFieldErrors.roomNumber}</p>
                  )}
                </div>
              </div>

              <div className="form-group">
                <label className="form-label" htmlFor="doc-bio">
                  Tiểu sử / Giới thiệu chuyên môn
                </label>
                <textarea
                  id="doc-bio"
                  rows={3}
                  className="form-input"
                  placeholder="Kinh nghiệm công tác, thế mạnh điều trị..."
                  value={doctorForm.bio ?? ''}
                  onChange={(e) => setDoctorForm((prev) => ({ ...prev, bio: e.target.value }))}
                />
                {doctorFieldErrors.bio && <p className="field-error">{doctorFieldErrors.bio}</p>}
              </div>

              <div className="modal-actions">
                <button
                  type="button"
                  className="btn btn-secondary"
                  onClick={() => setDoctorModalOpen(false)}
                  disabled={submitting}
                >
                  Hủy
                </button>
                <button type="submit" className="btn btn-primary" disabled={submitting}>
                  {submitting ? 'Đang lưu...' : 'Lưu hồ sơ bác sĩ'}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {/* =========================================================
          MODAL 4: THIẾT LẬP CA LÀM VIỆC & SINH SLOT (FR-SCH-01)
         ========================================================= */}
      {scheduleModalOpen && (
        <div className="modal-backdrop">
          <div
            className="modal-card modal-card-lg"
            role="dialog"
            aria-modal="true"
            aria-label="Thiết lập ca làm việc & Sinh khung giờ"
          >
            <div className="modal-header">
              <h2>Thiết lập ca làm việc & Sinh khung giờ</h2>
              <button
                type="button"
                className="btn btn-secondary btn-sm"
                aria-label="Đóng hộp thoại"
                onClick={() => setScheduleModalOpen(false)}
              >
                <X size={16} />
              </button>
            </div>

            {scheduleModalError && (
              <AlertBanner variant="error" title="Không thể tạo ca làm việc">
                {scheduleModalError}
              </AlertBanner>
            )}

            <form
              onSubmit={(e) => void handleCreateScheduleSubmit(e)}
              noValidate
              className="form-stack"
            >
              <div className="admin-two-col-grid">
                <div className="form-group">
                  <label className="form-label" htmlFor="sch-doctor">
                    Bác sĩ phụ trách *
                  </label>
                  <select
                    id="sch-doctor"
                    className="form-input"
                    value={scheduleForm.doctorId}
                    onChange={(e) =>
                      setScheduleForm((prev) => ({ ...prev, doctorId: Number(e.target.value) }))
                    }
                  >
                    <option value={0}>-- Chọn bác sĩ ACTIVE --</option>
                    {activeDoctors.map((d) => (
                      <option key={d.id} value={d.id}>
                        {d.title} {d.fullName} ({d.specialtyName})
                      </option>
                    ))}
                  </select>
                  {scheduleFieldErrors.doctorId && (
                    <p className="field-error">{scheduleFieldErrors.doctorId}</p>
                  )}
                </div>

                <div className="form-group">
                  <label className="form-label" htmlFor="sch-mode">
                    Chế độ tạo lịch
                  </label>
                  <select
                    id="sch-mode"
                    className="form-input"
                    value={scheduleForm.mode ?? 'SINGLE'}
                    onChange={(e) =>
                      setScheduleForm((prev) => ({
                        ...prev,
                        mode: e.target.value as 'SINGLE' | 'RANGE',
                      }))
                    }
                  >
                    <option value="SINGLE">Theo một ngày cụ thể</option>
                    <option value="RANGE">Lặp theo khoảng ngày & các thứ trong tuần</option>
                  </select>
                </div>
              </div>

              {scheduleForm.mode === 'RANGE' ? (
                <>
                  <div className="admin-two-col-grid">
                    <div className="form-group">
                      <label className="form-label" htmlFor="sch-from-date">
                        Từ ngày *
                      </label>
                      <input
                        id="sch-from-date"
                        type="date"
                        className="form-input"
                        value={scheduleForm.workDate}
                        onChange={(e) =>
                          setScheduleForm((prev) => ({ ...prev, workDate: e.target.value }))
                        }
                      />
                      {scheduleFieldErrors.workDate && (
                        <p className="field-error">{scheduleFieldErrors.workDate}</p>
                      )}
                    </div>

                    <div className="form-group">
                      <label className="form-label" htmlFor="sch-to-date">
                        Đến ngày *
                      </label>
                      <input
                        id="sch-to-date"
                        type="date"
                        className="form-input"
                        value={scheduleForm.toDate ?? ''}
                        onChange={(e) =>
                          setScheduleForm((prev) => ({ ...prev, toDate: e.target.value }))
                        }
                      />
                      {scheduleFieldErrors.toDate && (
                        <p className="field-error">{scheduleFieldErrors.toDate}</p>
                      )}
                    </div>
                  </div>

                  <div className="form-group">
                    <span className="form-label">Chọn các thứ lặp lại trong tuần *</span>
                    <div className="admin-weekday-row">
                      {WEEKDAY_OPTIONS.map((wd) => {
                        const checked = (scheduleForm.daysOfWeek ?? []).includes(wd.day);
                        return (
                          <button
                            key={wd.day}
                            type="button"
                            className={`admin-weekday-chip ${checked ? 'is-selected' : ''}`}
                            aria-pressed={checked}
                            onClick={() => toggleWeekdaySelection(wd.day)}
                          >
                            {wd.label}
                          </button>
                        );
                      })}
                    </div>
                    {scheduleFieldErrors.daysOfWeek && (
                      <p className="field-error">{scheduleFieldErrors.daysOfWeek}</p>
                    )}
                  </div>
                </>
              ) : (
                <div className="form-group">
                  <label className="form-label" htmlFor="sch-work-date">
                    Ngày làm việc *
                  </label>
                  <input
                    id="sch-work-date"
                    type="date"
                    className="form-input"
                    value={scheduleForm.workDate}
                    onChange={(e) =>
                      setScheduleForm((prev) => ({ ...prev, workDate: e.target.value }))
                    }
                  />
                  {scheduleFieldErrors.workDate && (
                    <p className="field-error">{scheduleFieldErrors.workDate}</p>
                  )}
                </div>
              )}

              <div className="admin-two-col-grid">
                <div className="form-group">
                  <label className="form-label" htmlFor="sch-start-time">
                    Giờ bắt đầu ca *
                  </label>
                  <input
                    id="sch-start-time"
                    type="time"
                    className="form-input"
                    value={scheduleForm.startTime}
                    onChange={(e) =>
                      setScheduleForm((prev) => ({ ...prev, startTime: e.target.value }))
                    }
                  />
                  {scheduleFieldErrors.startTime && (
                    <p className="field-error">{scheduleFieldErrors.startTime}</p>
                  )}
                </div>

                <div className="form-group">
                  <label className="form-label" htmlFor="sch-end-time">
                    Giờ kết thúc ca *
                  </label>
                  <input
                    id="sch-end-time"
                    type="time"
                    className="form-input"
                    value={scheduleForm.endTime}
                    onChange={(e) =>
                      setScheduleForm((prev) => ({ ...prev, endTime: e.target.value }))
                    }
                  />
                  {scheduleFieldErrors.endTime && (
                    <p className="field-error">{scheduleFieldErrors.endTime}</p>
                  )}
                </div>
              </div>

              <div className="admin-two-col-grid">
                <div className="form-group">
                  <label className="form-label" htmlFor="sch-duration">
                    Thời lượng mỗi khung giờ (phút) *
                  </label>
                  <select
                    id="sch-duration"
                    className="form-input"
                    value={scheduleForm.slotDurationMinutes}
                    onChange={(e) =>
                      setScheduleForm((prev) => ({
                        ...prev,
                        slotDurationMinutes: Number(e.target.value) as SlotDurationOption,
                      }))
                    }
                  >
                    <option value={15}>15 phút / slot</option>
                    <option value={20}>20 phút / slot</option>
                    <option value={30}>30 phút / slot (Mặc định)</option>
                    <option value={45}>45 phút / slot</option>
                    <option value={60}>60 phút / slot</option>
                  </select>
                  {scheduleFieldErrors.slotDurationMinutes && (
                    <p className="field-error">{scheduleFieldErrors.slotDurationMinutes}</p>
                  )}
                </div>

                <div className="form-group">
                  <label className="form-label" htmlFor="sch-max-patients">
                    Số bệnh nhân tối đa / slot (BR-07) *
                  </label>
                  <select
                    id="sch-max-patients"
                    className="form-input"
                    value={scheduleForm.maxPatientsPerSlot}
                    onChange={(e) =>
                      setScheduleForm((prev) => ({
                        ...prev,
                        maxPatientsPerSlot: Number(e.target.value),
                      }))
                    }
                  >
                    <option value={1}>1 bệnh nhân / slot (Khuyến nghị)</option>
                    <option value={2}>2 bệnh nhân / slot</option>
                    <option value={3}>3 bệnh nhân / slot</option>
                  </select>
                  {scheduleFieldErrors.maxPatientsPerSlot && (
                    <p className="field-error">{scheduleFieldErrors.maxPatientsPerSlot}</p>
                  )}
                </div>
              </div>

              <div className="modal-actions">
                <button
                  type="button"
                  className="btn btn-secondary"
                  onClick={() => setScheduleModalOpen(false)}
                  disabled={submitting}
                >
                  Hủy
                </button>
                <button type="submit" className="btn btn-primary" disabled={submitting}>
                  {submitting ? 'Đang sinh slot...' : 'Tạo ca & Sinh slot'}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {/* =========================================================
          MODAL 5A: XÁC NHẬN DUYỆT LỊCH NGHỈ & CẢNH BÁO BR-13
         ========================================================= */}
      {confirmApproveLeave && (
        <div className="modal-backdrop">
          <div
            className="modal-card"
            role="dialog"
            aria-modal="true"
            aria-label="Xác nhận duyệt lịch nghỉ Bác sĩ"
          >
            <div className="modal-header">
              <h2>Xác nhận duyệt lịch nghỉ Bác sĩ</h2>
              <button
                type="button"
                className="btn btn-secondary btn-sm"
                aria-label="Đóng hộp thoại"
                onClick={() => setConfirmApproveLeave(null)}
              >
                <X size={16} />
              </button>
            </div>

            <p className="admin-confirm-text">
              Phê duyệt yêu cầu nghỉ của <strong>{confirmApproveLeave.doctorName}</strong> (
              {confirmApproveLeave.specialtyName}) từ{' '}
              <strong>{formatDateTimeVN(confirmApproveLeave.startDateTime)}</strong> đến{' '}
              <strong>{formatDateTimeVN(confirmApproveLeave.endDateTime)}</strong>.
            </p>

            {confirmApproveLeave.affectedAppointmentCount > 0 ? (
              <div className="admin-leave-impact-box">
                <AlertTriangle size={18} aria-hidden="true" />
                <div>
                  <strong>
                    Cảnh báo BR-13: Có {confirmApproveLeave.affectedAppointmentCount} lịch hẹn
                    PENDING/CONFIRMED trùng thời gian nghỉ!
                  </strong>
                  <p>
                    Khi duyệt, hệ thống sẽ chuyển toàn bộ khung giờ liên quan sang{' '}
                    <code>BLOCKED</code>, gắn cờ cần đổi lịch và gửi thông báo Email & In-app ngay
                    cho Bệnh nhân và Lễ tân.
                  </p>
                  {confirmApproveLeave.affectedAppointmentCodes &&
                    confirmApproveLeave.affectedAppointmentCodes.length > 0 && (
                      <p className="admin-affected-codes">
                        Mã hẹn ảnh hưởng: {confirmApproveLeave.affectedAppointmentCodes.join(', ')}
                      </p>
                    )}
                </div>
              </div>
            ) : (
              <p className="admin-muted-note">
                Khoảng thời gian này chưa có lịch hẹn nào bị ảnh hưởng. Hệ thống sẽ khóa các khung
                giờ còn trống sang trạng thái BLOCKED.
              </p>
            )}

            <div className="modal-actions">
              <button
                type="button"
                className="btn btn-secondary"
                onClick={() => setConfirmApproveLeave(null)}
                disabled={submitting}
              >
                Quay lại
              </button>
              <button
                type="button"
                className="btn btn-primary"
                disabled={submitting}
                onClick={() => void handleApproveLeaveConfirm()}
              >
                {submitting ? 'Đang duyệt...' : 'Xác nhận duyệt & Khóa slot'}
              </button>
            </div>
          </div>
        </div>
      )}

      {/* =========================================================
          MODAL 5B: NHẬP TRỰC TIẾP LỊCH NGHỈ / NGHỈ ĐỘT XUẤT (FR-SCH-02)
         ========================================================= */}
      {leaveModalOpen && (
        <div className="modal-backdrop">
          <div
            className="modal-card"
            role="dialog"
            aria-modal="true"
            aria-label="Nhập lịch nghỉ Bác sĩ"
          >
            <div className="modal-header">
              <h2>Nhập lịch nghỉ Bác sĩ</h2>
              <button
                type="button"
                className="btn btn-secondary btn-sm"
                aria-label="Đóng hộp thoại"
                onClick={() => setLeaveModalOpen(false)}
              >
                <X size={16} />
              </button>
            </div>

            {leaveModalError && (
              <AlertBanner variant="error" title="Không thể áp dụng lịch nghỉ">
                {leaveModalError}
              </AlertBanner>
            )}

            <form onSubmit={(e) => void handleCreateLeaveSubmit(e)} noValidate className="form-stack">
              <div className="form-group">
                <label className="form-label" htmlFor="leave-doctor">
                  Bác sĩ áp dụng nghỉ *
                </label>
                <select
                  id="leave-doctor"
                  className="form-input"
                  value={leaveForm.doctorId}
                  onChange={(e) =>
                    setLeaveForm((prev) => ({ ...prev, doctorId: Number(e.target.value) }))
                  }
                >
                  <option value={0}>-- Chọn bác sĩ --</option>
                  {doctors.map((d) => (
                    <option key={d.id} value={d.id}>
                      {d.title} {d.fullName} ({d.specialtyName})
                    </option>
                  ))}
                </select>
                {leaveFieldErrors.doctorId && (
                  <p className="field-error">{leaveFieldErrors.doctorId}</p>
                )}
              </div>

              <div className="form-group">
                <label className="form-label" htmlFor="leave-type">
                  Hình thức nghỉ *
                </label>
                <select
                  id="leave-type"
                  className="form-input"
                  value={leaveForm.leaveType}
                  onChange={(e) =>
                    setLeaveForm((prev) => ({
                      ...prev,
                      leaveType: e.target.value as LeaveType,
                    }))
                  }
                >
                  <option value="EMERGENCY">
                    Nghỉ đột xuất (Áp dụng APPROVED, khóa slot & thông báo ngay)
                  </option>
                  <option value="PLANNED">Nghỉ có kế hoạch (Quản trị viên nhập & duyệt ngay)</option>
                </select>
              </div>

              <div className="admin-two-col-grid">
                <div className="form-group">
                  <label className="form-label" htmlFor="leave-start">
                    Thời gian bắt đầu nghỉ *
                  </label>
                  <input
                    id="leave-start"
                    type="datetime-local"
                    className="form-input"
                    value={leaveForm.startDateTime}
                    onChange={(e) =>
                      setLeaveForm((prev) => ({ ...prev, startDateTime: e.target.value }))
                    }
                  />
                  {leaveFieldErrors.startDateTime && (
                    <p className="field-error">{leaveFieldErrors.startDateTime}</p>
                  )}
                </div>

                <div className="form-group">
                  <label className="form-label" htmlFor="leave-end">
                    Thời gian kết thúc nghỉ *
                  </label>
                  <input
                    id="leave-end"
                    type="datetime-local"
                    className="form-input"
                    value={leaveForm.endDateTime}
                    onChange={(e) =>
                      setLeaveForm((prev) => ({ ...prev, endDateTime: e.target.value }))
                    }
                  />
                  {leaveFieldErrors.endDateTime && (
                    <p className="field-error">{leaveFieldErrors.endDateTime}</p>
                  )}
                </div>
              </div>

              <div className="form-group">
                <label className="form-label" htmlFor="leave-reason">
                  Lý do nghỉ *
                </label>
                <textarea
                  id="leave-reason"
                  rows={3}
                  className="form-input"
                  placeholder="Nhập lý do nghỉ đột xuất hoặc công tác chuyên môn (5–500 ký tự)..."
                  value={leaveForm.reason}
                  onChange={(e) => setLeaveForm((prev) => ({ ...prev, reason: e.target.value }))}
                />
                {leaveFieldErrors.reason && (
                  <p className="field-error">{leaveFieldErrors.reason}</p>
                )}
              </div>

              <div className="modal-actions">
                <button
                  type="button"
                  className="btn btn-secondary"
                  onClick={() => setLeaveModalOpen(false)}
                  disabled={submitting}
                >
                  Hủy
                </button>
                <button type="submit" className="btn btn-primary" disabled={submitting}>
                  {submitting
                    ? 'Đang áp dụng...'
                    : leaveForm.leaveType === 'EMERGENCY'
                      ? 'Áp dụng nghỉ đột xuất'
                      : 'Lưu & Áp dụng lịch nghỉ'}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}
    </div>
  );
}
