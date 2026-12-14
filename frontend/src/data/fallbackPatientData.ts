import type { TimeSlot } from '../types/clinic';
import type {
  AppointmentItem,
  CancelAppointmentRequest,
  CreateAppointmentRequest,
  MedicalRecordDetail,
  NotificationItem,
  NotificationListResponse,
  PatientProfile,
  RescheduleAppointmentRequest,
  UpdatePatientProfileRequest,
} from '../types/patient';
import { formatSlotTime, getClinicDateISO } from '../utils/dateTime';
import { loadSession } from '../utils/storage';
import { buildFallbackSlots, FALLBACK_DOCTORS } from './fallbackClinicData';

let fallbackProfile: PatientProfile = {
  id: 1,
  patientCode: 'PAT-20261201-0001',
  fullName: 'Nguyễn Minh Khôi',
  email: 'patient1@clinic.local',
  phone: '0913000001',
  dateOfBirth: '1988-05-14',
  gender: 'MALE',
  address: '120 Nguyễn Trãi, Thanh Xuân, Hà Nội',
  bloodType: 'O+',
  allergies: 'Dị ứng Penicillin (phát ban), dị ứng hải sản vỏ cứng',
  chronicConditions: 'Tăng huyết áp độ 1 (đang theo dõi định kỳ)',
  emergencyContactName: 'Nguyễn Thị Lan',
  emergencyContactPhone: '0913000099',
};

const tomorrowISO = getClinicDateISO(1);

let fallbackAppointments: AppointmentItem[] = [
  {
    id: 1002,
    appointmentCode: `APT-${tomorrowISO.replace(/-/g, '')}-0002`,
    status: 'CONFIRMED',
    doctorId: 2,
    doctorName: 'ThS.BS Trần Thị Bình',
    doctorTitle: 'ThS.BS',
    specialtyId: 2,
    specialtyName: 'Nội Tim mạch',
    roomNumber: 'P.201',
    consultationFee: 350000,
    timeSlotId: 2002,
    slotDate: tomorrowISO,
    startTime: '08:30',
    endTime: '09:00',
    symptoms: 'Theo dõi huyết áp định kỳ và kiểm tra nhịp tim',
    rescheduleCount: 0,
    requiresReschedule: false,
    canCancel: true,
    canReschedule: true,
    createdAt: '2026-12-12T09:00:00+07:00',
  },
  {
    id: 1001,
    appointmentCode: 'APT-20261205-0001',
    status: 'COMPLETED',
    doctorId: 1,
    doctorName: 'BS.CKII Nguyễn Văn An',
    doctorTitle: 'BS.CKII',
    specialtyId: 1,
    specialtyName: 'Nội Tổng quát',
    roomNumber: 'P.101',
    consultationFee: 250000,
    timeSlotId: 1001,
    slotDate: '2026-12-05',
    startTime: '08:00',
    endTime: '08:30',
    symptoms: 'Đau đầu âm ỉ buổi sáng, huyết áp đo tại nhà 145/90 mmHg',
    queueNumber: 1,
    rescheduleCount: 0,
    requiresReschedule: false,
    canCancel: false,
    canReschedule: false,
    hasMedicalRecord: true,
    createdAt: '2026-12-04T15:00:00+07:00',
  },
];

const FALLBACK_MEDICAL_RECORDS: MedicalRecordDetail[] = [
  {
    id: 1,
    appointmentId: 1001,
    appointmentCode: 'APT-20261205-0001',
    visitDate: '2026-12-05',
    doctorName: 'BS.CKII Nguyễn Văn An',
    specialtyName: 'Nội Tổng quát',
    chiefComplaint: 'Đau đầu nhẹ buổi sáng, tăng huyết áp nhẹ',
    vitalSigns: 'Huyết áp: 142/88 mmHg • Nhịp tim: 78 lần/phút • Nhiệt độ: 36.6°C • SpO2: 98%',
    diagnosis: 'Tăng huyết áp vô căn độ 1',
    icd10Code: 'I10',
    labResults: 'Điện tâm đồ nhịp xoang đều; đường huyết đói 5.4 mmol/L',
    doctorNotes:
      'Theo dõi huyết áp sáng/tối hàng ngày, giảm muối dưới 5g/ngày, tái khám sau 4 tuần.',
    followUpDate: '2027-01-02',
    prescriptions: [
      {
        id: 1,
        medicineName: 'Amlodipine 5mg',
        dosage: '1 viên (5mg)',
        frequency: '1 lần/ngày (buổi sáng)',
        durationDays: 30,
        instructions: 'Uống sau ăn sáng, không tự ý ngưng thuốc',
      },
      {
        id: 2,
        medicineName: 'Paracetamol 500mg',
        dosage: '1 viên (500mg)',
        frequency: 'Khi đau đầu (cách nhau >= 6 giờ)',
        durationDays: 5,
        instructions: 'Tối đa 4 viên/ngày, uống sau ăn',
      },
    ],
  },
];

let fallbackNotifications: NotificationItem[] = [
  {
    id: 901,
    type: 'APPOINTMENT_CONFIRMED',
    title: `Lịch khám ${fallbackAppointments[0].appointmentCode} đã được xác nhận`,
    message: `Lịch khám với ThS.BS Trần Thị Bình lúc 08:30 ngày ${tomorrowISO} (Phòng P.201) đã được xác nhận. Vui lòng có mặt trước 15 phút.`,
    appointmentId: 1002,
    isRead: false,
    createdAt: '2026-12-14T08:30:00+07:00',
  },
  {
    id: 902,
    type: 'MEDICAL_RECORD_READY',
    title: 'Hồ sơ bệnh án & đơn thuốc ngày 05/12/2026 đã sẵn sàng',
    message:
      'Bạn có thể xem lại chẩn đoán, đơn thuốc và lời dặn của BS.CKII Nguyễn Văn An trong mục Lịch khám của tôi.',
    appointmentId: 1001,
    isRead: true,
    createdAt: '2026-12-05T08:30:00+07:00',
  },
];

let nextAppointmentId = 2100;
let nextNotificationId = 950;

function findSlotAcross30Days(doctorId: number, slotId: number): TimeSlot | null {
  for (let offset = 0; offset <= 30; offset += 1) {
    const dateISO = getClinicDateISO(offset);
    const found = buildFallbackSlots(doctorId, dateISO).find((s) => s.id === slotId);
    if (found) return found;
  }
  return null;
}

export function getFallbackPatientProfile(): PatientProfile {
  const sessionUser = loadSession()?.user;
  if (sessionUser) {
    return {
      ...fallbackProfile,
      fullName: fallbackProfile.fullName || sessionUser.fullName,
      email: sessionUser.email || fallbackProfile.email,
    };
  }
  return { ...fallbackProfile };
}

export function updateFallbackPatientProfile(
  payload: UpdatePatientProfileRequest,
): PatientProfile {
  fallbackProfile = {
    ...fallbackProfile,
    fullName: payload.fullName.trim(),
    phone: payload.phone.trim(),
    dateOfBirth: payload.dateOfBirth,
    gender: payload.gender,
    address: payload.address.trim(),
    bloodType: payload.bloodType,
    allergies: payload.allergies.trim(),
    chronicConditions: payload.chronicConditions.trim(),
    emergencyContactName: payload.emergencyContactName.trim(),
    emergencyContactPhone: payload.emergencyContactPhone.trim(),
  };
  return getFallbackPatientProfile();
}

export function getFallbackAppointments(): AppointmentItem[] {
  return [...fallbackAppointments];
}

export function createFallbackAppointment(payload: CreateAppointmentRequest): AppointmentItem {
  const doctor =
    FALLBACK_DOCTORS.find((d) => d.id === payload.doctorId) ?? FALLBACK_DOCTORS[0];
  const slot = findSlotAcross30Days(doctor.id, payload.timeSlotId);
  const slotDate = slot?.slotDate ?? getClinicDateISO(1);
  const startTime = formatSlotTime(slot?.startTime ?? '09:00');
  const endTime = formatSlotTime(slot?.endTime ?? '09:30');

  nextAppointmentId += 1;
  const codeSeq = String(nextAppointmentId % 10000).padStart(4, '0');
  const appointmentCode = `APT-${slotDate.replace(/-/g, '')}-${codeSeq}`;
  const nowISO = new Date().toISOString();

  const created: AppointmentItem = {
    id: nextAppointmentId,
    appointmentCode,
    status: 'PENDING',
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
    aiSessionId: payload.aiSessionId ?? null,
    createdAt: nowISO,
  };

  fallbackAppointments = [created, ...fallbackAppointments];

  nextNotificationId += 1;
  fallbackNotifications = [
    {
      id: nextNotificationId,
      type: 'APPOINTMENT_CREATED',
      title: `Đã tiếp nhận yêu cầu đặt lịch ${appointmentCode}`,
      message: `Lịch khám với ${created.doctorName} lúc ${startTime} ngày ${slotDate} đang chờ lễ tân xác nhận.`,
      appointmentId: created.id,
      isRead: false,
      createdAt: nowISO,
    },
    ...fallbackNotifications,
  ];

  return created;
}

export function cancelFallbackAppointment(
  appointmentId: number,
  payload: CancelAppointmentRequest,
): AppointmentItem {
  const target = fallbackAppointments.find((item) => item.id === appointmentId);
  if (!target) {
    throw new Error('Không tìm thấy lịch khám cần hủy.');
  }

  const updated: AppointmentItem = {
    ...target,
    status: 'CANCELLED',
    cancelReason: payload.cancelReason.trim(),
    canCancel: false,
    canReschedule: false,
  };

  fallbackAppointments = fallbackAppointments.map((item) =>
    item.id === appointmentId ? updated : item,
  );
  return updated;
}

export function rescheduleFallbackAppointment(
  appointmentId: number,
  payload: RescheduleAppointmentRequest,
): AppointmentItem {
  const target = fallbackAppointments.find((item) => item.id === appointmentId);
  if (!target) {
    throw new Error('Không tìm thấy lịch khám cần đổi.');
  }

  const slot = findSlotAcross30Days(target.doctorId, payload.newTimeSlotId);
  const nextCount = target.rescheduleCount + 1;

  const updated: AppointmentItem = {
    ...target,
    timeSlotId: payload.newTimeSlotId,
    slotDate: slot?.slotDate ?? target.slotDate,
    startTime: formatSlotTime(slot?.startTime ?? target.startTime),
    endTime: formatSlotTime(slot?.endTime ?? target.endTime),
    rescheduleCount: nextCount,
    requiresReschedule: false,
    canReschedule: nextCount < 2,
    actionBlockedReason:
      nextCount >= 2 ? 'Lịch hẹn đã đạt giới hạn đổi tối đa 2 lần (BR-12).' : null,
  };

  fallbackAppointments = fallbackAppointments.map((item) =>
    item.id === appointmentId ? updated : item,
  );
  return updated;
}

export function getFallbackMedicalRecords(): MedicalRecordDetail[] {
  return [...FALLBACK_MEDICAL_RECORDS];
}

export function getFallbackNotifications(unreadOnly = false): NotificationListResponse {
  const unreadCount = fallbackNotifications.filter((item) => !item.isRead).length;
  const items = unreadOnly
    ? fallbackNotifications.filter((item) => !item.isRead)
    : [...fallbackNotifications];
  return { unreadCount, items };
}

export function markFallbackNotificationRead(notificationId: number): void {
  fallbackNotifications = fallbackNotifications.map((item) =>
    item.id === notificationId ? { ...item, isRead: true } : item,
  );
}

export function markAllFallbackNotificationsRead(): void {
  fallbackNotifications = fallbackNotifications.map((item) => ({ ...item, isRead: true }));
}
