import axios from 'axios';
import {
  cancelFallbackAppointment,
  createFallbackAppointment,
  getFallbackAppointments,
  getFallbackMedicalRecords,
  getFallbackPatientProfile,
  rescheduleFallbackAppointment,
  updateFallbackPatientProfile,
} from '../data/fallbackPatientData';
import type { DataResult } from '../types/clinic';
import type {
  AppointmentItem,
  AppointmentStatus,
  CancelAppointmentRequest,
  CreateAppointmentRequest,
  MedicalRecordDetail,
  PatientProfile,
  RescheduleAppointmentRequest,
  UpdatePatientProfileRequest,
} from '../types/patient';
import { httpClient } from './httpClient';

const UUID_REGEX = /^[0-9a-f]{8}-[0-9a-f]{4}-[1-5][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i;

function shouldUseFallback(error: unknown): boolean {
  if (!axios.isAxiosError(error)) return false;
  if (!error.response) return true;
  return error.response.status === 501;
}

function unwrapList<T>(raw: T[] | { content?: T[]; items?: T[] }): T[] {
  if (Array.isArray(raw)) return raw;
  if (Array.isArray(raw?.content)) return raw.content;
  if (Array.isArray(raw?.items)) return raw.items;
  return [];
}

export const patientApi = {
  async createAppointment(
    payload: CreateAppointmentRequest,
  ): Promise<DataResult<AppointmentItem>> {
    try {
      const body: Record<string, unknown> = {
        doctorId: payload.doctorId,
        timeSlotId: payload.timeSlotId,
      };
      if (payload.symptoms?.trim()) {
        body.symptoms = payload.symptoms.trim();
      }
      if (payload.aiSessionId?.trim() && UUID_REGEX.test(payload.aiSessionId.trim())) {
        body.aiSessionId = payload.aiSessionId.trim();
      }

      const { data } = await httpClient.post<AppointmentItem>('/appointments', body);
      return { data, isFallback: false };
    } catch (error) {
      if (shouldUseFallback(error)) {
        return { data: createFallbackAppointment(payload), isFallback: true };
      }
      throw error;
    }
  },

  async getMyAppointments(status?: AppointmentStatus): Promise<DataResult<AppointmentItem[]>> {
    try {
      const params: Record<string, string | number> = { page: 0, size: 100 };
      if (status) params.status = status;

      const { data } = await httpClient.get<
        AppointmentItem[] | { content?: AppointmentItem[]; items?: AppointmentItem[] }
      >('/appointments', { params });
      return { data: unwrapList(data), isFallback: false };
    } catch (error) {
      if (shouldUseFallback(error)) {
        const list = getFallbackAppointments();
        const filtered = status ? list.filter((item) => item.status === status) : list;
        return { data: filtered, isFallback: true };
      }
      throw error;
    }
  },

  async cancelAppointment(
    appointmentId: number,
    payload: CancelAppointmentRequest,
  ): Promise<DataResult<AppointmentItem>> {
    try {
      const { data } = await httpClient.patch<AppointmentItem>(
        `/appointments/${appointmentId}/cancel`,
        { cancelReason: payload.cancelReason.trim() },
      );
      return { data, isFallback: false };
    } catch (error) {
      if (shouldUseFallback(error)) {
        return {
          data: cancelFallbackAppointment(appointmentId, payload),
          isFallback: true,
        };
      }
      throw error;
    }
  },

  async rescheduleAppointment(
    appointmentId: number,
    payload: RescheduleAppointmentRequest,
  ): Promise<DataResult<AppointmentItem>> {
    try {
      const body: Record<string, unknown> = {
        newTimeSlotId: payload.newTimeSlotId,
      };
      if (payload.reason?.trim()) {
        body.reason = payload.reason.trim();
      }

      const { data } = await httpClient.patch<AppointmentItem>(
        `/appointments/${appointmentId}/reschedule`,
        body,
      );
      return { data, isFallback: false };
    } catch (error) {
      if (shouldUseFallback(error)) {
        return {
          data: rescheduleFallbackAppointment(appointmentId, payload),
          isFallback: true,
        };
      }
      throw error;
    }
  },

  async getMyProfile(): Promise<DataResult<PatientProfile>> {
    try {
      const { data } = await httpClient.get<PatientProfile>('/patients/me');
      return { data, isFallback: false };
    } catch (error) {
      if (shouldUseFallback(error)) {
        return { data: getFallbackPatientProfile(), isFallback: true };
      }
      throw error;
    }
  },

  async updateMyProfile(
    payload: UpdatePatientProfileRequest,
  ): Promise<DataResult<PatientProfile>> {
    try {
      const { data } = await httpClient.put<PatientProfile>('/patients/me', payload);
      return { data, isFallback: false };
    } catch (error) {
      if (shouldUseFallback(error)) {
        return { data: updateFallbackPatientProfile(payload), isFallback: true };
      }
      throw error;
    }
  },

  async getMyMedicalRecords(patientId?: number): Promise<DataResult<MedicalRecordDetail[]>> {
    try {
      const endpoint = patientId
        ? `/patients/${patientId}/medical-records`
        : '/patients/me/medical-records';
      const { data } = await httpClient.get<
        MedicalRecordDetail[] | { content?: MedicalRecordDetail[]; items?: MedicalRecordDetail[] }
      >(endpoint, { params: { page: 0, size: 100 } });
      return { data: unwrapList(data), isFallback: false };
    } catch (error) {
      if (shouldUseFallback(error)) {
        return { data: getFallbackMedicalRecords(), isFallback: true };
      }
      throw error;
    }
  },
};
