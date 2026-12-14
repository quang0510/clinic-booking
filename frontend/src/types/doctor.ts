import type { AppointmentStatus, BloodType, Gender, PrescriptionItem } from './patient';

export interface DoctorPatientSummary {
  id: number;
  patientCode: string;
  fullName: string;
  phone: string;
  dateOfBirth?: string | null; // YYYY-MM-DD
  age?: number | null;
  gender?: Gender | null;
  bloodType: BloodType;
  allergies?: string | null;
  chronicConditions?: string | null;
}

export interface DoctorAppointmentItem {
  id: number;
  appointmentCode: string;
  status: AppointmentStatus;
  queueNumber?: number | null;
  slotDate: string; // YYYY-MM-DD
  startTime: string; // HH:mm hoặc HH:mm:ss
  endTime: string; // HH:mm hoặc HH:mm:ss
  roomNumber: string;
  doctorId: number;
  doctorName: string;
  specialtyName: string;
  symptoms?: string | null;
  checkedInAt?: string | null;
  completedAt?: string | null;
  hasMedicalRecord: boolean;
  isLockedAfter24h: boolean;
  patient: DoctorPatientSummary;
}

export interface DoctorAppointmentFilter {
  date?: string; // YYYY-MM-DD hoặc '' (tất cả ngày)
  status?: AppointmentStatus | 'ALL';
  keyword?: string;
}

export interface PrescriptionDraftItem {
  medicineName: string;
  dosage: string;
  frequency: string;
  durationDays: number;
  instructions?: string;
}

export interface SaveMedicalRecordRequest {
  chiefComplaint: string;
  vitalSigns?: string;
  diagnosis: string;
  icd10Code?: string;
  labResults?: string;
  doctorNotes?: string;
  followUpDate?: string;
  prescriptions: PrescriptionDraftItem[];
}

export interface AppendAddendumRequest {
  addendumNotes: string;
}

export interface DoctorMedicalRecord {
  id: number;
  appointmentId: number;
  appointmentCode?: string;
  patientId: number;
  doctorId: number;
  doctorName: string;
  specialtyName: string;
  visitDate: string; // YYYY-MM-DD
  chiefComplaint: string;
  vitalSigns?: string | null;
  diagnosis: string;
  icd10Code?: string | null;
  labResults?: string | null;
  doctorNotes?: string | null;
  addendumNotes?: string | null;
  followUpDate?: string | null;
  isLockedAfter24h: boolean;
  createdAt: string;
  updatedAt: string;
  prescriptions: PrescriptionItem[];
}

export type LeaveType = 'PLANNED' | 'EMERGENCY';
export type LeaveStatus = 'PENDING' | 'APPROVED' | 'REJECTED';

export interface CreateDoctorLeaveRequest {
  leaveType: LeaveType;
  startDateTime: string; // YYYY-MM-DDTHH:mm
  endDateTime: string; // YYYY-MM-DDTHH:mm
  reason: string;
}

export interface DoctorLeaveItem {
  id: number;
  leaveType: LeaveType;
  startDateTime: string;
  endDateTime: string;
  reason: string;
  status: LeaveStatus;
  affectedAppointmentCount: number;
  createdAt: string;
}
