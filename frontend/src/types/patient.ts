export type AppointmentStatus =
  | 'PENDING'
  | 'CONFIRMED'
  | 'REJECTED'
  | 'CHECKED_IN'
  | 'COMPLETED'
  | 'CANCELLED'
  | 'NO_SHOW';

export const APPOINTMENT_STATUS_LABELS: Record<AppointmentStatus, string> = {
  PENDING: 'Chờ xác nhận',
  CONFIRMED: 'Đã xác nhận',
  REJECTED: 'Từ chối',
  CHECKED_IN: 'Đã check-in',
  COMPLETED: 'Hoàn thành khám',
  CANCELLED: 'Đã hủy',
  NO_SHOW: 'Vắng mặt (No-show)',
};

export interface CreateAppointmentRequest {
  doctorId: number;
  timeSlotId: number;
  symptoms?: string;
  aiSessionId?: string;
}

export interface CancelAppointmentRequest {
  cancelReason: string;
}

export interface RescheduleAppointmentRequest {
  newTimeSlotId: number;
  reason?: string;
}

export interface AppointmentItem {
  id: number;
  appointmentCode: string;
  status: AppointmentStatus;
  doctorId: number;
  doctorName: string;
  doctorTitle?: string;
  specialtyId?: number;
  specialtyName: string;
  roomNumber: string;
  consultationFee?: number;
  timeSlotId: number;
  slotDate: string; // YYYY-MM-DD
  startTime: string; // HH:mm hoặc HH:mm:ss
  endTime: string; // HH:mm hoặc HH:mm:ss
  symptoms?: string | null;
  queueNumber?: number | null;
  rescheduleCount: number;
  requiresReschedule: boolean;
  canCancel: boolean;
  canReschedule: boolean;
  actionBlockedReason?: string | null;
  cancelReason?: string | null;
  rejectReason?: string | null;
  hasMedicalRecord?: boolean;
  aiSessionId?: string | null;
  createdAt: string;
}

export interface PrescriptionItem {
  id: number;
  medicineName: string;
  dosage: string;
  frequency: string;
  durationDays: number;
  instructions?: string | null;
}

export interface MedicalRecordDetail {
  id: number;
  appointmentId: number;
  appointmentCode?: string;
  visitDate: string; // YYYY-MM-DD
  doctorName: string;
  specialtyName: string;
  chiefComplaint: string;
  vitalSigns?: string | null;
  diagnosis: string;
  icd10Code?: string | null;
  labResults?: string | null;
  doctorNotes?: string | null;
  addendumNotes?: string | null;
  followUpDate?: string | null;
  prescriptions: PrescriptionItem[];
}

export type Gender = 'MALE' | 'FEMALE' | 'OTHER';

export type BloodType =
  | 'A+'
  | 'A-'
  | 'B+'
  | 'B-'
  | 'AB+'
  | 'AB-'
  | 'O+'
  | 'O-'
  | 'UNKNOWN';

export interface PatientProfile {
  id: number;
  patientCode: string;
  fullName: string;
  email: string;
  phone: string;
  dateOfBirth: string; // YYYY-MM-DD hoặc ''
  gender: Gender;
  address: string;
  bloodType: BloodType;
  allergies: string;
  chronicConditions: string;
  emergencyContactName: string;
  emergencyContactPhone: string;
}

export interface UpdatePatientProfileRequest {
  fullName: string;
  phone: string;
  dateOfBirth: string;
  gender: Gender;
  address: string;
  bloodType: BloodType;
  allergies: string;
  chronicConditions: string;
  emergencyContactName: string;
  emergencyContactPhone: string;
}

export interface ChangePasswordPayload {
  currentPassword: string;
  newPassword: string;
  confirmPassword: string;
}

export interface MessageResponse {
  message: string;
}

export interface NotificationItem {
  id: number;
  type: string;
  title: string;
  message: string;
  appointmentId?: number | null;
  referenceId?: number | null;
  isRead: boolean;
  createdAt: string;
}

export interface NotificationListResponse {
  unreadCount: number;
  items: NotificationItem[];
}
