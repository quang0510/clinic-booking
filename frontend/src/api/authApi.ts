import type {
  AuthResponse,
  LoginRequest,
  OAuth2ProviderId,
  OAuth2ProviderInfo,
  RegisterRequest,
  RegisterResponse,
} from '../types/auth';
import type { ChangePasswordPayload, MessageResponse } from '../types/patient';
import { API_BASE_URL, httpClient } from './httpClient';

function getBackendOrigin(): string {
  return API_BASE_URL.replace(/\/api\/v1\/?$/, '');
}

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

  async changePassword(payload: ChangePasswordPayload): Promise<MessageResponse> {
    const { data } = await httpClient.post<MessageResponse>('/auth/change-password', payload);
    return data;
  },

  async forgotPassword(email: string): Promise<MessageResponse> {
    const { data } = await httpClient.post<MessageResponse>('/auth/forgot-password', {
      email: email.trim(),
    });
    return data;
  },

  async resetPassword(payload: {
    token: string;
    newPassword: string;
    confirmPassword: string;
  }): Promise<MessageResponse> {
    const { data } = await httpClient.post<MessageResponse>('/auth/reset-password', payload);
    return data;
  },

  async getOAuth2Providers(): Promise<OAuth2ProviderInfo[]> {
    const { data } = await httpClient.get<OAuth2ProviderInfo[]>('/auth/oauth2/providers');
    return data;
  },

  getOAuth2AuthorizationUrl(provider: OAuth2ProviderId): string {
    return `${getBackendOrigin()}/oauth2/authorization/${provider}`;
  },
};
