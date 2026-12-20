import axios from 'axios';
import {
  approveFallbackAdminLeave,
  createFallbackAdminLeave,
  createFallbackDoctorProfile,
  createFallbackDoctorSchedule,
  createFallbackSpecialty,
  createFallbackStaffUser,
  getFallbackAdminDoctors,
  getFallbackAdminLeaves,
  getFallbackAdminSpecialties,
  getFallbackAdminUsers,
  getFallbackDoctorSchedules,
  rejectFallbackAdminLeave,
  toggleFallbackSlotBlock,
  toggleFallbackSpecialtyStatus,
  updateFallbackAdminUserRole,
  updateFallbackAdminUserStatus,
  updateFallbackDoctorProfile,
  updateFallbackDoctorStatus,
  updateFallbackSpecialty,
} from '../data/fallbackAdminData';
import type {
  AdminDoctorItem,
  AdminDoctorLeaveItem,
  AdminSpecialtyItem,
  AdminUserFilter,
  AdminUserItem,
  CreateAdminDoctorLeavePayload,
  CreateDoctorSchedulePayload,
  CreateDoctorScheduleResult,
  CreateStaffUserPayload,
  DoctorScheduleItem,
  SaveDoctorProfilePayload,
  SaveSpecialtyPayload,
  UpdateUserRolePayload,
  UpdateUserStatusPayload,
} from '../types/admin';
import type { DataResult, DoctorStatus, TimeSlot } from '../types/clinic';
import { loadSession } from '../utils/storage';
import { httpClient } from './httpClient';

interface PageLike<T> {
  content?: T[];
}

function unwrapList<T>(raw: T[] | PageLike<T>): T[] {
  if (Array.isArray(raw)) return raw;
  if (raw && Array.isArray(raw.content)) return raw.content;
  return [];
}

function shouldUseAdminFallback(error: unknown): boolean {
  if (!axios.isAxiosError(error)) return false;
  if (!error.response) return true;
  const status = error.response.status;
  return status === 404 || status === 405 || status === 501;
}

export const adminApi = {
  async getUsers(filter?: AdminUserFilter): Promise<DataResult<AdminUserItem[]>> {
    try {
      const params: Record<string, string | number> = { page: 0, size: 100 };
      if (filter?.role && filter.role !== 'ALL') params.role = filter.role;
      if (filter?.status && filter.status !== 'ALL') params.status = filter.status;
      if (filter?.keyword?.trim()) params.keyword = filter.keyword.trim();

      const { data } = await httpClient.get<AdminUserItem[] | PageLike<AdminUserItem>>(
        '/admin/users',
        { params },
      );
      return { data: unwrapList(data), isFallback: false };
    } catch (error) {
      if (shouldUseAdminFallback(error)) {
        return { data: getFallbackAdminUsers(filter), isFallback: true };
      }
      throw error;
    }
  },

  async createStaffUser(payload: CreateStaffUserPayload): Promise<DataResult<AdminUserItem>> {
    try {
      const body: CreateStaffUserPayload = {
        fullName: payload.fullName.trim(),
        email: payload.email.trim(),
        phone: payload.phone.trim(),
        role: payload.role,
        ...(payload.password?.trim() ? { password: payload.password.trim() } : {}),
      };
      const { data } = await httpClient.post<AdminUserItem>('/admin/users', body);
      return { data, isFallback: false };
    } catch (error) {
      if (shouldUseAdminFallback(error)) {
        return { data: createFallbackStaffUser(payload), isFallback: true };
      }
      throw error;
    }
  },

  async updateUserStatus(
    userId: number,
    payload: UpdateUserStatusPayload,
  ): Promise<DataResult<AdminUserItem>> {
    try {
      const { data } = await httpClient.patch<AdminUserItem>(
        `/admin/users/${userId}/status`,
        payload,
      );
      return { data, isFallback: false };
    } catch (error) {
      if (shouldUseAdminFallback(error)) {
        const currentAdminId = loadSession()?.user.id;
        return {
          data: updateFallbackAdminUserStatus(userId, payload, currentAdminId),
          isFallback: true,
        };
      }
      throw error;
    }
  },

  async updateUserRole(
    userId: number,
    payload: UpdateUserRolePayload,
  ): Promise<DataResult<AdminUserItem>> {
    try {
      const { data } = await httpClient.patch<AdminUserItem>(
        `/admin/users/${userId}/role`,
        payload,
      );
      return { data, isFallback: false };
    } catch (error) {
      if (shouldUseAdminFallback(error)) {
        const currentAdminId = loadSession()?.user.id;
        return {
          data: updateFallbackAdminUserRole(userId, payload, currentAdminId),
          isFallback: true,
        };
      }
      throw error;
    }
  },

  async getSpecialties(): Promise<DataResult<AdminSpecialtyItem[]>> {
    try {
      const { data } = await httpClient.get<AdminSpecialtyItem[] | PageLike<AdminSpecialtyItem>>(
        '/admin/specialties',
      );
      return { data: unwrapList(data), isFallback: false };
    } catch (error) {
      if (shouldUseAdminFallback(error)) {
        return { data: getFallbackAdminSpecialties(), isFallback: true };
      }
      throw error;
    }
  },

  async createSpecialty(payload: SaveSpecialtyPayload): Promise<DataResult<AdminSpecialtyItem>> {
    try {
      const { data } = await httpClient.post<AdminSpecialtyItem>('/specialties', {
        code: payload.code.trim().toUpperCase(),
        name: payload.name.trim(),
        description: payload.description.trim(),
      });
      return { data, isFallback: false };
    } catch (error) {
      if (shouldUseAdminFallback(error)) {
        return { data: createFallbackSpecialty(payload), isFallback: true };
      }
      throw error;
    }
  },

  async updateSpecialty(
    specialtyId: number,
    payload: SaveSpecialtyPayload,
  ): Promise<DataResult<AdminSpecialtyItem>> {
    try {
      const { data } = await httpClient.put<AdminSpecialtyItem>(`/specialties/${specialtyId}`, {
        code: payload.code.trim().toUpperCase(),
        name: payload.name.trim(),
        description: payload.description.trim(),
      });
      return { data, isFallback: false };
    } catch (error) {
      if (shouldUseAdminFallback(error)) {
        return { data: updateFallbackSpecialty(specialtyId, payload), isFallback: true };
      }
      throw error;
    }
  },

  async updateSpecialtyStatus(
    specialtyId: number,
    isActive: boolean,
  ): Promise<DataResult<AdminSpecialtyItem>> {
    try {
      const { data } = await httpClient.patch<AdminSpecialtyItem>(
        `/specialties/${specialtyId}/status`,
        { isActive },
      );
      return { data, isFallback: false };
    } catch (error) {
      if (shouldUseAdminFallback(error)) {
        return { data: toggleFallbackSpecialtyStatus(specialtyId, isActive), isFallback: true };
      }
      throw error;
    }
  },

  async getDoctors(): Promise<DataResult<AdminDoctorItem[]>> {
    try {
      const { data } = await httpClient.get<AdminDoctorItem[] | PageLike<AdminDoctorItem>>(
        '/admin/doctors',
      );
      return { data: unwrapList(data), isFallback: false };
    } catch (error) {
      if (shouldUseAdminFallback(error)) {
        return { data: getFallbackAdminDoctors(), isFallback: true };
      }
      throw error;
    }
  },

  async createDoctor(payload: SaveDoctorProfilePayload): Promise<DataResult<AdminDoctorItem>> {
    try {
      const { data } = await httpClient.post<AdminDoctorItem>('/admin/doctors', payload);
      return { data, isFallback: false };
    } catch (error) {
      if (shouldUseAdminFallback(error)) {
        return { data: createFallbackDoctorProfile(payload), isFallback: true };
      }
      throw error;
    }
  },

  async updateDoctor(
    doctorId: number,
    payload: SaveDoctorProfilePayload,
  ): Promise<DataResult<AdminDoctorItem>> {
    try {
      const { data } = await httpClient.put<AdminDoctorItem>(`/admin/doctors/${doctorId}`, payload);
      return { data, isFallback: false };
    } catch (error) {
      if (shouldUseAdminFallback(error)) {
        return { data: updateFallbackDoctorProfile(doctorId, payload), isFallback: true };
      }
      throw error;
    }
  },

  async updateDoctorStatus(
    doctorId: number,
    status: DoctorStatus,
  ): Promise<DataResult<AdminDoctorItem>> {
    try {
      const { data } = await httpClient.patch<AdminDoctorItem>(
        `/admin/doctors/${doctorId}/status`,
        { status },
      );
      return { data, isFallback: false };
    } catch (error) {
      if (shouldUseAdminFallback(error)) {
        return { data: updateFallbackDoctorStatus(doctorId, status), isFallback: true };
      }
      throw error;
    }
  },

  async getSchedules(
    doctorId?: number,
    workDate?: string,
  ): Promise<DataResult<DoctorScheduleItem[]>> {
    try {
      const params: Record<string, string | number> = {};
      if (doctorId) params.doctorId = doctorId;
      if (workDate) params.workDate = workDate;
      const { data } = await httpClient.get<DoctorScheduleItem[] | PageLike<DoctorScheduleItem>>(
        '/schedules',
        { params },
      );
      return { data: unwrapList(data), isFallback: false };
    } catch (error) {
      if (shouldUseAdminFallback(error)) {
        return { data: getFallbackDoctorSchedules(doctorId, workDate), isFallback: true };
      }
      throw error;
    }
  },

  async createSchedule(
    payload: CreateDoctorSchedulePayload,
  ): Promise<DataResult<CreateDoctorScheduleResult>> {
    try {
      const { data } = await httpClient.post<CreateDoctorScheduleResult>('/schedules', payload);
      return { data, isFallback: false };
    } catch (error) {
      if (shouldUseAdminFallback(error)) {
        return { data: createFallbackDoctorSchedule(payload), isFallback: true };
      }
      throw error;
    }
  },

  async toggleSlotBlock(
    scheduleId: number,
    slotId: number,
    blocked: boolean,
  ): Promise<DataResult<TimeSlot>> {
    try {
      const { data } = await httpClient.patch<TimeSlot>(
        `/schedules/${scheduleId}/slots/${slotId}/status`,
        { status: blocked ? 'BLOCKED' : 'AVAILABLE' },
      );
      return { data, isFallback: false };
    } catch (error) {
      if (shouldUseAdminFallback(error)) {
        return { data: toggleFallbackSlotBlock(scheduleId, slotId, blocked), isFallback: true };
      }
      throw error;
    }
  },

  async getDoctorLeaves(): Promise<DataResult<AdminDoctorLeaveItem[]>> {
    try {
      const { data } = await httpClient.get<
        AdminDoctorLeaveItem[] | PageLike<AdminDoctorLeaveItem>
      >('/doctor-leaves');
      return { data: unwrapList(data), isFallback: false };
    } catch (error) {
      if (shouldUseAdminFallback(error)) {
        return { data: getFallbackAdminLeaves(), isFallback: true };
      }
      throw error;
    }
  },

  async createDoctorLeave(
    payload: CreateAdminDoctorLeavePayload,
  ): Promise<DataResult<AdminDoctorLeaveItem>> {
    try {
      const { data } = await httpClient.post<AdminDoctorLeaveItem>('/doctor-leaves', payload);
      return { data, isFallback: false };
    } catch (error) {
      if (shouldUseAdminFallback(error)) {
        const adminName = loadSession()?.user.fullName;
        return { data: createFallbackAdminLeave(payload, adminName), isFallback: true };
      }
      throw error;
    }
  },

  async approveDoctorLeave(leaveId: number): Promise<DataResult<AdminDoctorLeaveItem>> {
    try {
      const { data } = await httpClient.patch<AdminDoctorLeaveItem>(
        `/doctor-leaves/${leaveId}/approve`,
      );
      return { data, isFallback: false };
    } catch (error) {
      if (shouldUseAdminFallback(error)) {
        const adminName = loadSession()?.user.fullName;
        return { data: approveFallbackAdminLeave(leaveId, adminName), isFallback: true };
      }
      throw error;
    }
  },

  async rejectDoctorLeave(leaveId: number): Promise<DataResult<AdminDoctorLeaveItem>> {
    try {
      const { data } = await httpClient.patch<AdminDoctorLeaveItem>(
        `/doctor-leaves/${leaveId}/reject`,
      );
      return { data, isFallback: false };
    } catch (error) {
      if (shouldUseAdminFallback(error)) {
        const adminName = loadSession()?.user.fullName;
        return { data: rejectFallbackAdminLeave(leaveId, adminName), isFallback: true };
      }
      throw error;
    }
  },
};
