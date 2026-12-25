import axios from 'axios';
import {
  appendFallbackMedicalAddendum,
  completeFallbackDoctorAppointment,
  createFallbackDoctorLeave,
  getFallbackDoctorAppointmentById,
  getFallbackDoctorAppointments,
  getFallbackDoctorLeaves,
  getFallbackMedicalRecordByAppointment,
  getFallbackPatientMedicalHistory,
  saveFallbackMedicalRecord,
} from '../data/fallbackDoctorData';
import type { DataResult } from '../types/clinic';
import type {
  AppendAddendumRequest,
  CreateDoctorLeaveRequest,
  DoctorAppointmentFilter,
  DoctorAppointmentItem,
  DoctorLeaveItem,
  DoctorMedicalRecord,
  DoctorPatientSummary,
  SaveMedicalRecordRequest,
} from '../types/doctor';
import { httpClient } from './httpClient';

interface PageLike<T> {
  content?: T[];
}

interface RawAppointmentWithFlatPatient extends Partial<DoctorAppointmentItem> {
  patientId?: number;
  patientCode?: string;
  patientName?: string;
  patientPhone?: string;
}

function unwrapList<T>(raw: T[] | PageLike<T>): T[] {
  if (Array.isArray(raw)) return raw;
  if (raw && Array.isArray(raw.content)) return raw.content;
  return [];
}

function normalizeDoctorAppointment(raw: RawAppointmentWithFlatPatient): DoctorAppointmentItem {
  const existingPatient = raw.patient;
  const normalizedPatient: DoctorPatientSummary = existingPatient
    ? {
        id: existingPatient.id,
        patientCode: existingPatient.patientCode ?? '',
        fullName: existingPatient.fullName ?? '',
        phone: existingPatient.phone ?? '',
        dateOfBirth: existingPatient.dateOfBirth ?? null,
        age: existingPatient.age ?? null,
        gender: existingPatient.gender ?? null,
        bloodType: existingPatient.bloodType ?? 'UNKNOWN',
        allergies: existingPatient.allergies ?? null,
        chronicConditions: existingPatient.chronicConditions ?? null,
      }
    : {
        id: raw.patientId ?? 0,
        patientCode: raw.patientCode ?? '',
        fullName: raw.patientName ?? 'Bệnh nhân',
        phone: raw.patientPhone ?? '',
        dateOfBirth: null,
        age: null,
        gender: null,
        bloodType: 'UNKNOWN',
        allergies: null,
        chronicConditions: null,
      };

  return {
    ...(raw as DoctorAppointmentItem),
    roomNumber: raw.roomNumber ?? 'Đang cập nhật',
    hasMedicalRecord: Boolean(raw.hasMedicalRecord),
    isLockedAfter24h: Boolean(raw.isLockedAfter24h),
    patient: normalizedPatient,
  };
}

function shouldUseDoctorFallback(error: unknown): boolean {
  if (!axios.isAxiosError(error)) return false;
  if (!error.response) return true;
  return error.response.status === 501;
}

export const doctorApi = {
  async getAppointments(
    filter?: DoctorAppointmentFilter,
  ): Promise<DataResult<DoctorAppointmentItem[]>> {
    try {
      const params: Record<string, string | number> = { page: 0, size: 100 };
      if (filter?.date) params.date = filter.date;
      if (filter?.status && filter.status !== 'ALL') params.status = filter.status;
      if (filter?.keyword?.trim()) params.keyword = filter.keyword.trim();

      const { data } = await httpClient.get<
        RawAppointmentWithFlatPatient[] | PageLike<RawAppointmentWithFlatPatient>
      >('/appointments', { params });
      return {
        data: unwrapList(data).map(normalizeDoctorAppointment),
        isFallback: false,
      };
    } catch (error) {
      if (shouldUseDoctorFallback(error)) {
        return { data: getFallbackDoctorAppointments(filter), isFallback: true };
      }
      throw error;
    }
  },

  async getAppointmentDetail(appointmentId: number): Promise<DataResult<DoctorAppointmentItem>> {
    try {
      const { data } = await httpClient.get<RawAppointmentWithFlatPatient>(
        `/appointments/${appointmentId}`,
      );
      return { data: normalizeDoctorAppointment(data), isFallback: false };
    } catch (error) {
      if (shouldUseDoctorFallback(error)) {
        return { data: getFallbackDoctorAppointmentById(appointmentId), isFallback: true };
      }
      throw error;
    }
  },

  async getMedicalRecordByAppointment(
    appointmentId: number,
  ): Promise<DataResult<DoctorMedicalRecord | null>> {
    try {
      const { data } = await httpClient.get<DoctorMedicalRecord>(
        `/appointments/${appointmentId}/medical-record`,
      );
      return { data, isFallback: false };
    } catch (error) {
      // Ca khám mới chưa lập bệnh án trả 404 từ Backend -> trả null hợp lệ (KHÔNG fallback dữ liệu giả)
      if (axios.isAxiosError(error) && error.response?.status === 404) {
        return { data: null, isFallback: false };
      }
      if (shouldUseDoctorFallback(error)) {
        return {
          data: getFallbackMedicalRecordByAppointment(appointmentId),
          isFallback: true,
        };
      }
      throw error;
    }
  },

  async saveMedicalRecord(
    appointmentId: number,
    payload: SaveMedicalRecordRequest,
    isUpdate = false,
  ): Promise<DataResult<DoctorMedicalRecord>> {
    try {
      const response = isUpdate
        ? await httpClient.put<DoctorMedicalRecord>(
            `/appointments/${appointmentId}/medical-record`,
            payload,
          )
        : await httpClient.post<DoctorMedicalRecord>(
            `/appointments/${appointmentId}/medical-record`,
            payload,
          );
      return { data: response.data, isFallback: false };
    } catch (error) {
      if (shouldUseDoctorFallback(error)) {
        return {
          data: saveFallbackMedicalRecord(appointmentId, payload),
          isFallback: true,
        };
      }
      throw error;
    }
  },

  async appendAddendum(
    appointmentId: number,
    payload: AppendAddendumRequest,
  ): Promise<DataResult<DoctorMedicalRecord>> {
    try {
      const { data } = await httpClient.patch<DoctorMedicalRecord>(
        `/appointments/${appointmentId}/medical-record/addendum`,
        payload,
      );
      return { data, isFallback: false };
    } catch (error) {
      if (shouldUseDoctorFallback(error)) {
        return {
          data: appendFallbackMedicalAddendum(appointmentId, payload),
          isFallback: true,
        };
      }
      throw error;
    }
  },

  async completeAppointment(appointmentId: number): Promise<DataResult<DoctorAppointmentItem>> {
    try {
      const { data } = await httpClient.patch<RawAppointmentWithFlatPatient>(
        `/appointments/${appointmentId}/complete`,
      );
      return { data: normalizeDoctorAppointment(data), isFallback: false };
    } catch (error) {
      if (shouldUseDoctorFallback(error)) {
        return {
          data: completeFallbackDoctorAppointment(appointmentId),
          isFallback: true,
        };
      }
      throw error;
    }
  },

  async getPatientMedicalHistory(patientId: number): Promise<DataResult<DoctorMedicalRecord[]>> {
    try {
      const { data } = await httpClient.get<
        DoctorMedicalRecord[] | PageLike<DoctorMedicalRecord>
      >(`/patients/${patientId}/medical-records`, { params: { page: 0, size: 100 } });
      return { data: unwrapList(data), isFallback: false };
    } catch (error) {
      if (shouldUseDoctorFallback(error)) {
        return {
          data: getFallbackPatientMedicalHistory(patientId),
          isFallback: true,
        };
      }
      throw error;
    }
  },

  async getMyLeaves(): Promise<DataResult<DoctorLeaveItem[]>> {
    try {
      const { data } = await httpClient.get<DoctorLeaveItem[] | PageLike<DoctorLeaveItem>>(
        '/doctor-leaves',
      );
      return { data: unwrapList(data), isFallback: false };
    } catch (error) {
      if (shouldUseDoctorFallback(error)) {
        return { data: getFallbackDoctorLeaves(), isFallback: true };
      }
      throw error;
    }
  },

  async requestLeave(payload: CreateDoctorLeaveRequest): Promise<DataResult<DoctorLeaveItem>> {
    try {
      const { data } = await httpClient.post<DoctorLeaveItem>('/doctor-leaves', payload);
      return { data, isFallback: false };
    } catch (error) {
      if (shouldUseDoctorFallback(error)) {
        return { data: createFallbackDoctorLeave(payload), isFallback: true };
      }
      throw error;
    }
  },
};
