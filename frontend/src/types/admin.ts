import type { Role } from './auth';
import type { DoctorStatus, Specialty, TimeSlot } from './clinic';
import type { LeaveStatus, LeaveType } from './doctor';

export type UserStatus = 'ACTIVE' | 'INACTIVE';
export type StaffRole = 'DOCTOR' | 'RECEPTIONIST' | 'ADMIN';

export interface AdminUserItem {
  id: number;
  fullName: string;
  email: string;
  phone: string;
  role: Role;
  status: UserStatus;
  lockedUntil?: string | null;
  lastLoginAt?: string | null;
  createdAt: string;
}

export interface AdminUserFilter {
  role?: Role | 'ALL';
  status?: UserStatus | 'ALL';
  keyword?: string;
}

export interface CreateStaffUserPayload {
  fullName: string;
  email: string;
  phone: string;
  role: StaffRole;
  password?: string;
}

export interface UpdateUserStatusPayload {
  status: UserStatus;
}

export interface UpdateUserRolePayload {
  role: StaffRole;
}

export interface AdminSpecialtyItem extends Specialty {
  doctorCount: number;
  upcomingAppointmentCount: number;
}

export interface SaveSpecialtyPayload {
  code: string;
  name: string;
  description: string;
}

export interface UpdateSpecialtyStatusPayload {
  isActive: boolean;
}

export interface AdminDoctorItem {
  id: number;
  userId: number;
  userEmail: string;
  userPhone?: string;
  fullName: string;
  title: string;
  specialtyId: number;
  specialtyCode: string;
  specialtyName: string;
  licenseNumber: string;
  yearsOfExperience: number;
  consultationFee: number;
  roomNumber: string;
  bio: string;
  status: DoctorStatus;
}

export interface SaveDoctorProfilePayload {
  userId: number;
  specialtyId: number;
  title: string;
  licenseNumber: string;
  yearsOfExperience: number;
  consultationFee: number;
  roomNumber?: string;
  bio?: string;
  status?: DoctorStatus;
}

export type SlotDurationOption = 15 | 20 | 30 | 45 | 60;

export interface DoctorScheduleItem {
  id: number;
  doctorId: number;
  doctorName: string;
  specialtyName: string;
  roomNumber: string;
  workDate: string; // YYYY-MM-DD
  startTime: string; // HH:mm
  endTime: string; // HH:mm
  slotDurationMinutes: SlotDurationOption;
  maxPatientsPerSlot: number; // 1..3
  generatedSlotCount: number;
  availableSlotCount: number;
  bookedSlotCount: number;
  blockedSlotCount: number;
  slots: TimeSlot[];
}

export interface CreateDoctorSchedulePayload {
  doctorId: number;
  mode?: 'SINGLE' | 'RANGE';
  workDate: string; // YYYY-MM-DD (hoặc fromDate khi mode === 'RANGE')
  toDate?: string; // YYYY-MM-DD khi mode === 'RANGE'
  daysOfWeek?: number[]; // 0 (CN) .. 6 (T7) khi mode === 'RANGE'
  startTime: string; // HH:mm
  endTime: string; // HH:mm
  slotDurationMinutes: SlotDurationOption;
  maxPatientsPerSlot: number; // 1..3
}

export interface CreateDoctorScheduleResult {
  schedules: DoctorScheduleItem[];
  totalGeneratedSlots: number;
}

export interface AdminDoctorLeaveItem {
  id: number;
  doctorId: number;
  doctorName: string;
  specialtyName: string;
  leaveType: LeaveType;
  startDateTime: string; // ISO-8601 hoặc YYYY-MM-DDTHH:mm
  endDateTime: string;
  reason: string;
  status: LeaveStatus;
  affectedAppointmentCount: number;
  affectedAppointmentCodes?: string[];
  blockedSlotCount?: number;
  approvedByName?: string | null;
  createdAt: string;
}

export interface CreateAdminDoctorLeavePayload {
  doctorId: number;
  leaveType: LeaveType;
  startDateTime: string;
  endDateTime: string;
  reason: string;
}
