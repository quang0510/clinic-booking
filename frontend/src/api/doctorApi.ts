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
  SaveMedicalRecordRequest,
} from '../types/doctor';
import { httpClient } from './httpClient';

interface PageLike<T> {
  content?: T[];
}

function unwrapList<T>(raw: T[] | PageLike<T>): T[] {
  if (Array.isArray(raw)) return raw;
  if (raw && Array.isArray(raw.content)) return raw.content;
  return [];
}

function shouldUseDoctorFallback(error: unknown): boolean {
  if (!axios.isAxiosError(error)) return false;
  if (!error.response) return true;
  const status = error.response.status;
  return status === 404 || status === 405 || status === 501;
}

export const doctorApi = {
  async getAppointments(
    filter?: DoctorAppointmentFilter,
  ): Promise<DataResult<DoctorAppointmentItem[]>> {
    try {
      const params: Record<string, string> = {};
      if (filter?.date) params.date = filter.date;
      if (filter?.status && filter.status !== 'ALL') params.status = filter.status;
      if (filter?.keyword?.trim()) params.keyword = filter.keyword.trim();

      const { data } = await httpClient.get<
        DoctorAppointmentItem[] | PageLike<DoctorAppointmentItem>
      >('/appointments', { params });
      return { data: unwrapList(data), isFallback: false };
    } catch (error) {
      if (shouldUseDoctorFallback(error)) {
        return { data: getFallbackDoctorAppointments(filter), isFallback: true };
      }
      throw error;
    }
  },

  async getAppointmentDetail(appointmentId: number): Promise<DataResult<DoctorAppointmentItem>> {
    try {
      const { data } = await httpClient.get<DoctorAppointmentItem>(
        `/appointments/${appointmentId}`,
      );
      return { data, isFallback: false };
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
      const { data } = await httpClient.patch<DoctorAppointmentItem>(
        `/appointments/${appointmentId}/complete`,
      );
      return { data, isFallback: false };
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
      >(`/patients/${patientId}/medical-records`);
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
