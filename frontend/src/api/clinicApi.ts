import axios from 'axios';
import {
  buildFallbackSlots,
  FALLBACK_DOCTORS,
  FALLBACK_SPECIALTIES,
} from '../data/fallbackClinicData';
import type {
  DataResult,
  DoctorSearchParams,
  DoctorSummary,
  Specialty,
  TimeSlot,
} from '../types/clinic';
import { httpClient } from './httpClient';

function shouldUseFallback(error: unknown): boolean {
  if (!axios.isAxiosError(error)) return false;
  if (!error.response) return true; // Backend chưa chạy
  const status = error.response.status;
  return status === 404 || status === 405 || status === 501;
}

function filterFallbackDoctors(params: DoctorSearchParams): DoctorSummary[] {
  const normalizedKeyword = params.keyword?.trim().toLowerCase() ?? '';
  return FALLBACK_DOCTORS.filter((doctor) => {
    if (params.specialtyId && doctor.specialtyId !== params.specialtyId) {
      return false;
    }
    if (normalizedKeyword) {
      const haystack = `${doctor.title} ${doctor.fullName} ${doctor.specialtyName} ${doctor.bio}`.toLowerCase();
      if (!haystack.includes(normalizedKeyword)) {
        return false;
      }
    }
    if (params.date) {
      const slots = buildFallbackSlots(doctor.id, params.date);
      const available = slots.filter((s) => s.status === 'AVAILABLE').length;
      if (available === 0) return false;
    }
    return true;
  }).map((doctor) => {
    if (!params.date) return doctor;
    const slots = buildFallbackSlots(doctor.id, params.date);
    return {
      ...doctor,
      availableSlotsCount: slots.filter((s) => s.status === 'AVAILABLE').length,
    };
  });
}

export const clinicApi = {
  async getSpecialties(): Promise<DataResult<Specialty[]>> {
    try {
      const { data } = await httpClient.get<Specialty[]>('/specialties');
      return { data, isFallback: false };
    } catch (error) {
      if (shouldUseFallback(error)) {
        return { data: FALLBACK_SPECIALTIES, isFallback: true };
      }
      throw error;
    }
  },

  async searchDoctors(params: DoctorSearchParams = {}): Promise<DataResult<DoctorSummary[]>> {
    try {
      const query: Record<string, string | number> = {};
      if (params.specialtyId) query.specialtyId = params.specialtyId;
      if (params.keyword?.trim()) query.keyword = params.keyword.trim();
      if (params.date) query.date = params.date;

      const { data } = await httpClient.get<DoctorSummary[]>('/doctors', { params: query });
      return { data, isFallback: false };
    } catch (error) {
      if (shouldUseFallback(error)) {
        return { data: filterFallbackDoctors(params), isFallback: true };
      }
      throw error;
    }
  },

  async getDoctorById(doctorId: number): Promise<DataResult<DoctorSummary | null>> {
    try {
      const { data } = await httpClient.get<DoctorSummary>(`/doctors/${doctorId}`);
      return { data, isFallback: false };
    } catch (error) {
      if (shouldUseFallback(error)) {
        const found = FALLBACK_DOCTORS.find((d) => d.id === doctorId) ?? null;
        return { data: found, isFallback: true };
      }
      throw error;
    }
  },

  async getDoctorSlots(doctorId: number, date: string): Promise<DataResult<TimeSlot[]>> {
    try {
      const { data } = await httpClient.get<TimeSlot[]>(`/doctors/${doctorId}/slots`, {
        params: { date },
      });
      return { data, isFallback: false };
    } catch (error) {
      if (shouldUseFallback(error)) {
        return { data: buildFallbackSlots(doctorId, date), isFallback: true };
      }
      throw error;
    }
  },
};
