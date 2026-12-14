import axios from 'axios';
import {
  cancelFallbackReceptionAppointment,
  checkInFallbackReceptionAppointment,
  confirmFallbackReceptionAppointment,
  createFallbackWalkInAppointment,
  createFallbackWalkInPatient,
  getFallbackReceptionAppointments,
  markNoShowFallbackReceptionAppointment,
  rejectFallbackReceptionAppointment,
  rescheduleFallbackReceptionAppointment,
  searchFallbackReceptionPatients,
  updateFallbackReceptionPatient,
} from '../data/fallbackReceptionistData';
import type { DataResult } from '../types/clinic';
import type {
  CancelAppointmentRequest,
  RescheduleAppointmentRequest,
} from '../types/patient';
import type {
  CheckInAppointmentRequest,
  CreateWalkInAppointmentRequest,
  CreateWalkInPatientRequest,
  NoShowAppointmentRequest,
  ReceptionistAppointmentFilter,
  ReceptionistAppointmentItem,
  ReceptionistPatientItem,
  RejectAppointmentRequest,
  UpdateAdminPatientRequest,
} from '../types/receptionist';
import { httpClient } from './httpClient';

function shouldUseFallback(error: unknown): boolean {
  if (!axios.isAxiosError(error)) return false;
  if (!error.response) return true;
  const status = error.response.status;
  return status === 404 || status === 405 || status === 501;
}

function unwrapList<T>(raw: T[] | { content?: T[]; items?: T[] }): T[] {
  if (Array.isArray(raw)) return raw;
  if (Array.isArray(raw?.content)) return raw.content;
  if (Array.isArray(raw?.items)) return raw.items;
  return [];
}

export const receptionistApi = {
  async getAppointments(
    filter?: ReceptionistAppointmentFilter,
  ): Promise<DataResult<ReceptionistAppointmentItem[]>> {
    try {
      const params: Record<string, string | number> = {};
      if (filter?.date) params.date = filter.date;
      if (filter?.status && filter.status !== 'ALL') params.status = filter.status;
      if (filter?.doctorId) params.doctorId = filter.doctorId;
      if (filter?.keyword?.trim()) params.keyword = filter.keyword.trim();

      const { data } = await httpClient.get<
        | ReceptionistAppointmentItem[]
        | { content?: ReceptionistAppointmentItem[]; items?: ReceptionistAppointmentItem[] }
      >('/appointments', { params });
      return { data: unwrapList(data), isFallback: false };
    } catch (error) {
      if (shouldUseFallback(error)) {
        return { data: getFallbackReceptionAppointments(filter), isFallback: true };
      }
      throw error;
    }
  },

  async confirmAppointment(
    appointmentId: number,
  ): Promise<DataResult<ReceptionistAppointmentItem>> {
    try {
      const { data } = await httpClient.patch<ReceptionistAppointmentItem>(
        `/appointments/${appointmentId}/confirm`,
      );
      return { data, isFallback: false };
    } catch (error) {
      if (shouldUseFallback(error)) {
        return {
          data: confirmFallbackReceptionAppointment(appointmentId),
          isFallback: true,
        };
      }
      throw error;
    }
  },

  async rejectAppointment(
    appointmentId: number,
    payload: RejectAppointmentRequest,
  ): Promise<DataResult<ReceptionistAppointmentItem>> {
    try {
      const { data } = await httpClient.patch<ReceptionistAppointmentItem>(
        `/appointments/${appointmentId}/reject`,
        { rejectReason: payload.rejectReason.trim() },
      );
      return { data, isFallback: false };
    } catch (error) {
      if (shouldUseFallback(error)) {
        return {
          data: rejectFallbackReceptionAppointment(appointmentId, payload),
          isFallback: true,
        };
      }
      throw error;
    }
  },

  async checkInAppointment(
    appointmentId: number,
    payload?: CheckInAppointmentRequest,
  ): Promise<DataResult<ReceptionistAppointmentItem>> {
    try {
      const body: Record<string, unknown> = {};
      if (typeof payload?.lateOverride === 'boolean') {
        body.lateOverride = payload.lateOverride;
      }
      if (payload?.note?.trim()) {
        body.note = payload.note.trim();
      }
      const { data } = await httpClient.patch<ReceptionistAppointmentItem>(
        `/appointments/${appointmentId}/check-in`,
        body,
      );
      return { data, isFallback: false };
    } catch (error) {
      if (shouldUseFallback(error)) {
        return {
          data: checkInFallbackReceptionAppointment(appointmentId, payload),
          isFallback: true,
        };
      }
      throw error;
    }
  },

  async markNoShow(
    appointmentId: number,
    payload?: NoShowAppointmentRequest,
  ): Promise<DataResult<ReceptionistAppointmentItem>> {
    try {
      const body: Record<string, unknown> = {};
      if (payload?.note?.trim()) {
        body.note = payload.note.trim();
      }
      const { data } = await httpClient.patch<ReceptionistAppointmentItem>(
        `/appointments/${appointmentId}/no-show`,
        body,
      );
      return { data, isFallback: false };
    } catch (error) {
      if (shouldUseFallback(error)) {
        return {
          data: markNoShowFallbackReceptionAppointment(appointmentId, payload),
          isFallback: true,
        };
      }
      throw error;
    }
  },

  async cancelAppointment(
    appointmentId: number,
    payload: CancelAppointmentRequest,
  ): Promise<DataResult<ReceptionistAppointmentItem>> {
    try {
      const { data } = await httpClient.patch<ReceptionistAppointmentItem>(
        `/appointments/${appointmentId}/cancel`,
        { cancelReason: payload.cancelReason.trim() },
      );
      return { data, isFallback: false };
    } catch (error) {
      if (shouldUseFallback(error)) {
        return {
          data: cancelFallbackReceptionAppointment(appointmentId, payload),
          isFallback: true,
        };
      }
      throw error;
    }
  },

  async rescheduleAppointment(
    appointmentId: number,
    payload: RescheduleAppointmentRequest,
  ): Promise<DataResult<ReceptionistAppointmentItem>> {
    try {
      const body: Record<string, unknown> = {
        newTimeSlotId: payload.newTimeSlotId,
      };
      if (payload.reason?.trim()) {
        body.reason = payload.reason.trim();
      }
      const { data } = await httpClient.patch<ReceptionistAppointmentItem>(
        `/appointments/${appointmentId}/reschedule`,
        body,
      );
      return { data, isFallback: false };
    } catch (error) {
      if (shouldUseFallback(error)) {
        return {
          data: rescheduleFallbackReceptionAppointment(appointmentId, payload),
          isFallback: true,
        };
      }
      throw error;
    }
  },

  async createWalkInAppointment(
    payload: CreateWalkInAppointmentRequest,
  ): Promise<DataResult<ReceptionistAppointmentItem>> {
    try {
      const body: Record<string, unknown> = {
        patientId: payload.patientId,
        doctorId: payload.doctorId,
        timeSlotId: payload.timeSlotId,
      };
      if (payload.symptoms?.trim()) {
        body.symptoms = payload.symptoms.trim();
      }
      const { data } = await httpClient.post<ReceptionistAppointmentItem>('/appointments', body);
      return { data, isFallback: false };
    } catch (error) {
      if (shouldUseFallback(error)) {
        return {
          data: createFallbackWalkInAppointment(payload),
          isFallback: true,
        };
      }
      throw error;
    }
  },

  async searchPatients(keyword?: string): Promise<DataResult<ReceptionistPatientItem[]>> {
    try {
      const params: Record<string, string> = {};
      if (keyword?.trim()) params.keyword = keyword.trim();

      const { data } = await httpClient.get<
        | ReceptionistPatientItem[]
        | { content?: ReceptionistPatientItem[]; items?: ReceptionistPatientItem[] }
      >('/patients', { params });
      return { data: unwrapList(data), isFallback: false };
    } catch (error) {
      if (shouldUseFallback(error)) {
        return {
          data: searchFallbackReceptionPatients(keyword),
          isFallback: true,
        };
      }
      throw error;
    }
  },

  async createWalkInPatient(
    payload: CreateWalkInPatientRequest,
  ): Promise<DataResult<ReceptionistPatientItem>> {
    try {
      const body: Record<string, unknown> = {
        fullName: payload.fullName.trim(),
        phone: payload.phone.trim(),
        dateOfBirth: payload.dateOfBirth,
        gender: payload.gender,
      };
      if (payload.email?.trim()) {
        body.email = payload.email.trim();
      }
      if (payload.address?.trim()) {
        body.address = payload.address.trim();
      }
      const { data } = await httpClient.post<ReceptionistPatientItem>('/patients', body);
      return { data, isFallback: false };
    } catch (error) {
      if (shouldUseFallback(error)) {
        return {
          data: createFallbackWalkInPatient(payload),
          isFallback: true,
        };
      }
      throw error;
    }
  },

  async updatePatientAdminInfo(
    patientId: number,
    payload: UpdateAdminPatientRequest,
  ): Promise<DataResult<ReceptionistPatientItem>> {
    try {
      const { data } = await httpClient.put<ReceptionistPatientItem>(
        `/patients/${patientId}`,
        payload,
      );
      return { data, isFallback: false };
    } catch (error) {
      if (shouldUseFallback(error)) {
        return {
          data: updateFallbackReceptionPatient(patientId, payload),
          isFallback: true,
        };
      }
      throw error;
    }
  },
};
