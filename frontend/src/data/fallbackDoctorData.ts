import { AxiosError, AxiosHeaders } from 'axios';
import {
  MANDATORY_RECORD_SUMMARY_DISCLAIMER,
  type MedicalRecordSummaryResponse,
} from '../types/ai';
import type {
  AppendAddendumRequest,
  CreateDoctorLeaveRequest,
  DoctorAppointmentFilter,
  DoctorAppointmentItem,
  DoctorLeaveItem,
  DoctorMedicalRecord,
  SaveMedicalRecordRequest,
} from '../types/doctor';
import { formatDateTimeVN, formatSlotTime, getClinicDateISO } from '../utils/dateTime';

const todayISO = getClinicDateISO(0);
const tomorrowISO = getClinicDateISO(1);

function stripPii(rawText: string): string {
  return rawText
    .replace(/(\+84|0)[35789][0-9]{8}/g, '[REDACTED_PHONE]')
    .replace(/[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}/g, '[REDACTED_EMAIL]')
    .replace(/\b\d{9,12}\b/g, '[REDACTED_ID]');
}

function makeBusinessAxiosError(status: number, errorCode: string, message: string): AxiosError {
  return new AxiosError(message, 'ERR_BAD_REQUEST', undefined, undefined, {
    status,
    statusText: status === 403 ? 'Forbidden' : status === 409 ? 'Conflict' : 'Bad Request',
    headers: {},
    config: { headers: new AxiosHeaders() },
    data: {
      timestamp: new Date().toISOString(),
      status,
      errorCode,
      message,
      path: '/api/v1/doctor',
      fieldErrors: [],
    },
  });
}

let fallbackDoctorAppointments: DoctorAppointmentItem[] = [
  {
    id: 4001,
    appointmentCode: `APT-${todayISO.replace(/-/g, '')}-0001`,
    status: 'CHECKED_IN',
    queueNumber: 1,
    slotDate: todayISO,
    startTime: '08:00',
    endTime: '08:30',
    roomNumber: 'P.101',
    doctorId: 1,
    doctorName: 'BS.CKII Nguyễn Văn An',
    specialtyName: 'Nội Tổng quát',
    symptoms: 'Đau đầu âm ỉ buổi sáng, huyết áp đo tại nhà 145/90 mmHg',
    checkedInAt: `${todayISO}T07:50:00+07:00`,
    completedAt: null,
    hasMedicalRecord: false,
    isLockedAfter24h: false,
    patient: {
      id: 1,
      patientCode: 'PAT-20261201-0001',
      fullName: 'Nguyễn Minh Khôi',
      phone: '0913000001',
      dateOfBirth: '1988-05-14',
      age: 38,
      gender: 'MALE',
      bloodType: 'O+',
      allergies: 'Dị ứng Penicillin (phát ban), dị ứng hải sản vỏ cứng',
      chronicConditions: 'Tăng huyết áp độ 1 (đang theo dõi định kỳ)',
    },
  },
  {
    id: 4002,
    appointmentCode: `APT-${todayISO.replace(/-/g, '')}-0002`,
    status: 'CHECKED_IN',
    queueNumber: 2,
    slotDate: todayISO,
    startTime: '08:30',
    endTime: '09:00',
    roomNumber: 'P.101',
    doctorId: 1,
    doctorName: 'BS.CKII Nguyễn Văn An',
    specialtyName: 'Nội Tổng quát',
    symptoms: 'Khám kiểm tra đường huyết khách walk-in lần đầu',
    checkedInAt: `${todayISO}T08:15:00+07:00`,
    completedAt: null,
    hasMedicalRecord: false,
    isLockedAfter24h: false,
    patient: {
      id: 3,
      patientCode: 'PAT-20261201-0003',
      fullName: 'Phạm Quốc Bảo',
      phone: '0913000003',
      dateOfBirth: '1979-03-08',
      age: 47,
      gender: 'MALE',
      bloodType: 'UNKNOWN',
      allergies: '',
      chronicConditions: 'Đái tháo đường type 2',
    },
  },
  {
    id: 4003,
    appointmentCode: `APT-${todayISO.replace(/-/g, '')}-0003`,
    status: 'CONFIRMED',
    queueNumber: null,
    slotDate: todayISO,
    startTime: '09:30',
    endTime: '10:00',
    roomNumber: 'P.101',
    doctorId: 1,
    doctorName: 'BS.CKII Nguyễn Văn An',
    specialtyName: 'Nội Tổng quát',
    symptoms: 'Mệt mỏi, hắt hơi, viêm mũi theo mùa 4 ngày',
    checkedInAt: null,
    completedAt: null,
    hasMedicalRecord: false,
    isLockedAfter24h: false,
    patient: {
      id: 2,
      patientCode: 'PAT-20261201-0002',
      fullName: 'Trần Ngọc Linh',
      phone: '0913000002',
      dateOfBirth: '1996-11-22',
      age: 30,
      gender: 'FEMALE',
      bloodType: 'A+',
      allergies: 'Không ghi nhận dị ứng thuốc',
      chronicConditions: 'Viêm mũi dị ứng theo mùa',
    },
  },
  {
    id: 4004,
    appointmentCode: `APT-${tomorrowISO.replace(/-/g, '')}-0001`,
    status: 'CONFIRMED',
    queueNumber: null,
    slotDate: tomorrowISO,
    startTime: '09:00',
    endTime: '09:30',
    roomNumber: 'P.101',
    doctorId: 1,
    doctorName: 'BS.CKII Nguyễn Văn An',
    specialtyName: 'Nội Tổng quát',
    symptoms: 'Khám sức khỏe tổng quát định kỳ',
    checkedInAt: null,
    completedAt: null,
    hasMedicalRecord: false,
    isLockedAfter24h: false,
    patient: {
      id: 2,
      patientCode: 'PAT-20261201-0002',
      fullName: 'Trần Ngọc Linh',
      phone: '0913000002',
      dateOfBirth: '1996-11-22',
      age: 30,
      gender: 'FEMALE',
      bloodType: 'A+',
      allergies: 'Không ghi nhận dị ứng thuốc',
      chronicConditions: 'Viêm mũi dị ứng theo mùa',
    },
  },
  {
    id: 4005,
    appointmentCode: 'APT-20261205-0001',
    status: 'COMPLETED',
    queueNumber: 1,
    slotDate: '2026-12-05',
    startTime: '08:00',
    endTime: '08:30',
    roomNumber: 'P.101',
    doctorId: 1,
    doctorName: 'BS.CKII Nguyễn Văn An',
    specialtyName: 'Nội Tổng quát',
    symptoms: 'Đau đầu âm ỉ buổi sáng, huyết áp đo tại nhà 145/90 mmHg',
    checkedInAt: '2026-12-05T07:50:00+07:00',
    completedAt: '2026-12-05T08:25:00+07:00',
    hasMedicalRecord: true,
    isLockedAfter24h: true,
    patient: {
      id: 1,
      patientCode: 'PAT-20261201-0001',
      fullName: 'Nguyễn Minh Khôi',
      phone: '0913000001',
      dateOfBirth: '1988-05-14',
      age: 38,
      gender: 'MALE',
      bloodType: 'O+',
      allergies: 'Dị ứng Penicillin (phát ban), dị ứng hải sản vỏ cứng',
      chronicConditions: 'Tăng huyết áp độ 1 (đang theo dõi định kỳ)',
    },
  },
];

let fallbackMedicalRecords: DoctorMedicalRecord[] = [
  {
    id: 5001,
    appointmentId: 4005,
    appointmentCode: 'APT-20261205-0001',
    patientId: 1,
    doctorId: 1,
    doctorName: 'BS.CKII Nguyễn Văn An',
    specialtyName: 'Nội Tổng quát',
    visitDate: '2026-12-05',
    chiefComplaint: 'Đau đầu nhẹ buổi sáng, tăng huyết áp nhẹ',
    vitalSigns: 'HA: 142/88 mmHg | Mạch: 78 lần/phút | Nhiệt độ: 36.6°C | SpO2: 98%',
    diagnosis: 'Tăng huyết áp vô căn độ 1',
    icd10Code: 'I10',
    labResults: 'Điện tâm đồ nhịp xoang đều; đường huyết đói 5.4 mmol/L',
    doctorNotes: 'Theo dõi huyết áp sáng/tối hàng ngày, giảm muối dưới 5g/ngày, tái khám sau 4 tuần.',
    addendumNotes: null,
    followUpDate: '2027-01-02',
    isLockedAfter24h: true,
    createdAt: '2026-12-05T08:20:00+07:00',
    updatedAt: '2026-12-05T08:20:00+07:00',
    prescriptions: [
      {
        id: 7001,
        medicineName: 'Amlodipine 5mg',
        dosage: '1 viên (5mg)',
        frequency: '1 lần/ngày (buổi sáng)',
        durationDays: 30,
        instructions: 'Uống sau ăn sáng, không tự ý ngưng thuốc',
      },
      {
        id: 7002,
        medicineName: 'Paracetamol 500mg',
        dosage: '1 viên (500mg)',
        frequency: 'Khi đau đầu (cách nhau >= 6 giờ)',
        durationDays: 5,
        instructions: 'Tối đa 4 viên/ngày, uống sau ăn',
      },
    ],
  },
];

let fallbackDoctorLeaves: DoctorLeaveItem[] = [];
const summaryCacheByPatient = new Map<number, MedicalRecordSummaryResponse>();
let nextRecordId = 5100;
let nextPrescriptionId = 7100;
let nextLeaveId = 900;

export function getFallbackDoctorAppointments(
  filter?: DoctorAppointmentFilter,
): DoctorAppointmentItem[] {
  let list = [...fallbackDoctorAppointments];

  if (filter?.date) {
    list = list.filter((item) => item.slotDate === filter.date);
  }
  if (filter?.status && filter.status !== 'ALL') {
    list = list.filter((item) => item.status === filter.status);
  }
  if (filter?.keyword?.trim()) {
    const kw = filter.keyword.trim().toLowerCase();
    list = list.filter(
      (item) =>
        item.appointmentCode.toLowerCase().includes(kw) ||
        item.patient.fullName.toLowerCase().includes(kw) ||
        item.patient.patientCode.toLowerCase().includes(kw) ||
        item.patient.phone.toLowerCase().includes(kw),
    );
  }

  const statusPriority: Record<string, number> = {
    CHECKED_IN: 0,
    CONFIRMED: 1,
    PENDING: 2,
    COMPLETED: 3,
    NO_SHOW: 4,
    CANCELLED: 5,
    REJECTED: 6,
  };

  return list.sort((a, b) => {
    const prioDiff = (statusPriority[a.status] ?? 9) - (statusPriority[b.status] ?? 9);
    if (prioDiff !== 0) return prioDiff;
    if (a.status === 'CHECKED_IN' && b.status === 'CHECKED_IN') {
      return (a.queueNumber ?? 999) - (b.queueNumber ?? 999);
    }
    const dtA = `${a.slotDate}T${formatSlotTime(a.startTime)}`;
    const dtB = `${b.slotDate}T${formatSlotTime(b.startTime)}`;
    return dtA.localeCompare(dtB);
  });
}

export function getFallbackDoctorAppointmentById(appointmentId: number): DoctorAppointmentItem {
  const found = fallbackDoctorAppointments.find((item) => item.id === appointmentId);
  if (!found) {
    throw makeBusinessAxiosError(404, 'APPOINTMENT_NOT_FOUND', 'Không tìm thấy thông tin buổi khám.');
  }
  return found;
}

export function getFallbackMedicalRecordByAppointment(
  appointmentId: number,
): DoctorMedicalRecord | null {
  return fallbackMedicalRecords.find((item) => item.appointmentId === appointmentId) ?? null;
}

export function getFallbackPatientMedicalHistory(patientId: number): DoctorMedicalRecord[] {
  return fallbackMedicalRecords
    .filter((item) => item.patientId === patientId)
    .sort((a, b) => b.visitDate.localeCompare(a.visitDate));
}

export function saveFallbackMedicalRecord(
  appointmentId: number,
  payload: SaveMedicalRecordRequest,
): DoctorMedicalRecord {
  const appointment = getFallbackDoctorAppointmentById(appointmentId);

  if (appointment.status !== 'CHECKED_IN' && appointment.status !== 'COMPLETED') {
    throw makeBusinessAxiosError(
      400,
      'APPOINTMENT_NOT_CHECKED_IN',
      'Chỉ có thể tạo hoặc cập nhật hồ sơ bệnh án khi bệnh nhân đã Check-in (BR-17).',
    );
  }

  if (appointment.isLockedAfter24h) {
    throw makeBusinessAxiosError(
      403,
      'EMR_LOCKED_AFTER_24H',
      'Hồ sơ bệnh án đã khóa chỉnh sửa trực tiếp sau 24 giờ hoàn thành khám. Vui lòng sử dụng Ghi chú bổ sung (Addendum) theo BR-17.',
    );
  }

  const existing = getFallbackMedicalRecordByAppointment(appointmentId);
  const nowISO = new Date().toISOString();
  const mappedPrescriptions = payload.prescriptions.map((item) => {
    nextPrescriptionId += 1;
    return {
      id: nextPrescriptionId,
      medicineName: item.medicineName.trim(),
      dosage: item.dosage.trim(),
      frequency: item.frequency.trim(),
      durationDays: Number(item.durationDays),
      instructions: item.instructions?.trim() || null,
    };
  });

  let saved: DoctorMedicalRecord;
  if (existing) {
    saved = {
      ...existing,
      chiefComplaint: payload.chiefComplaint.trim(),
      vitalSigns: payload.vitalSigns?.trim() || null,
      diagnosis: payload.diagnosis.trim(),
      icd10Code: payload.icd10Code?.trim() || null,
      labResults: payload.labResults?.trim() || null,
      doctorNotes: payload.doctorNotes?.trim() || null,
      followUpDate: payload.followUpDate?.trim() || null,
      prescriptions: mappedPrescriptions,
      updatedAt: nowISO,
    };
    fallbackMedicalRecords = fallbackMedicalRecords.map((item) =>
      item.id === existing.id ? saved : item,
    );
  } else {
    nextRecordId += 1;
    saved = {
      id: nextRecordId,
      appointmentId: appointment.id,
      appointmentCode: appointment.appointmentCode,
      patientId: appointment.patient.id,
      doctorId: appointment.doctorId,
      doctorName: appointment.doctorName,
      specialtyName: appointment.specialtyName,
      visitDate: appointment.slotDate,
      chiefComplaint: payload.chiefComplaint.trim(),
      vitalSigns: payload.vitalSigns?.trim() || null,
      diagnosis: payload.diagnosis.trim(),
      icd10Code: payload.icd10Code?.trim() || null,
      labResults: payload.labResults?.trim() || null,
      doctorNotes: payload.doctorNotes?.trim() || null,
      addendumNotes: null,
      followUpDate: payload.followUpDate?.trim() || null,
      isLockedAfter24h: false,
      createdAt: nowISO,
      updatedAt: nowISO,
      prescriptions: mappedPrescriptions,
    };
    fallbackMedicalRecords = [saved, ...fallbackMedicalRecords];
  }

  fallbackDoctorAppointments = fallbackDoctorAppointments.map((item) =>
    item.id === appointmentId ? { ...item, hasMedicalRecord: true } : item,
  );

  // FR-EMR-01: Invalidate AI 2 summary cache của bệnh nhân khi có hồ sơ mới/cập nhật
  summaryCacheByPatient.delete(appointment.patient.id);

  return saved;
}

export function appendFallbackMedicalAddendum(
  appointmentId: number,
  payload: AppendAddendumRequest,
): DoctorMedicalRecord {
  const existing = getFallbackMedicalRecordByAppointment(appointmentId);
  if (!existing) {
    throw makeBusinessAxiosError(
      404,
      'MEDICAL_RECORD_NOT_FOUND',
      'Chưa tìm thấy hồ sơ bệnh án gốc để thêm ghi chú bổ sung.',
    );
  }

  const nowISO = new Date().toISOString();
  const stampedLine = `[${formatDateTimeVN(nowISO)}] ${payload.addendumNotes.trim()}`;
  const mergedAddendum = existing.addendumNotes
    ? `${existing.addendumNotes}\n${stampedLine}`
    : stampedLine;

  const updated: DoctorMedicalRecord = {
    ...existing,
    addendumNotes: mergedAddendum,
    updatedAt: nowISO,
  };

  fallbackMedicalRecords = fallbackMedicalRecords.map((item) =>
    item.id === existing.id ? updated : item,
  );
  summaryCacheByPatient.delete(existing.patientId);

  return updated;
}

export function completeFallbackDoctorAppointment(
  appointmentId: number,
): DoctorAppointmentItem {
  const appointment = getFallbackDoctorAppointmentById(appointmentId);
  if (appointment.status !== 'CHECKED_IN') {
    throw makeBusinessAxiosError(
      400,
      'INVALID_COMPLETE_STATUS',
      'Chỉ có thể hoàn thành buổi khám đang ở trạng thái Đã check-in (BR-14).',
    );
  }

  const record = getFallbackMedicalRecordByAppointment(appointmentId);
  if (!record || !record.diagnosis.trim()) {
    throw makeBusinessAxiosError(
      400,
      'EMR_REQUIRED_BEFORE_COMPLETE',
      'Vui lòng lưu hồ sơ bệnh án (có chẩn đoán) trước khi hoàn thành buổi khám (FR-APT-03 E1).',
    );
  }

  const updated: DoctorAppointmentItem = {
    ...appointment,
    status: 'COMPLETED',
    completedAt: new Date().toISOString(),
    hasMedicalRecord: true,
  };

  fallbackDoctorAppointments = fallbackDoctorAppointments.map((item) =>
    item.id === appointmentId ? updated : item,
  );
  return updated;
}

export function getFallbackDoctorLeaves(): DoctorLeaveItem[] {
  return [...fallbackDoctorLeaves];
}

export function createFallbackDoctorLeave(
  payload: CreateDoctorLeaveRequest,
): DoctorLeaveItem {
  const startDate = payload.startDateTime.slice(0, 10);
  const startClock = payload.startDateTime.slice(11, 16);
  const endDate = payload.endDateTime.slice(0, 10);
  const endClock = payload.endDateTime.slice(11, 16);

  const overlappingCheckedIn = fallbackDoctorAppointments.find((appt) => {
    if (appt.status !== 'CHECKED_IN') return false;
    const apptStart = `${appt.slotDate}T${formatSlotTime(appt.startTime)}`;
    const apptEnd = `${appt.slotDate}T${formatSlotTime(appt.endTime)}`;
    return apptStart < `${endDate}T${endClock}` && apptEnd > `${startDate}T${startClock}`;
  });

  if (overlappingCheckedIn) {
    throw makeBusinessAxiosError(
      400,
      'CANNOT_LEAVE_DURING_CHECKED_IN_SESSION',
      `Không thể khóa ca nghỉ vì đang có lịch khám ${overlappingCheckedIn.appointmentCode} ở trạng thái Đã check-in (FR-SCH-02 E2).`,
    );
  }

  const affectedCount = fallbackDoctorAppointments.filter((appt) => {
    if (appt.status !== 'PENDING' && appt.status !== 'CONFIRMED') return false;
    const apptStart = `${appt.slotDate}T${formatSlotTime(appt.startTime)}`;
    const apptEnd = `${appt.slotDate}T${formatSlotTime(appt.endTime)}`;
    return apptStart < `${endDate}T${endClock}` && apptEnd > `${startDate}T${startClock}`;
  }).length;

  nextLeaveId += 1;
  const created: DoctorLeaveItem = {
    id: nextLeaveId,
    leaveType: payload.leaveType,
    startDateTime: `${payload.startDateTime}:00+07:00`,
    endDateTime: `${payload.endDateTime}:00+07:00`,
    reason: payload.reason.trim(),
    status: payload.leaveType === 'EMERGENCY' ? 'APPROVED' : 'PENDING',
    affectedAppointmentCount: affectedCount,
    createdAt: new Date().toISOString(),
  };

  fallbackDoctorLeaves = [created, ...fallbackDoctorLeaves];
  return created;
}

export function buildFallbackRecordSummary(
  appointmentId: number,
  forceRefresh = false,
): MedicalRecordSummaryResponse {
  const appointment = getFallbackDoctorAppointmentById(appointmentId);
  if (
    appointment.status !== 'CONFIRMED' &&
    appointment.status !== 'CHECKED_IN' &&
    appointment.status !== 'COMPLETED'
  ) {
    throw makeBusinessAxiosError(
      403,
      'AI2_FORBIDDEN_STATUS',
      'Chỉ được kích hoạt AI tóm tắt bệnh án cho lịch khám CONFIRMED, CHECKED_IN hoặc COMPLETED (BR-23).',
    );
  }

  const patient = appointment.patient;
  if (!forceRefresh) {
    const cached = summaryCacheByPatient.get(patient.id);
    if (cached) {
      return {
        ...cached,
        fromCache: true,
      };
    }
  }

  const records = getFallbackPatientMedicalHistory(patient.id).slice(0, 10);
  const genderLabel =
    patient.gender === 'MALE' ? 'nam' : patient.gender === 'FEMALE' ? 'nữ' : 'khác';
  const ageText = patient.age ? `${patient.age} tuổi` : 'chưa rõ tuổi';
  const rawAllergy = stripPii(patient.allergies?.trim() ?? '');
  const allergies =
    rawAllergy && !rawAllergy.toLowerCase().includes('không ghi nhận')
      ? rawAllergy
          .split(/[,;]+/)
          .map((s) => s.trim())
          .filter(Boolean)
      : [];

  const chronicConditions = stripPii(patient.chronicConditions?.trim() ?? '')
    .split(/[,;]+/)
    .map((s) => s.trim())
    .filter(Boolean);

  const recentMedications = records
    .flatMap((rec) =>
      rec.prescriptions.map((rx) => ({
        medicineName: rx.medicineName,
        dosage: `${rx.dosage} — ${rx.frequency}`,
        prescribedDate: rec.visitDate,
      })),
    )
    .slice(0, 6);

  const recentDiagnoses = records.slice(0, 5).map((rec) => ({
    visitDate: rec.visitDate,
    specialty: rec.specialtyName,
    diagnosis: stripPii(
      rec.icd10Code ? `${rec.diagnosis} (${rec.icd10Code})` : rec.diagnosis,
    ),
  }));

  const clinicalNotes: string[] = [];
  if (allergies.length > 0) {
    clinicalNotes.push(
      `Cần đặc biệt lưu ý tiền sử dị ứng (${allergies.join(', ')}) trước khi chỉ định thuốc.`,
    );
  }
  if (records.length === 0) {
    // FR-AI2-01 A1: Bệnh nhân khám lần đầu chưa có lịch sử bệnh án
    clinicalNotes.push(
      'Bệnh nhân khám lần đầu tại phòng khám, chưa có lịch sử bệnh án trước đó.',
    );
  } else {
    const latest = records[0];
    if (latest.followUpDate) {
      clinicalNotes.push(
        `Lần khám gần nhất (${latest.visitDate}) có lịch hẹn tái khám vào ${latest.followUpDate}.`,
      );
    }
    if (latest.vitalSigns) {
      clinicalNotes.push(`Sinh hiệu lần khám gần nhất: ${stripPii(latest.vitalSigns)}.`);
    }
  }

  // Tuyệt đối không đưa họ tên, SĐT, email hay mã bệnh nhân vào nội dung tóm tắt ẩn danh (BR-21)
  const overviewParts = [
    `Bệnh nhân ${genderLabel}, ${ageText}, nhóm máu ${patient.bloodType || 'UNKNOWN'}`,
    chronicConditions.length > 0
      ? `có bệnh lý nền: ${chronicConditions.join(', ')}`
      : 'chưa ghi nhận bệnh lý nền mạn tính',
    records.length > 0
      ? `đã có ${records.length} lần khám lưu trong hệ thống.`
      : 'khám lần đầu tại phòng khám.',
  ];

  const built: MedicalRecordSummaryResponse = {
    summaryId: `preview-ai2-${patient.id}-${Date.now().toString(36)}`,
    generatedAt: new Date().toISOString(),
    fromCache: false,
    patientOverview: overviewParts.join(', '),
    allergies,
    chronicConditions,
    recentMedications,
    recentDiagnoses,
    clinicalNotes,
    sourceRecordCount: records.length,
    disclaimer: MANDATORY_RECORD_SUMMARY_DISCLAIMER,
  };

  summaryCacheByPatient.set(patient.id, built);
  return built;
}
