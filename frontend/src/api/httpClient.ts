import axios, { AxiosError, type InternalAxiosRequestConfig } from 'axios';
import type { AuthResponse, StoredSession } from '../types/auth';
import { clearSession, loadSession, saveSessionFromAuthResponse } from '../utils/storage';

export const API_BASE_URL =
  import.meta.env.VITE_API_BASE_URL?.trim() || 'http://localhost:8080/api/v1';

interface RetryableRequestConfig extends InternalAxiosRequestConfig {
  _retry?: boolean;
}

interface AuthInterceptorHandlers {
  onSessionRefreshed?: (session: StoredSession) => void;
  onSessionExpired?: () => void;
}

let handlers: AuthInterceptorHandlers = {};
let activeRefreshPromise: Promise<StoredSession> | null = null;

export function registerAuthInterceptorHandlers(nextHandlers: AuthInterceptorHandlers): void {
  handlers = nextHandlers;
}

export const httpClient = axios.create({
  baseURL: API_BASE_URL,
  withCredentials: true,
  timeout: 15000,
  adapter: import.meta.env.MODE === 'test' ? 'fetch' : undefined,
  headers: {
    'Content-Type': 'application/json',
    Accept: 'application/json',
  },
});

const refreshClient = axios.create({
  baseURL: API_BASE_URL,
  withCredentials: true,
  timeout: 15000,
  adapter: import.meta.env.MODE === 'test' ? 'fetch' : undefined,
  headers: {
    'Content-Type': 'application/json',
    Accept: 'application/json',
  },
});

function isAuthBypassUrl(url?: string): boolean {
  if (!url) return false;
  return (
    url.includes('/auth/login') ||
    url.includes('/auth/register') ||
    url.includes('/auth/refresh') ||
    url.includes('/auth/logout') ||
    url.includes('/auth/forgot-password') ||
    url.includes('/auth/reset-password')
  );
}

async function performTokenRefresh(): Promise<StoredSession> {
  const current = loadSession();
  const payload = current?.refreshToken ? { refreshToken: current.refreshToken } : {};
  const { data } = await refreshClient.post<AuthResponse>('/auth/refresh', payload);
  const nextSession = saveSessionFromAuthResponse(data);
  handlers.onSessionRefreshed?.(nextSession);
  return nextSession;
}

httpClient.interceptors.request.use((config) => {
  const session = loadSession();
  if (session?.accessToken && !config.headers.Authorization) {
    config.headers.Authorization = `Bearer ${session.accessToken}`;
  }
  return config;
});

httpClient.interceptors.response.use(
  (response) => response,
  async (error: AxiosError) => {
    const originalRequest = error.config as RetryableRequestConfig | undefined;
    const status = error.response?.status;

    if (
      status !== 401 ||
      !originalRequest ||
      originalRequest._retry ||
      isAuthBypassUrl(originalRequest.url)
    ) {
      return Promise.reject(error);
    }

    const currentSession = loadSession();
    if (!currentSession) {
      return Promise.reject(error);
    }

    const failedAccessToken = currentSession.accessToken;
    originalRequest._retry = true;

    try {
      if (!activeRefreshPromise) {
        activeRefreshPromise = performTokenRefresh().finally(() => {
          activeRefreshPromise = null;
        });
      }

      const refreshed = await activeRefreshPromise;
      originalRequest.headers.Authorization = `Bearer ${refreshed.accessToken}`;
      return httpClient(originalRequest);
    } catch (refreshError) {
      // Tránh xóa đè phiên mới nếu một tab khác vừa đăng nhập / làm mới thành công
      const latestSession = loadSession();
      if (latestSession && latestSession.accessToken !== failedAccessToken) {
        originalRequest.headers.Authorization = `Bearer ${latestSession.accessToken}`;
        return httpClient(originalRequest);
      }
      clearSession();
      handlers.onSessionExpired?.();
      return Promise.reject(refreshError);
    }
  },
);
