import { AxiosError, AxiosHeaders } from 'axios';
import type {
  AdminDoctorItem,
  AdminDoctorLeaveItem,
  AdminSpecialtyItem,
  AdminUserFilter,
  AdminUserItem,
  CreateAdminDoctorLeavePayload,
  CreateDoctorSchedulePayload,
  CreateDoctorScheduleResult,
  CreateStaffUserPayload,
  DoctorScheduleItem,
  SaveDoctorProfilePayload,
  SaveSpecialtyPayload,
  UpdateUserRolePayload,
  UpdateUserStatusPayload,
} from '../types/admin';
import type { TimeSlot } from '../types/clinic';
import { getClinicDateISO } from '../utils/dateTime';
import { parseTimeMinutes } from '../utils/validation';
import { FALLBACK_DOCTORS, FALLBACK_SPECIALTIES } from './fallbackClinicData';

function buildFallbackBusinessError(status: number, errorCode: string, message: string): AxiosError {
  return new AxiosError(message, 'ERR_BAD_REQUEST', undefined, undefined, {
    status,
    statusText: status === 409 ? 'Conflict' : 'Bad Request',
    headers: {},
    config: { headers: new AxiosHeaders() },
    data: {
      timestamp: `${getClinicDateISO(0)}T09:00:00+07:00`,
      status,
      errorCode,
      message,
      path: '/api/v1/admin',
      fieldErrors: [],
    },
  });
}

function pad2(num: number): string {
  return String(num).padStart(2, '0');
}

function formatMinutesToHHmm(totalMinutes: number): string {
  const hh = Math.floor(totalMinutes / 60);
  const mm = totalMinutes % 60;
  return `${pad2(hh)}:${pad2(mm)}`;
}

function buildInitialUsers(): AdminUserItem[] {
  return [
    {
      id: 99,
      fullName: 'Quản trị viên Hệ thống',
      email: 'admin@clinic.local',
      phone: '0911000099',
      role: 'ADMIN',
      status: 'ACTIVE',
      lockedUntil: null,
      lastLoginAt: `${getClinicDateISO(0)}T07:45:00+07:00`,
      createdAt: '2026-12-01T08:00:00+07:00',
    },
    {
      id: 3,
      fullName: 'BS.CKII Nguyễn Văn An',
      email: 'bs.nguyenvanan@clinic.local',
      phone: '0912000001',
      role: 'DOCTOR',
      status: 'ACTIVE',
      lockedUntil: null,
      lastLoginAt: `${getClinicDateISO(0)}T07:50:00+07:00`,
      createdAt: '2026-12-01T08:05:00+07:00',
    },
    {
      id: 4,
      fullName: 'ThS.BS Trần Thị Bình',
      email: 'bs.tranthibinh@clinic.local',
      phone: '0912000002',
      role: 'DOCTOR',
      status: 'ACTIVE',
      lockedUntil: null,
      lastLoginAt: `${getClinicDateISO(0)}T07:55:00+07:00`,
      createdAt: '2026-12-01T08:06:00+07:00',
    },
    {
      id: 5,
      fullName: 'BS.CKI Lê Minh Cường',
      email: 'bs.leminhcuong@clinic.local',
      phone: '0912000003',
      role: 'DOCTOR',
      status: 'ACTIVE',
      lockedUntil: null,
      lastLoginAt: `${getClinicDateISO(-1)}T16:40:00+07:00`,
      createdAt: '2026-12-01T08:07:00+07:00',
    },
    {
      id: 6,
      fullName: 'BS.CKI Phạm Thu Dung',
      email: 'bs.phamthudung@clinic.local',
      phone: '0912000004',
      role: 'DOCTOR',
      status: 'ACTIVE',
      lockedUntil: null,
      lastLoginAt: `${getClinicDateISO(-1)}T17:10:00+07:00`,
      createdAt: '2026-12-01T08:08:00+07:00',
    },
    {
      id: 7,
      fullName: 'BS Hoàng Gia Huy (Chưa gắn hồ sơ)',
      email: 'bs.hoanggiahuy@clinic.local',
      phone: '0912000007',
      role: 'DOCTOR',
      status: 'ACTIVE',
      lockedUntil: null,
      lastLoginAt: null,
      createdAt: '2026-12-12T09:00:00+07:00',
    },
    {
      id: 11,
      fullName: 'Lễ tân Nguyễn Mai Phương',
      email: 'reception@clinic.local',
      phone: '0912000011',
      role: 'RECEPTIONIST',
      status: 'ACTIVE',
      lockedUntil: null,
      lastLoginAt: `${getClinicDateISO(0)}T07:30:00+07:00`,
      createdAt: '2026-12-01T08:15:00+07:00',
    },
    {
      id: 21,
      fullName: 'Nguyễn Minh Khôi',
      email: 'patient1@clinic.local',
      phone: '0913000001',
      role: 'PATIENT',
      status: 'ACTIVE',
      lockedUntil: null,
      lastLoginAt: `${getClinicDateISO(-1)}T20:15:00+07:00`,
      createdAt: '2026-12-03T10:00:00+07:00',
    },
    {
      id: 22,
      fullName: 'Trần Ngọc Linh',
      email: 'patient2@clinic.local',
      phone: '0913000002',
      role: 'PATIENT',
      status: 'INACTIVE',
      lockedUntil: null,
      lastLoginAt: '2026-12-08T11:20:00+07:00',
      createdAt: '2026-12-04T14:30:00+07:00',
    },
  ];
}

function buildInitialSpecialties(): AdminSpecialtyItem[] {
  return FALLBACK_SPECIALTIES.map((spec) => ({
    ...spec,
    doctorCount: FALLBACK_DOCTORS.filter((d) => d.specialtyId === spec.id).length,
    upcomingAppointmentCount: spec.id === 1 ? 3 : spec.id === 2 ? 2 : 0,
  }));
}

function buildInitialDoctors(): AdminDoctorItem[] {
  const userIdsByDoctorId: Record<number, { userId: number; email: string; phone: string }> = {
    1: { userId: 3, email: 'bs.nguyenvanan@clinic.local', phone: '0912000001' },
    2: { userId: 4, email: 'bs.tranthibinh@clinic.local', phone: '0912000002' },
    3: { userId: 5, email: 'bs.leminhcuong@clinic.local', phone: '0912000003' },
    4: { userId: 6, email: 'bs.phamthudung@clinic.local', phone: '0912000004' },
  };

  return FALLBACK_DOCTORS.map((doc) => {
    const account = userIdsByDoctorId[doc.id] ?? {
      userId: 100 + doc.id,
      email: `doctor${doc.id}@clinic.local`,
      phone: '0912000099',
    };
    return {
      id: doc.id,
      userId: account.userId,
      userEmail: account.email,
      userPhone: account.phone,
      fullName: doc.fullName,
      title: doc.title,
      specialtyId: doc.specialtyId,
      specialtyCode: doc.specialtyCode,
      specialtyName: doc.specialtyName,
      licenseNumber: doc.licenseNumber,
      yearsOfExperience: doc.yearsOfExperience,
      consultationFee: doc.consultationFee,
      roomNumber: doc.roomNumber,
      bio: doc.bio,
      status: doc.status,
    };
  });
}

let nextSlotIdSeq = 9100;
let nextScheduleIdSeq = 400;
let nextUserIdSeq = 200;
let nextSpecialtyIdSeq = 50;
let nextDoctorIdSeq = 30;
let nextLeaveIdSeq = 800;

function generateSlotsForWindow(
  doctorId: number,
  workDate: string,
  startMin: number,
  endMin: number,
  slotDurationMinutes: number,
  maxPatientsPerSlot: number,
  preBookedFirstSlot = false,
): TimeSlot[] {
  const slots: TimeSlot[] = [];
  for (let cursor = startMin; cursor + slotDurationMinutes <= endMin; cursor += slotDurationMinutes) {
    const isBooked = preBookedFirstSlot && slots.length === 0;
    const bookedCount = isBooked ? maxPatientsPerSlot : 0;
    slots.push({
      id: nextSlotIdSeq++,
      doctorId,
      slotDate: workDate,
      startTime: formatMinutesToHHmm(cursor),
      endTime: formatMinutesToHHmm(cursor + slotDurationMinutes),
      maxPatients: maxPatientsPerSlot,
      bookedCount,
      status: isBooked ? 'FULL' : 'AVAILABLE',
    });
  }
  return slots;
}

function recomputeScheduleCounters(schedule: DoctorScheduleItem): DoctorScheduleItem {
  const generatedSlotCount = schedule.slots.length;
  const availableSlotCount = schedule.slots.filter((s) => s.status === 'AVAILABLE').length;
  const blockedSlotCount = schedule.slots.filter((s) => s.status === 'BLOCKED').length;
  const bookedSlotCount = schedule.slots.filter((s) => s.bookedCount > 0).length;
  return {
    ...schedule,
    generatedSlotCount,
    availableSlotCount,
    bookedSlotCount,
    blockedSlotCount,
  };
}

function buildInitialSchedules(): DoctorScheduleItem[] {
  const tomorrow = getClinicDateISO(1);
  const slots1 = generateSlotsForWindow(1, tomorrow, 8 * 60, 12 * 60, 30, 1, true);
  const slots2 = generateSlotsForWindow(2, tomorrow, 13 * 60 + 30, 16 * 60 + 30, 30, 1, true);

  return [
    recomputeScheduleCounters({
      id: 301,
      doctorId: 1,
      doctorName: 'BS.CKII Nguyễn Văn An',
      specialtyName: 'Nội Tổng quát',
      roomNumber: 'P.101',
      workDate: tomorrow,
      startTime: '08:00',
      endTime: '12:00',
      slotDurationMinutes: 30,
      maxPatientsPerSlot: 1,
      generatedSlotCount: slots1.length,
      availableSlotCount: 0,
      bookedSlotCount: 0,
      blockedSlotCount: 0,
      slots: slots1,
    }),
    recomputeScheduleCounters({
      id: 302,
      doctorId: 2,
      doctorName: 'ThS.BS Trần Thị Bình',
      specialtyName: 'Nội Tim mạch',
      roomNumber: 'P.201',
      workDate: tomorrow,
      startTime: '13:30',
      endTime: '16:30',
      slotDurationMinutes: 30,
      maxPatientsPerSlot: 1,
      generatedSlotCount: slots2.length,
      availableSlotCount: 0,
      bookedSlotCount: 0,
      blockedSlotCount: 0,
      slots: slots2,
    }),
  ];
}

function buildInitialLeaves(): AdminDoctorLeaveItem[] {
  const dayAfterTomorrow = getClinicDateISO(2);
  const tomorrow = getClinicDateISO(1);
  return [
    {
      id: 701,
      doctorId: 2,
      doctorName: 'ThS.BS Trần Thị Bình',
      specialtyName: 'Nội Tim mạch',
      leaveType: 'PLANNED',
      startDateTime: `${tomorrow}T13:30:00+07:00`,
      endDateTime: `${tomorrow}T16:30:00+07:00`,
      reason: 'Tham dự hội thảo Tim mạch học toàn quốc thường niên',
      status: 'PENDING',
      affectedAppointmentCount: 2,
      affectedAppointmentCodes: ['APT-20261216-0004', 'APT-20261216-0005'],
      blockedSlotCount: 0,
      approvedByName: null,
      createdAt: `${getClinicDateISO(0)}T08:15:00+07:00`,
    },
    {
      id: 702,
      doctorId: 3,
      doctorName: 'BS.CKI Lê Minh Cường',
      specialtyName: 'Tai Mũi Họng',
      leaveType: 'PLANNED',
      startDateTime: `${dayAfterTomorrow}T08:00:00+07:00`,
      endDateTime: `${dayAfterTomorrow}T12:00:00+07:00`,
      reason: 'Khám sức khỏe định kỳ nhân viên y tế',
      status: 'PENDING',
      affectedAppointmentCount: 0,
      affectedAppointmentCodes: [],
      blockedSlotCount: 0,
      approvedByName: null,
      createdAt: `${getClinicDateISO(0)}T08:30:00+07:00`,
    },
  ];
}

let usersStore: AdminUserItem[] = buildInitialUsers();
let specialtiesStore: AdminSpecialtyItem[] = buildInitialSpecialties();
let doctorsStore: AdminDoctorItem[] = buildInitialDoctors();
let schedulesStore: DoctorScheduleItem[] = buildInitialSchedules();
let leavesStore: AdminDoctorLeaveItem[] = buildInitialLeaves();

export function resetFallbackAdminStore(): void {
  nextSlotIdSeq = 9100;
  nextScheduleIdSeq = 400;
  nextUserIdSeq = 200;
  nextSpecialtyIdSeq = 50;
  nextDoctorIdSeq = 30;
  nextLeaveIdSeq = 800;
  usersStore = buildInitialUsers();
  specialtiesStore = buildInitialSpecialties();
  doctorsStore = buildInitialDoctors();
  schedulesStore = buildInitialSchedules();
  leavesStore = buildInitialLeaves();
}

export function getFallbackAdminUsers(filter?: AdminUserFilter): AdminUserItem[] {
  const kw = filter?.keyword?.trim().toLowerCase() ?? '';
  return usersStore
    .filter((u) => {
      if (filter?.role && filter.role !== 'ALL' && u.role !== filter.role) return false;
      if (filter?.status && filter.status !== 'ALL' && u.status !== filter.status) return false;
      if (kw) {
        const hay = `${u.fullName} ${u.email} ${u.phone}`.toLowerCase();
        if (!hay.includes(kw)) return false;
      }
      return true;
    })
    .map((u) => ({ ...u }));
}

export function createFallbackStaffUser(payload: CreateStaffUserPayload): AdminUserItem {
  const normalizedEmail = payload.email.trim().toLowerCase();
  if (usersStore.some((u) => u.email.toLowerCase() === normalizedEmail)) {
    throw buildFallbackBusinessError(
      409,
      'EMAIL_ALREADY_EXISTS',
      'Email này đã tồn tại trong hệ thống (BR-01). Vui lòng dùng địa chỉ email khác.',
    );
  }

  const created: AdminUserItem = {
    id: nextUserIdSeq++,
    fullName: payload.fullName.trim(),
    email: normalizedEmail,
    phone: payload.phone.trim(),
    role: payload.role,
    status: 'ACTIVE',
    lockedUntil: null,
    lastLoginAt: null,
    createdAt: `${getClinicDateISO(0)}T09:00:00+07:00`,
  };
  usersStore = [created, ...usersStore];
  return { ...created };
}

export function updateFallbackAdminUserStatus(
  userId: number,
  payload: UpdateUserStatusPayload,
  currentAdminUserId?: number,
): AdminUserItem {
  if (currentAdminUserId && userId === currentAdminUserId && payload.status === 'INACTIVE') {
    throw buildFallbackBusinessError(
      400,
      'CANNOT_LOCK_SELF',
      'Không thể tự khóa tài khoản quản trị đang sử dụng (FR-AUTH-04 E1).',
    );
  }

  const idx = usersStore.findIndex((u) => u.id === userId);
  if (idx < 0) {
    throw buildFallbackBusinessError(404, 'USER_NOT_FOUND', 'Không tìm thấy tài khoản người dùng.');
  }

  const updated: AdminUserItem = {
    ...usersStore[idx],
    status: payload.status,
    lockedUntil: payload.status === 'ACTIVE' ? null : usersStore[idx].lockedUntil,
  };
  usersStore[idx] = updated;
  return { ...updated };
}

export function updateFallbackAdminUserRole(
  userId: number,
  payload: UpdateUserRolePayload,
  currentAdminUserId?: number,
): AdminUserItem {
  if (currentAdminUserId && userId === currentAdminUserId && payload.role !== 'ADMIN') {
    throw buildFallbackBusinessError(
      400,
      'CANNOT_CHANGE_OWN_ROLE',
      'Không thể tự hạ quyền vai trò Quản trị viên của tài khoản đang sử dụng.',
    );
  }

  const idx = usersStore.findIndex((u) => u.id === userId);
  if (idx < 0) {
    throw buildFallbackBusinessError(404, 'USER_NOT_FOUND', 'Không tìm thấy tài khoản người dùng.');
  }
  if (usersStore[idx].role === 'PATIENT') {
    throw buildFallbackBusinessError(
      400,
      'PATIENT_ROLE_IMMUTABLE',
      'Tài khoản Bệnh nhân không được chuyển trực tiếp sang vai trò nhân sự (BR-04).',
    );
  }

  const updated: AdminUserItem = {
    ...usersStore[idx],
    role: payload.role,
  };
  usersStore[idx] = updated;
  return { ...updated };
}

export function getFallbackAdminSpecialties(): AdminSpecialtyItem[] {
  return specialtiesStore.map((spec) => ({
    ...spec,
    doctorCount: doctorsStore.filter((d) => d.specialtyId === spec.id).length,
  }));
}

export function createFallbackSpecialty(payload: SaveSpecialtyPayload): AdminSpecialtyItem {
  const code = payload.code.trim().toUpperCase();
  const name = payload.name.trim();

  if (
    specialtiesStore.some(
      (s) => s.code.toUpperCase() === code || s.name.toLowerCase() === name.toLowerCase(),
    )
  ) {
    throw buildFallbackBusinessError(
      409,
      'SPECIALTY_ALREADY_EXISTS',
      'Mã hoặc tên chuyên khoa đã tồn tại trong hệ thống (FR-DOC-01 E1).',
    );
  }

  const created: AdminSpecialtyItem = {
    id: nextSpecialtyIdSeq++,
    code,
    name,
    description: payload.description.trim(),
    isActive: true,
    doctorCount: 0,
    upcomingAppointmentCount: 0,
  };
  specialtiesStore = [...specialtiesStore, created];
  return { ...created };
}

export function updateFallbackSpecialty(
  specialtyId: number,
  payload: SaveSpecialtyPayload,
): AdminSpecialtyItem {
  const idx = specialtiesStore.findIndex((s) => s.id === specialtyId);
  if (idx < 0) {
    throw buildFallbackBusinessError(404, 'SPECIALTY_NOT_FOUND', 'Không tìm thấy chuyên khoa.');
  }

  const code = payload.code.trim().toUpperCase();
  const name = payload.name.trim();
  if (
    specialtiesStore.some(
      (s) =>
        s.id !== specialtyId &&
        (s.code.toUpperCase() === code || s.name.toLowerCase() === name.toLowerCase()),
    )
  ) {
    throw buildFallbackBusinessError(
      409,
      'SPECIALTY_ALREADY_EXISTS',
      'Mã hoặc tên chuyên khoa bị trùng với chuyên khoa khác (FR-DOC-01 E1).',
    );
  }

  const updated: AdminSpecialtyItem = {
    ...specialtiesStore[idx],
    code,
    name,
    description: payload.description.trim(),
  };
  specialtiesStore[idx] = updated;

  doctorsStore = doctorsStore.map((doc) =>
    doc.specialtyId === specialtyId
      ? { ...doc, specialtyCode: updated.code, specialtyName: updated.name }
      : doc,
  );

  return { ...updated };
}

export function toggleFallbackSpecialtyStatus(
  specialtyId: number,
  isActive: boolean,
): AdminSpecialtyItem {
  const idx = specialtiesStore.findIndex((s) => s.id === specialtyId);
  if (idx < 0) {
    throw buildFallbackBusinessError(404, 'SPECIALTY_NOT_FOUND', 'Không tìm thấy chuyên khoa.');
  }

  const current = specialtiesStore[idx];
  if (!isActive && current.upcomingAppointmentCount > 0) {
    throw buildFallbackBusinessError(
      400,
      'SPECIALTY_HAS_UPCOMING_APPOINTMENTS',
      `Không thể ngừng hoạt động chuyên khoa "${current.name}" vì đang có ${current.upcomingAppointmentCount} lịch khám PENDING/CONFIRMED trong tương lai (BR-06).`,
    );
  }

  const updated: AdminSpecialtyItem = {
    ...current,
    isActive,
  };
  specialtiesStore[idx] = updated;
  return { ...updated };
}

export function getFallbackAdminDoctors(): AdminDoctorItem[] {
  return doctorsStore.map((d) => ({ ...d }));
}

export function createFallbackDoctorProfile(payload: SaveDoctorProfilePayload): AdminDoctorItem {
  const user = usersStore.find((u) => u.id === payload.userId && u.role === 'DOCTOR');
  if (!user) {
    throw buildFallbackBusinessError(
      400,
      'INVALID_DOCTOR_USER',
      'Tài khoản được chọn không tồn tại hoặc không có vai trò DOCTOR (BR-04).',
    );
  }
  if (doctorsStore.some((d) => d.userId === payload.userId)) {
    throw buildFallbackBusinessError(
      409,
      'DOCTOR_USER_ALREADY_LINKED',
      'Tài khoản Bác sĩ này đã được gắn với một hồ sơ chuyên môn khác.',
    );
  }

  const specialty = specialtiesStore.find((s) => s.id === payload.specialtyId);
  if (!specialty || !specialty.isActive) {
    throw buildFallbackBusinessError(
      400,
      'SPECIALTY_INACTIVE',
      'Chuyên khoa được chọn không tồn tại hoặc đang ngừng hoạt động (BR-06).',
    );
  }

  const license = payload.licenseNumber.trim().toUpperCase();
  if (doctorsStore.some((d) => d.licenseNumber.toUpperCase() === license)) {
    throw buildFallbackBusinessError(
      409,
      'LICENSE_NUMBER_EXISTS',
      `Số chứng chỉ hành nghề "${license}" đã tồn tại trong hệ thống (FR-DOC-02 E2).`,
    );
  }

  const cleanedName = user.fullName.replace(/\s*\(Chưa gắn hồ sơ\)\s*/i, '').trim();

  const created: AdminDoctorItem = {
    id: nextDoctorIdSeq++,
    userId: user.id,
    userEmail: user.email,
    userPhone: user.phone,
    fullName: cleanedName,
    title: payload.title.trim(),
    specialtyId: specialty.id,
    specialtyCode: specialty.code,
    specialtyName: specialty.name,
    licenseNumber: license,
    yearsOfExperience: Number(payload.yearsOfExperience),
    consultationFee: Number(payload.consultationFee),
    roomNumber: payload.roomNumber?.trim() || 'P.100',
    bio: payload.bio?.trim() || '',
    status: payload.status ?? 'ACTIVE',
  };

  doctorsStore = [created, ...doctorsStore];
  return { ...created };
}

export function updateFallbackDoctorProfile(
  doctorId: number,
  payload: SaveDoctorProfilePayload,
): AdminDoctorItem {
  const idx = doctorsStore.findIndex((d) => d.id === doctorId);
  if (idx < 0) {
    throw buildFallbackBusinessError(404, 'DOCTOR_NOT_FOUND', 'Không tìm thấy hồ sơ bác sĩ.');
  }

  const specialty = specialtiesStore.find((s) => s.id === payload.specialtyId);
  if (!specialty || !specialty.isActive) {
    throw buildFallbackBusinessError(
      400,
      'SPECIALTY_INACTIVE',
      'Chuyên khoa được chọn đang ngừng hoạt động (BR-06).',
    );
  }

  const license = payload.licenseNumber.trim().toUpperCase();
  if (doctorsStore.some((d) => d.id !== doctorId && d.licenseNumber.toUpperCase() === license)) {
    throw buildFallbackBusinessError(
      409,
      'LICENSE_NUMBER_EXISTS',
      `Số chứng chỉ hành nghề "${license}" đã tồn tại ở hồ sơ bác sĩ khác (FR-DOC-02 E2).`,
    );
  }

  const updated: AdminDoctorItem = {
    ...doctorsStore[idx],
    specialtyId: specialty.id,
    specialtyCode: specialty.code,
    specialtyName: specialty.name,
    title: payload.title.trim(),
    licenseNumber: license,
    yearsOfExperience: Number(payload.yearsOfExperience),
    consultationFee: Number(payload.consultationFee),
    roomNumber: payload.roomNumber?.trim() || doctorsStore[idx].roomNumber,
    bio: payload.bio?.trim() ?? doctorsStore[idx].bio,
    status: payload.status ?? doctorsStore[idx].status,
  };

  doctorsStore[idx] = updated;
  return { ...updated };
}

export function updateFallbackDoctorStatus(
  doctorId: number,
  status: AdminDoctorItem['status'],
): AdminDoctorItem {
  const idx = doctorsStore.findIndex((d) => d.id === doctorId);
  if (idx < 0) {
    throw buildFallbackBusinessError(404, 'DOCTOR_NOT_FOUND', 'Không tìm thấy hồ sơ bác sĩ.');
  }
  const updated: AdminDoctorItem = {
    ...doctorsStore[idx],
    status,
  };
  doctorsStore[idx] = updated;
  return { ...updated };
}

export function getFallbackDoctorSchedules(
  doctorId?: number,
  workDate?: string,
): DoctorScheduleItem[] {
  return schedulesStore
    .filter((sch) => {
      if (doctorId && sch.doctorId !== doctorId) return false;
      if (workDate && sch.workDate !== workDate) return false;
      return true;
    })
    .sort((a, b) => `${a.workDate}T${a.startTime}`.localeCompare(`${b.workDate}T${b.startTime}`))
    .map((sch) => ({
      ...sch,
      slots: sch.slots.map((slot) => ({ ...slot })),
    }));
}

function enumerateScheduleDates(payload: CreateDoctorSchedulePayload): string[] {
  if ((payload.mode ?? 'SINGLE') === 'SINGLE') {
    return [payload.workDate];
  }
  const result: string[] = [];
  const start = new Date(`${payload.workDate}T00:00:00+07:00`);
  const end = new Date(`${payload.toDate ?? payload.workDate}T00:00:00+07:00`);
  const allowedDays = new Set(payload.daysOfWeek ?? []);

  for (let d = new Date(start); d.getTime() <= end.getTime(); d.setUTCDate(d.getUTCDate() + 1)) {
    const vnDate = new Date(d.getTime() + 7 * 60 * 60 * 1000);
    const dayOfWeek = vnDate.getUTCDay();
    if (allowedDays.has(dayOfWeek)) {
      const yyyy = vnDate.getUTCFullYear();
      const mm = pad2(vnDate.getUTCMonth() + 1);
      const dd = pad2(vnDate.getUTCDate());
      result.push(`${yyyy}-${mm}-${dd}`);
    }
  }
  return result;
}

export function createFallbackDoctorSchedule(
  payload: CreateDoctorSchedulePayload,
): CreateDoctorScheduleResult {
  const doctor = doctorsStore.find((d) => d.id === payload.doctorId);
  if (!doctor || doctor.status === 'INACTIVE') {
    throw buildFallbackBusinessError(
      400,
      'DOCTOR_INACTIVE',
      'Chỉ được thiết lập ca làm việc cho bác sĩ đang ở trạng thái ACTIVE (FR-SCH-01).',
    );
  }

  const startMin = parseTimeMinutes(payload.startTime);
  const endMin = parseTimeMinutes(payload.endTime);
  if (startMin === null || endMin === null || endMin <= startMin) {
    throw buildFallbackBusinessError(400, 'INVALID_TIME_RANGE', 'Khoảng giờ làm việc không hợp lệ.');
  }

  const dates = enumerateScheduleDates(payload);
  if (dates.length === 0) {
    throw buildFallbackBusinessError(
      400,
      'NO_MATCHING_WORK_DAYS',
      'Không có ngày nào khớp với các thứ trong tuần đã chọn trong khoảng ngày này.',
    );
  }

  for (const date of dates) {
    const overlapping = schedulesStore.find((existing) => {
      if (existing.doctorId !== payload.doctorId || existing.workDate !== date) return false;
      const exStart = parseTimeMinutes(existing.startTime) ?? 0;
      const exEnd = parseTimeMinutes(existing.endTime) ?? 0;
      return startMin < exEnd && endMin > exStart;
    });

    if (overlapping) {
      throw buildFallbackBusinessError(
        409,
        'SCHEDULE_OVERLAP',
        `Ca mới ${payload.startTime}–${payload.endTime} giao nhau với ca đã có ${overlapping.startTime}–${overlapping.endTime} ngày ${date} của ${doctor.title} ${doctor.fullName} (BR-07).`,
      );
    }

    const windowStartIso = `${date}T${payload.startTime}`;
    const windowEndIso = `${date}T${payload.endTime}`;
    const overlappingLeave = leavesStore.find((lv) => {
      if (lv.doctorId !== payload.doctorId || lv.status !== 'APPROVED') return false;
      const lvStart = lv.startDateTime.slice(0, 16);
      const lvEnd = lv.endDateTime.slice(0, 16);
      return windowStartIso < lvEnd && windowEndIso > lvStart;
    });

    if (overlappingLeave) {
      throw buildFallbackBusinessError(
        409,
        'OVERLAPS_APPROVED_LEAVE',
        `Bác sĩ đã có lịch nghỉ được duyệt trùng thời gian vào ngày ${date} (BR-07).`,
      );
    }
  }

  const createdSchedules: DoctorScheduleItem[] = [];
  let totalGeneratedSlots = 0;

  for (const date of dates) {
    const slots = generateSlotsForWindow(
      doctor.id,
      date,
      startMin,
      endMin,
      payload.slotDurationMinutes,
      payload.maxPatientsPerSlot,
      false,
    );
    totalGeneratedSlots += slots.length;

    const item = recomputeScheduleCounters({
      id: nextScheduleIdSeq++,
      doctorId: doctor.id,
      doctorName: `${doctor.title} ${doctor.fullName}`,
      specialtyName: doctor.specialtyName,
      roomNumber: doctor.roomNumber,
      workDate: date,
      startTime: payload.startTime,
      endTime: payload.endTime,
      slotDurationMinutes: payload.slotDurationMinutes,
      maxPatientsPerSlot: payload.maxPatientsPerSlot,
      generatedSlotCount: slots.length,
      availableSlotCount: slots.length,
      bookedSlotCount: 0,
      blockedSlotCount: 0,
      slots,
    });
    createdSchedules.push(item);
  }

  schedulesStore = [...schedulesStore, ...createdSchedules];
  return {
    schedules: createdSchedules,
    totalGeneratedSlots,
  };
}

export function toggleFallbackSlotBlock(
  scheduleId: number,
  slotId: number,
  blocked: boolean,
): TimeSlot {
  const schIdx = schedulesStore.findIndex((s) => s.id === scheduleId);
  if (schIdx < 0) {
    throw buildFallbackBusinessError(404, 'SCHEDULE_NOT_FOUND', 'Không tìm thấy ca làm việc.');
  }

  const schedule = schedulesStore[schIdx];
  const slotIdx = schedule.slots.findIndex((sl) => sl.id === slotId);
  if (slotIdx < 0) {
    throw buildFallbackBusinessError(404, 'SLOT_NOT_FOUND', 'Không tìm thấy khung giờ khám.');
  }

  const targetSlot = schedule.slots[slotIdx];
  if (targetSlot.bookedCount > 0) {
    throw buildFallbackBusinessError(
      400,
      'SLOT_HAS_BOOKINGS',
      'Không thể khóa thủ công khung giờ đã có bệnh nhân đặt lịch (FR-SCH-01 A1).',
    );
  }

  const updatedSlot: TimeSlot = {
    ...targetSlot,
    status: blocked ? 'BLOCKED' : 'AVAILABLE',
  };

  const nextSlots = [...schedule.slots];
  nextSlots[slotIdx] = updatedSlot;
  schedulesStore[schIdx] = recomputeScheduleCounters({
    ...schedule,
    slots: nextSlots,
  });

  return { ...updatedSlot };
}

function blockSlotsIntersectingLeave(
  doctorId: number,
  startDateTime: string,
  endDateTime: string,
): { blockedSlotCount: number; affectedBookedSlots: number } {
  const leaveStart = startDateTime.slice(0, 16);
  const leaveEnd = endDateTime.slice(0, 16);
  let blockedSlotCount = 0;
  let affectedBookedSlots = 0;

  schedulesStore = schedulesStore.map((schedule) => {
    if (schedule.doctorId !== doctorId) return schedule;

    let changed = false;
    const nextSlots = schedule.slots.map((slot) => {
      const slotStart = `${slot.slotDate}T${slot.startTime.slice(0, 5)}`;
      const slotEnd = `${slot.slotDate}T${slot.endTime.slice(0, 5)}`;
      if (slotStart < leaveEnd && slotEnd > leaveStart) {
        if (slot.bookedCount > 0) {
          affectedBookedSlots += slot.bookedCount;
        }
        if (slot.status !== 'BLOCKED') {
          changed = true;
          blockedSlotCount += 1;
          return { ...slot, status: 'BLOCKED' as const };
        }
      }
      return slot;
    });

    if (!changed) return schedule;
    return recomputeScheduleCounters({
      ...schedule,
      slots: nextSlots,
    });
  });

  return { blockedSlotCount, affectedBookedSlots };
}

export function getFallbackAdminLeaves(): AdminDoctorLeaveItem[] {
  return leavesStore.map((lv) => ({ ...lv }));
}

export function createFallbackAdminLeave(
  payload: CreateAdminDoctorLeavePayload,
  approvedByName = 'Quản trị viên Hệ thống',
): AdminDoctorLeaveItem {
  const doctor = doctorsStore.find((d) => d.id === payload.doctorId);
  if (!doctor) {
    throw buildFallbackBusinessError(404, 'DOCTOR_NOT_FOUND', 'Không tìm thấy bác sĩ.');
  }

  // Theo FR-SCH-02 Bước 4: Admin nhập trực tiếp lịch nghỉ sẽ có hiệu lực APPROVED và khóa slot ngay
  const { blockedSlotCount, affectedBookedSlots } = blockSlotsIntersectingLeave(
    doctor.id,
    payload.startDateTime,
    payload.endDateTime,
  );

  const created: AdminDoctorLeaveItem = {
    id: nextLeaveIdSeq++,
    doctorId: doctor.id,
    doctorName: `${doctor.title} ${doctor.fullName}`,
    specialtyName: doctor.specialtyName,
    leaveType: payload.leaveType,
    startDateTime: `${payload.startDateTime}:00+07:00`,
    endDateTime: `${payload.endDateTime}:00+07:00`,
    reason: payload.reason.trim(),
    status: 'APPROVED',
    affectedAppointmentCount: affectedBookedSlots,
    affectedAppointmentCodes:
      affectedBookedSlots > 0
        ? Array.from(
            { length: affectedBookedSlots },
            (_, i) => `APT-${payload.startDateTime.slice(0, 10).replace(/-/g, '')}-000${i + 1}`,
          )
        : [],
    blockedSlotCount,
    approvedByName,
    createdAt: `${getClinicDateISO(0)}T09:15:00+07:00`,
  };

  leavesStore = [created, ...leavesStore];
  return { ...created };
}

export function approveFallbackAdminLeave(
  leaveId: number,
  approvedByName = 'Quản trị viên Hệ thống',
): AdminDoctorLeaveItem {
  const idx = leavesStore.findIndex((lv) => lv.id === leaveId);
  if (idx < 0) {
    throw buildFallbackBusinessError(404, 'LEAVE_NOT_FOUND', 'Không tìm thấy yêu cầu nghỉ.');
  }

  const current = leavesStore[idx];
  const { blockedSlotCount } = blockSlotsIntersectingLeave(
    current.doctorId,
    current.startDateTime,
    current.endDateTime,
  );

  const updated: AdminDoctorLeaveItem = {
    ...current,
    status: 'APPROVED',
    blockedSlotCount,
    approvedByName,
  };
  leavesStore[idx] = updated;
  return { ...updated };
}

export function rejectFallbackAdminLeave(
  leaveId: number,
  approvedByName = 'Quản trị viên Hệ thống',
): AdminDoctorLeaveItem {
  const idx = leavesStore.findIndex((lv) => lv.id === leaveId);
  if (idx < 0) {
    throw buildFallbackBusinessError(404, 'LEAVE_NOT_FOUND', 'Không tìm thấy yêu cầu nghỉ.');
  }

  const updated: AdminDoctorLeaveItem = {
    ...leavesStore[idx],
    status: 'REJECTED',
    approvedByName,
  };
  leavesStore[idx] = updated;
  return { ...updated };
}
