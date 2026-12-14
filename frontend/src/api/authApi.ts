import type {
  AuthResponse,
  LoginRequest,
  RegisterRequest,
  RegisterResponse,
} from '../types/auth';
import { httpClient } from './httpClient';

export const authApi = {
  async login(payload: LoginRequest): Promise<AuthResponse> {
    const { data } = await httpClient.post<AuthResponse>('/auth/login', payload);
    return data;
  },

  async register(payload: RegisterRequest): Promise<RegisterResponse> {
    const { data } = await httpClient.post<RegisterResponse>('/auth/register', payload);
    return data;
  },

  async refreshToken(refreshToken?: string): Promise<AuthResponse> {
    const { data } = await httpClient.post<AuthResponse>(
      '/auth/refresh',
      refreshToken ? { refreshToken } : {},
    );
    return data;
  },

  async logout(refreshToken?: string): Promise<void> {
    await httpClient.post('/auth/logout', refreshToken ? { refreshToken } : {});
  },
};
