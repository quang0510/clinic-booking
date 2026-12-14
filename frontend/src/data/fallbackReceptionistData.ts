import { AxiosError, AxiosHeaders } from 'axios';
import type { TimeSlot } from '../types/clinic';
import type {
  CancelAppointmentRequest,
  RescheduleAppointmentRequest,
} from '../types/patient';
import type {
  CheckInAppointmentRequest,
  CreateWalkInAppointmentRequest,
  CreateWalkInPatientRequest,
  NoShowAppointmentRequest,
  ReceptionistAppointmentFilter,
  ReceptionistAppointmentItem,
  ReceptionistPatientItem,
  RejectAppointmentRequest,
  UpdateAdminPatientRequest,
} from '../types/receptionist';
import { formatSlotTime, getClinicDateISO } from '../utils/dateTime';
import { buildFallbackSlots, FALLBACK_DOCTORS } from './fallbackClinicData';

const todayISO = getClinicDateISO(0);
const tomorrowISO = getClinicDateISO(1);

let fallbackReceptionPatients: ReceptionistPatientItem[] = [
  {
    id: 1,
    userId: 7,
    patientCode: 'PAT-20261201-0001',
    fullName: 'Nguyễn Minh Khôi',
    phone: '0913000001',
    email: 'patient1@clinic.local',
    dateOfBirth: '1988-05-14',
    gender: 'MALE',
    address: '120 Nguyễn Trãi, Thanh Xuân, Hà Nội',
    isWalkIn: false,
    createdAt: '2026-12-01T08:00:00+07:00',
  },
  {
    id: 2,
    userId: 8,
    patientCode: 'PAT-20261201-0002',
    fullName: 'Trần Ngọc Linh',
    phone: '0913000002',
    email: 'patient2@clinic.local',
    dateOfBirth: '1996-11-22',
    gender: 'FEMALE',
    address: '45 Cầu Giấy, Cầu Giấy, Hà Nội',
    isWalkIn: false,
    createdAt: '2026-12-01T08:15:00+07:00',
  },
  {
    id: 3,
    userId: null,
    patientCode: 'PAT-20261201-0003',
    fullName: 'Phạm Quốc Bảo',
    phone: '0913000003',
    email: null,
    dateOfBirth: '1979-03-08',
    gender: 'MALE',
    address: '88 Giải Phóng, Hai Bà Trưng, Hà Nội',
    isWalkIn: true,
    createdAt: '2026-12-01T09:00:00+07:00',
  },
];

let fallbackReceptionAppointments: ReceptionistAppointmentItem[] = [
  {
    id: 3001,
    appointmentCode: `APT-${todayISO.replace(/-/g, '')}-0001`,
    status: 'PENDING',
    patientId: 1,
    patientCode: 'PAT-20261201-0001',
    patientName: 'Nguyễn Minh Khôi',
    patientPhone: '0913000001',
    isWalkIn: false,
    doctorId: 1,
    doctorName: 'BS.CKII Nguyễn Văn An',
    doctorTitle: 'BS.CKII',
    specialtyId: 1,
    specialtyName: 'Nội Tổng quát',
    roomNumber: 'P.101',
    consultationFee: 250000,
    timeSlotId: 1002,
    slotDate: todayISO,
    startTime: '08:30',
    endTime: '09:00',
    symptoms: 'Theo dõi huyết áp buổi sáng và mệt mỏi nhẹ',
    rescheduleCount: 0,
    requiresReschedule: false,
    canCancel: true,
    canReschedule: true,
    createdAt: `${todayISO}T07:15:00+07:00`,
  },
  {
    id: 3002,
    appointmentCode: `APT-${todayISO.replace(/-/g, '')}-0002`,
    status: 'CONFIRMED',
    patientId: 2,
    patientCode: 'PAT-20261201-0002',
    patientName: 'Trần Ngọc Linh',
    patientPhone: '0913000002',
    isWalkIn: false,
    doctorId: 2,
    doctorName: 'ThS.BS Trần Thị Bình',
    doctorTitle: 'ThS.BS',
    specialtyId: 2,
    specialtyName: 'Nội Tim mạch',
    roomNumber: 'P.201',
    consultationFee: 350000,
    timeSlotId: 2003,
    slotDate: todayISO,
    startTime: '09:00',
    endTime: '09:30',
    symptoms: 'Hồi hộp đánh trống ngực khi làm việc căng thẳng',
    rescheduleCount: 0,
    requiresReschedule: false,
    canCancel: true,
    canReschedule: true,
    confirmedAt: `${todayISO}T07:30:00+07:00`,
    createdAt: `${todayISO}T07:00:00+07:00`,
  },
  {
    id: 3003,
    appointmentCode: `APT-${todayISO.replace(/-/g, '')}-0003`,
    status: 'CHECKED_IN',
    patientId: 3,
    patientCode: 'PAT-20261201-0003',
    patientName: 'Phạm Quốc Bảo',
    patientPhone: '0913000003',
    isWalkIn: true,
    doctorId: 1,
    doctorName: 'BS.CKII Nguyễn Văn An',
    doctorTitle: 'BS.CKII',
    specialtyId: 1,
    specialtyName: 'Nội Tổng quát',
    roomNumber: 'P.101',
    consultationFee: 250000,
    timeSlotId: 1001,
    slotDate: todayISO,
    startTime: '08:00',
    endTime: '08:30',
    symptoms: 'Khám định kỳ đường huyết khách walk-in',
    queueNumber: 1,
    rescheduleCount: 0,
    requiresReschedule: false,
    canCancel: false,
    canReschedule: false,
    confirmedAt: `${todayISO}T07:40:00+07:00`,
    checkedInAt: `${todayISO}T07:50:00+07:00`,
    createdAt: `${todayISO}T07:40:00+07:00`,
  },
  {
    id: 3004,
    appointmentCode: `APT-${todayISO.replace(/-/g, '')}-0004`,
    status: 'PENDING',
    patientId: 2,
    patientCode: 'PAT-20261201-0002',
    patientName: 'Trần Ngọc Linh',
    patientPhone: '0913000002',
    isWalkIn: false,
    doctorId: 3,
    doctorName: 'BS.CKI Lê Minh Cường',
    doctorTitle: 'BS.CKI',
    specialtyId: 4,
    specialtyName: 'Tai Mũi Họng',
    roomNumber: 'P.105',
    consultationFee: 280000,
    timeSlotId: 3004,
    slotDate: todayISO,
    startTime: '14:30',
    endTime: '15:00',
    symptoms: 'Ngạt mũi, hắt hơi theo mùa 4 ngày',
    rescheduleCount: 0,
    requiresReschedule: false,
    canCancel: true,
    canReschedule: true,
    createdAt: `${todayISO}T08:00:00+07:00`,
  },
  {
    id: 3005,
    appointmentCode: `APT-${tomorrowISO.replace(/-/g, '')}-0001`,
    status: 'CONFIRMED',
    patientId: 2,
    patientCode: 'PAT-20261201-0002',
    patientName: 'Trần Ngọc Linh',
    patientPhone: '0913000002',
    isWalkIn: false,
    doctorId: 2,
    doctorName: 'ThS.BS Trần Thị Bình',
    doctorTitle: 'ThS.BS',
    specialtyId: 2,
    specialtyName: 'Nội Tim mạch',
    roomNumber: 'P.201',
    consultationFee: 350000,
    timeSlotId: 2001,
    slotDate: tomorrowISO,
    startTime: '08:00',
    endTime: '08:30',
    symptoms: 'Kiểm tra điện tâm đồ theo lịch hẹn',
    rescheduleCount: 0,
    requiresReschedule: false,
    canCancel: true,
    canReschedule: true,
    confirmedAt: `${todayISO}T09:00:00+07:00`,
    createdAt: '2026-12-10T09:00:00+07:00',
  },
];

let nextPatientId = 40;
let nextAppointmentId = 3100;

function makeBusinessAxiosError(status: number, errorCode: string, message: string): AxiosError {
  return new AxiosError(message, 'ERR_BAD_REQUEST', undefined, undefined, {
    status,
    statusText: status === 409 ? 'Conflict' : 'Bad Request',
    headers: {},
    config: { headers: new AxiosHeaders() },
    data: {
      timestamp: new Date().toISOString(),
      status,
      errorCode,
      message,
      path: '/api/v1/receptionist',
      fieldErrors: [],
    },
  });
}

function findSlotAcross30Days(doctorId: number, slotId: number): TimeSlot | null {
  for (let offset = 0; offset <= 30; offset += 1) {
    const dateISO = getClinicDateISO(offset);
    const found = buildFallbackSlots(doctorId, dateISO).find((s) => s.id === slotId);
    if (found) return found;
  }
  return null;
}

export function getFallbackReceptionAppointments(
  filter?: ReceptionistAppointmentFilter,
): ReceptionistAppointmentItem[] {
  let list = [...fallbackReceptionAppointments];

  if (filter?.date) {
    list = list.filter((item) => item.slotDate === filter.date);
  }
  if (filter?.status && filter.status !== 'ALL') {
    list = list.filter((item) => item.status === filter.status);
  }
  if (filter?.doctorId) {
    list = list.filter((item) => item.doctorId === filter.doctorId);
  }
  if (filter?.keyword?.trim()) {
    const kw = filter.keyword.trim().toLowerCase();
    list = list.filter(
      (item) =>
        item.appointmentCode.toLowerCase().includes(kw) ||
        item.patientPhone.toLowerCase().includes(kw) ||
        item.patientName.toLowerCase().includes(kw) ||
        item.patientCode.toLowerCase().includes(kw),
    );
  }

  return list.sort((a, b) => {
    const dtA = `${a.slotDate}T${formatSlotTime(a.startTime)}`;
    const dtB = `${b.slotDate}T${formatSlotTime(b.startTime)}`;
    return dtA.localeCompare(dtB);
  });
}

export function confirmFallbackReceptionAppointment(
  appointmentId: number,
): ReceptionistAppointmentItem {
  const target = fallbackReceptionAppointments.find((item) => item.id === appointmentId);
  if (!target) {
    throw makeBusinessAxiosError(404, 'APPOINTMENT_NOT_FOUND', 'Không tìm thấy lịch khám.');
  }
  if (target.status !== 'PENDING') {
    throw makeBusinessAxiosError(
      409,
      'INVALID_STATUS_TRANSITION',
      `Lịch khám đã thay đổi trạng thái thành ${target.status} (BR-14).`,
    );
  }

  const updated: ReceptionistAppointmentItem = {
    ...target,
    status: 'CONFIRMED',
    confirmedAt: new Date().toISOString(),
  };

  fallbackReceptionAppointments = fallbackReceptionAppointments.map((item) =>
    item.id === appointmentId ? updated : item,
  );
  return updated;
}

export function rejectFallbackReceptionAppointment(
  appointmentId: number,
  payload: RejectAppointmentRequest,
): ReceptionistAppointmentItem {
  const target = fallbackReceptionAppointments.find((item) => item.id === appointmentId);
  if (!target) {
    throw makeBusinessAxiosError(404, 'APPOINTMENT_NOT_FOUND', 'Không tìm thấy lịch khám.');
  }
  if (target.status !== 'PENDING') {
    throw makeBusinessAxiosError(
      409,
      'INVALID_STATUS_TRANSITION',
      `Chỉ có thể từ chối lịch đang ở trạng thái chờ xác nhận (hiện tại: ${target.status}).`,
    );
  }

  const updated: ReceptionistAppointmentItem = {
    ...target,
    status: 'REJECTED',
    rejectReason: payload.rejectReason.trim(),
    canCancel: false,
    canReschedule: false,
  };

  fallbackReceptionAppointments = fallbackReceptionAppointments.map((item) =>
    item.id === appointmentId ? updated : item,
  );
  return updated;
}

export function checkInFallbackReceptionAppointment(
  appointmentId: number,
  payload?: CheckInAppointmentRequest,
): ReceptionistAppointmentItem {
  const target = fallbackReceptionAppointments.find((item) => item.id === appointmentId);
  if (!target) {
    throw makeBusinessAxiosError(404, 'APPOINTMENT_NOT_FOUND', 'Không tìm thấy lịch khám.');
  }
  if (target.status !== 'CONFIRMED') {
    throw makeBusinessAxiosError(
      400,
      'INVALID_CHECKIN_STATUS',
      'Chỉ cho phép Check-in đối với lịch hẹn ở trạng thái Đã xác nhận (BR-14, BR-15).',
    );
  }

  const sameRoomQueueMax = fallbackReceptionAppointments
    .filter(
      (item) =>
        item.slotDate === target.slotDate &&
        item.doctorId === target.doctorId &&
        typeof item.queueNumber === 'number',
    )
    .reduce((max, item) => Math.max(max, item.queueNumber ?? 0), 0);

  const updated: ReceptionistAppointmentItem = {
    ...target,
    status: 'CHECKED_IN',
    queueNumber: sameRoomQueueMax + 1,
    checkedInAt: new Date().toISOString(),
    checkInNote: payload?.note?.trim() || null,
    canCancel: false,
    canReschedule: false,
  };

  fallbackReceptionAppointments = fallbackReceptionAppointments.map((item) =>
    item.id === appointmentId ? updated : item,
  );
  return updated;
}

export function markNoShowFallbackReceptionAppointment(
  appointmentId: number,
  payload?: NoShowAppointmentRequest,
): ReceptionistAppointmentItem {
  const target = fallbackReceptionAppointments.find((item) => item.id === appointmentId);
  if (!target) {
    throw makeBusinessAxiosError(404, 'APPOINTMENT_NOT_FOUND', 'Không tìm thấy lịch khám.');
  }
  if (target.status !== 'CONFIRMED') {
    throw makeBusinessAxiosError(
      400,
      'INVALID_NOSHOW_STATUS',
      'Chỉ đánh dấu No-show cho lịch khám Đã xác nhận chưa Check-in (BR-14, BR-16).',
    );
  }

  const updated: ReceptionistAppointmentItem = {
    ...target,
    status: 'NO_SHOW',
    noShowNote: payload?.note?.trim() || null,
    canCancel: false,
    canReschedule: false,
  };

  fallbackReceptionAppointments = fallbackReceptionAppointments.map((item) =>
    item.id === appointmentId ? updated : item,
  );
  return updated;
}

export function cancelFallbackReceptionAppointment(
  appointmentId: number,
  payload: CancelAppointmentRequest,
): ReceptionistAppointmentItem {
  const target = fallbackReceptionAppointments.find((item) => item.id === appointmentId);
  if (!target) {
    throw makeBusinessAxiosError(404, 'APPOINTMENT_NOT_FOUND', 'Không tìm thấy lịch khám.');
  }
  if (target.status !== 'PENDING' && target.status !== 'CONFIRMED') {
    throw makeBusinessAxiosError(
      400,
      'INVALID_CANCEL_STATUS',
      'Không thể hủy lịch khám đã Check-in, Hoàn thành hoặc Đã hủy (BR-14).',
    );
  }

  const updated: ReceptionistAppointmentItem = {
    ...target,
    status: 'CANCELLED',
    cancelReason: payload.cancelReason.trim(),
    canCancel: false,
    canReschedule: false,
  };

  fallbackReceptionAppointments = fallbackReceptionAppointments.map((item) =>
    item.id === appointmentId ? updated : item,
  );
  return updated;
}

export function rescheduleFallbackReceptionAppointment(
  appointmentId: number,
  payload: RescheduleAppointmentRequest,
): ReceptionistAppointmentItem {
  const target = fallbackReceptionAppointments.find((item) => item.id === appointmentId);
  if (!target) {
    throw makeBusinessAxiosError(404, 'APPOINTMENT_NOT_FOUND', 'Không tìm thấy lịch khám.');
  }
  if (target.status !== 'PENDING' && target.status !== 'CONFIRMED') {
    throw makeBusinessAxiosError(
      400,
      'INVALID_RESCHEDULE_STATUS',
      'Chỉ có thể đổi lịch cho lịch hẹn ở trạng thái Chờ xác nhận hoặc Đã xác nhận (BR-14).',
    );
  }

  const slot = findSlotAcross30Days(target.doctorId, payload.newTimeSlotId);
  const updated: ReceptionistAppointmentItem = {
    ...target,
    timeSlotId: payload.newTimeSlotId,
    slotDate: slot?.slotDate ?? target.slotDate,
    startTime: formatSlotTime(slot?.startTime ?? target.startTime),
    endTime: formatSlotTime(slot?.endTime ?? target.endTime),
    rescheduleCount: target.rescheduleCount + 1,
    requiresReschedule: false,
  };

  fallbackReceptionAppointments = fallbackReceptionAppointments.map((item) =>
    item.id === appointmentId ? updated : item,
  );
  return updated;
}

export function createFallbackWalkInAppointment(
  payload: CreateWalkInAppointmentRequest,
): ReceptionistAppointmentItem {
  const patient = fallbackReceptionPatients.find((p) => p.id === payload.patientId);
  if (!patient) {
    throw makeBusinessAxiosError(404, 'PATIENT_NOT_FOUND', 'Không tìm thấy hồ sơ bệnh nhân.');
  }

  const doctor =
    FALLBACK_DOCTORS.find((d) => d.id === payload.doctorId) ?? FALLBACK_DOCTORS[0];
  const slot = findSlotAcross30Days(doctor.id, payload.timeSlotId);
  const slotDate = slot?.slotDate ?? todayISO;
  const startTime = formatSlotTime(slot?.startTime ?? '09:00');
  const endTime = formatSlotTime(slot?.endTime ?? '09:30');

  nextAppointmentId += 1;
  const seq = String(nextAppointmentId % 10000).padStart(4, '0');
  const appointmentCode = `APT-${slotDate.replace(/-/g, '')}-${seq}`;
  const nowISO = new Date().toISOString();

  // Theo FR-BOK-01 A1: Lễ tân đặt hộ walk-in tạo lịch ở trạng thái CONFIRMED ngay lập tức
  const created: ReceptionistAppointmentItem = {
    id: nextAppointmentId,
    appointmentCode,
    status: 'CONFIRMED',
    patientId: patient.id,
    patientCode: patient.patientCode,
    patientName: patient.fullName,
    patientPhone: patient.phone,
    isWalkIn: patient.isWalkIn,
    doctorId: doctor.id,
    doctorName: `${doctor.title} ${doctor.fullName}`,
    doctorTitle: doctor.title,
    specialtyId: doctor.specialtyId,
    specialtyName: doctor.specialtyName,
    roomNumber: doctor.roomNumber,
    consultationFee: doctor.consultationFee,
    timeSlotId: payload.timeSlotId,
    slotDate,
    startTime,
    endTime,
    symptoms: payload.symptoms?.trim() || null,
    rescheduleCount: 0,
    requiresReschedule: false,
    canCancel: true,
    canReschedule: true,
    confirmedAt: nowISO,
    createdAt: nowISO,
  };

  fallbackReceptionAppointments = [created, ...fallbackReceptionAppointments];
  return created;
}

export function searchFallbackReceptionPatients(keyword?: string): ReceptionistPatientItem[] {
  const trimmed = keyword?.trim().toLowerCase() ?? '';
  if (!trimmed) {
    return [...fallbackReceptionPatients];
  }
  return fallbackReceptionPatients.filter(
    (p) =>
      p.patientCode.toLowerCase().includes(trimmed) ||
      p.fullName.toLowerCase().includes(trimmed) ||
      p.phone.toLowerCase().includes(trimmed) ||
      (p.email ?? '').toLowerCase().includes(trimmed),
  );
}

export function createFallbackWalkInPatient(
  payload: CreateWalkInPatientRequest,
): ReceptionistPatientItem {
  const normalizedEmail = payload.email?.trim().toLowerCase() || null;
  if (normalizedEmail) {
    const duplicate = fallbackReceptionPatients.find(
      (p) => (p.email ?? '').toLowerCase() === normalizedEmail,
    );
    if (duplicate) {
      throw makeBusinessAxiosError(
        409,
        'EMAIL_ALREADY_EXISTS',
        `Email này đã thuộc về hồ sơ ${duplicate.patientCode} (${duplicate.fullName}). Vui lòng chọn hồ sơ hiện có.`,
      );
    }
  }

  nextPatientId += 1;
  const datePart = getClinicDateISO(0).replace(/-/g, '');
  const seq = String(nextPatientId).padStart(4, '0');
  const created: ReceptionistPatientItem = {
    id: nextPatientId,
    userId: null,
    patientCode: `PAT-${datePart}-${seq}`,
    fullName: payload.fullName.trim(),
    phone: payload.phone.trim(),
    email: normalizedEmail,
    dateOfBirth: payload.dateOfBirth,
    gender: payload.gender,
    address: payload.address?.trim() || null,
    isWalkIn: true,
    createdAt: new Date().toISOString(),
  };

  fallbackReceptionPatients = [created, ...fallbackReceptionPatients];
  return created;
}

export function updateFallbackReceptionPatient(
  patientId: number,
  payload: UpdateAdminPatientRequest,
): ReceptionistPatientItem {
  const target = fallbackReceptionPatients.find((p) => p.id === patientId);
  if (!target) {
    throw makeBusinessAxiosError(404, 'PATIENT_NOT_FOUND', 'Không tìm thấy hồ sơ bệnh nhân.');
  }

  const updated: ReceptionistPatientItem = {
    ...target,
    fullName: payload.fullName.trim(),
    phone: payload.phone.trim(),
    dateOfBirth: payload.dateOfBirth ?? target.dateOfBirth ?? null,
    gender: payload.gender ?? target.gender ?? null,
    address: payload.address?.trim() ?? target.address ?? null,
  };

  fallbackReceptionPatients = fallbackReceptionPatients.map((p) =>
    p.id === patientId ? updated : p,
  );
  fallbackReceptionAppointments = fallbackReceptionAppointments.map((a) =>
    a.patientId === patientId
      ? { ...a, patientName: updated.fullName, patientPhone: updated.phone }
      : a,
  );

  return updated;
}
