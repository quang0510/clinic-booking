import type { AuthResponse, StoredSession } from '../types/auth';

export const SESSION_STORAGE_KEY = 'cabs_auth_session';

export function loadSession(): StoredSession | null {
  try {
    const raw = window.localStorage.getItem(SESSION_STORAGE_KEY);
    if (!raw) return null;
    const parsed = JSON.parse(raw) as Partial<StoredSession>;
    if (!parsed.accessToken || !parsed.user?.id || !parsed.user?.role) {
      return null;
    }
    return {
      accessToken: parsed.accessToken,
      refreshToken: parsed.refreshToken ?? '',
      expiresAt: typeof parsed.expiresAt === 'number' ? parsed.expiresAt : 0,
      user: parsed.user,
    };
  } catch {
    return null;
  }
}

export function saveSessionFromAuthResponse(response: AuthResponse): StoredSession {
  const session: StoredSession = {
    accessToken: response.accessToken,
    refreshToken: response.refreshToken ?? '',
    expiresAt: Date.now() + response.expiresIn * 1000,
    user: response.user,
  };
  window.localStorage.setItem(SESSION_STORAGE_KEY, JSON.stringify(session));
  return session;
}

export function updateStoredUserFullName(fullName: string): StoredSession | null {
  const current = loadSession();
  if (!current) return null;
  const trimmed = fullName.trim();
  if (!trimmed || trimmed === current.user.fullName) return current;
  const next: StoredSession = {
    ...current,
    user: {
      ...current.user,
      fullName: trimmed,
    },
  };
  window.localStorage.setItem(SESSION_STORAGE_KEY, JSON.stringify(next));
  return next;
}

export function clearSession(): void {
  window.localStorage.removeItem(SESSION_STORAGE_KEY);
}
