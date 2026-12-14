import axios from 'axios';
import {
  getFallbackNotifications,
  markAllFallbackNotificationsRead,
  markFallbackNotificationRead,
} from '../data/fallbackPatientData';
import type { DataResult } from '../types/clinic';
import type { NotificationItem, NotificationListResponse } from '../types/patient';
import { httpClient } from './httpClient';

function shouldUseFallback(error: unknown): boolean {
  if (!axios.isAxiosError(error)) return false;
  if (!error.response) return true;
  const status = error.response.status;
  return status === 404 || status === 405 || status === 501;
}

function normalizeNotificationPayload(
  raw:
    | NotificationListResponse
    | { unreadCount?: number; content?: NotificationItem[]; notifications?: NotificationItem[] }
    | NotificationItem[],
): NotificationListResponse {
  if (Array.isArray(raw)) {
    return {
      unreadCount: raw.filter((item) => !item.isRead).length,
      items: raw,
    };
  }
  const items =
    'items' in raw && Array.isArray(raw.items)
      ? raw.items
      : 'content' in raw && Array.isArray(raw.content)
        ? raw.content
        : 'notifications' in raw && Array.isArray(raw.notifications)
          ? raw.notifications
          : [];
  const unreadCount =
    typeof raw.unreadCount === 'number'
      ? raw.unreadCount
      : items.filter((item) => !item.isRead).length;
  return { unreadCount, items };
}

export const notificationApi = {
  async getNotifications(unreadOnly = false): Promise<DataResult<NotificationListResponse>> {
    try {
      const { data } = await httpClient.get<
        | NotificationListResponse
        | { unreadCount?: number; content?: NotificationItem[]; notifications?: NotificationItem[] }
        | NotificationItem[]
      >('/notifications', {
        params: unreadOnly ? { unreadOnly: true } : undefined,
      });
      return { data: normalizeNotificationPayload(data), isFallback: false };
    } catch (error) {
      if (shouldUseFallback(error)) {
        return { data: getFallbackNotifications(unreadOnly), isFallback: true };
      }
      throw error;
    }
  },

  async markAsRead(notificationId: number): Promise<DataResult<void>> {
    try {
      await httpClient.patch(`/notifications/${notificationId}/read`);
      return { data: undefined, isFallback: false };
    } catch (error) {
      if (shouldUseFallback(error)) {
        markFallbackNotificationRead(notificationId);
        return { data: undefined, isFallback: true };
      }
      throw error;
    }
  },

  async markAllAsRead(): Promise<DataResult<void>> {
    try {
      await httpClient.patch('/notifications/read-all');
      return { data: undefined, isFallback: false };
    } catch (error) {
      if (shouldUseFallback(error)) {
        markAllFallbackNotificationsRead();
        return { data: undefined, isFallback: true };
      }
      throw error;
    }
  },
};
