import type { AppointmentStatus, Gender } from './patient';

export interface ReceptionistPatientItem {
  id: number;
  userId?: number | null;
  patientCode: string;
  fullName: string;
  phone: string;
  email?: string | null;
  dateOfBirth?: string | null; // YYYY-MM-DD
  gender?: Gender | null;
  address?: string | null;
  isWalkIn: boolean;
  createdAt?: string;
}

export interface CreateWalkInPatientRequest {
  fullName: string;
  phone: string;
  dateOfBirth: string; // YYYY-MM-DD (bắt buộc theo FR-PAT-02)
  gender: Gender;
  email?: string;
  address?: string;
}

export interface UpdateAdminPatientRequest {
  fullName: string;
  phone: string;
  dateOfBirth?: string;
  gender?: Gender;
  address?: string;
}

export interface ReceptionistAppointmentItem {
  id: number;
  appointmentCode: string;
  status: AppointmentStatus;
  patientId: number;
  patientCode: string;
  patientName: string;
  patientPhone: string;
  isWalkIn?: boolean;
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
  cancelReason?: string | null;
  rejectReason?: string | null;
  confirmedAt?: string | null;
  checkedInAt?: string | null;
  checkInNote?: string | null;
  noShowNote?: string | null;
  createdAt: string;
}

export interface ReceptionistAppointmentFilter {
  date?: string; // YYYY-MM-DD hoặc '' (tất cả ngày)
  status?: AppointmentStatus | 'ALL';
  doctorId?: number;
  keyword?: string;
}

export interface RejectAppointmentRequest {
  rejectReason: string;
}

export interface CheckInAppointmentRequest {
  lateOverride?: boolean;
  note?: string;
}

export interface NoShowAppointmentRequest {
  note?: string;
}

export interface CreateWalkInAppointmentRequest {
  patientId: number;
  doctorId: number;
  timeSlotId: number;
  symptoms?: string;
}
