import {
  createContext,
  useCallback,
  useEffect,
  useMemo,
  useState,
  type ReactNode,
} from 'react';
import { authApi } from '../api/authApi';
import { registerAuthInterceptorHandlers } from '../api/httpClient';
import type {
  AuthResponse,
  AuthUserSummary,
  LoginRequest,
  RegisterRequest,
  RegisterResponse,
  StoredSession,
} from '../types/auth';
import {
  clearSession,
  loadSession,
  saveSessionFromAuthResponse,
  SESSION_STORAGE_KEY,
  updateStoredUserFullName,
} from '../utils/storage';

export interface AuthContextValue {
  session: StoredSession | null;
  user: AuthUserSummary | null;
  isAuthenticated: boolean;
  sessionExpiredNotice: string | null;
  login: (payload: LoginRequest) => Promise<AuthResponse>;
  completeOAuth2Login: (response: AuthResponse) => void;
  updateUserFullName: (fullName: string) => void;
  register: (payload: RegisterRequest) => Promise<RegisterResponse>;
  logout: () => Promise<void>;
  clearSessionExpiredNotice: () => void;
}

export const AuthContext = createContext<AuthContextValue | null>(null);

interface AuthProviderProps {
  children: ReactNode;
}

export function AuthProvider({ children }: AuthProviderProps) {
  const [session, setSession] = useState<StoredSession | null>(() => loadSession());
  const [sessionExpiredNotice, setSessionExpiredNotice] = useState<string | null>(null);

  useEffect(() => {
    registerAuthInterceptorHandlers({
      onSessionRefreshed: (nextSession) => {
        setSession(nextSession);
        setSessionExpiredNotice(null);
      },
      onSessionExpired: () => {
        clearSession();
        setSession(null);
        setSessionExpiredNotice(
          'Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại để tiếp tục.',
        );
      },
    });
    return () => {
      registerAuthInterceptorHandlers({});
    };
  }, []);

  useEffect(() => {
    function handleStorageSync(event: StorageEvent) {
      if (event.key !== SESSION_STORAGE_KEY) return;
      const latest = loadSession();
      setSession(latest);
      if (latest) {
        setSessionExpiredNotice(null);
      }
    }
    window.addEventListener('storage', handleStorageSync);
    return () => {
      window.removeEventListener('storage', handleStorageSync);
    };
  }, []);

  const login = useCallback(async (payload: LoginRequest): Promise<AuthResponse> => {
    const response = await authApi.login({
      email: payload.email.trim(),
      password: payload.password,
    });
    const nextSession = saveSessionFromAuthResponse(response);
    setSession(nextSession);
    setSessionExpiredNotice(null);
    return response;
  }, []);

  const completeOAuth2Login = useCallback((response: AuthResponse): void => {
    const nextSession = saveSessionFromAuthResponse(response);
    setSession(nextSession);
    setSessionExpiredNotice(null);
  }, []);

  const updateUserFullName = useCallback((fullName: string): void => {
    const updated = updateStoredUserFullName(fullName);
    if (updated) {
      setSession(updated);
    }
  }, []);

  const register = useCallback(async (payload: RegisterRequest): Promise<RegisterResponse> => {
    return authApi.register({
      ...payload,
      fullName: payload.fullName.trim(),
      email: payload.email.trim(),
      phone: payload.phone.trim(),
    });
  }, []);

  const logout = useCallback(async (): Promise<void> => {
    const currentRefreshToken = loadSession()?.refreshToken;
    try {
      await authApi.logout(currentRefreshToken || undefined);
    } catch {
      // Vẫn xóa phiên cục bộ kể cả khi mạng lỗi hoặc token đã hết hạn (FR-AUTH-03 E1)
    } finally {
      clearSession();
      setSession(null);
      setSessionExpiredNotice(null);
    }
  }, []);

  const clearSessionExpiredNotice = useCallback(() => {
    setSessionExpiredNotice(null);
  }, []);

  const value = useMemo<AuthContextValue>(
    () => ({
      session,
      user: session?.user ?? null,
      isAuthenticated: Boolean(session?.accessToken && session?.user),
      sessionExpiredNotice,
      login,
      completeOAuth2Login,
      updateUserFullName,
      register,
      logout,
      clearSessionExpiredNotice,
    }),
    [
      session,
      sessionExpiredNotice,
      login,
      completeOAuth2Login,
      updateUserFullName,
      register,
      logout,
      clearSessionExpiredNotice,
    ],
  );

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}
