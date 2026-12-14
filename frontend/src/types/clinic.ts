export interface Specialty {
  id: number;
  code: string;
  name: string;
  description: string;
  isActive: boolean;
}

export type DoctorStatus = 'ACTIVE' | 'ON_LEAVE' | 'INACTIVE';

export interface DoctorSummary {
  id: number;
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
  avatarUrl?: string | null;
  availableSlotsCount?: number;
}

export type TimeSlotStatus = 'AVAILABLE' | 'FULL' | 'BLOCKED';

export interface TimeSlot {
  id: number;
  doctorId: number;
  slotDate: string; // YYYY-MM-DD
  startTime: string; // HH:mm:ss hoặc HH:mm
  endTime: string; // HH:mm:ss hoặc HH:mm
  maxPatients: number;
  bookedCount: number;
  status: TimeSlotStatus;
}

export interface DoctorSearchParams {
  specialtyId?: number;
  keyword?: string;
  date?: string; // YYYY-MM-DD
}

export interface DataResult<T> {
  data: T;
  isFallback: boolean;
}
