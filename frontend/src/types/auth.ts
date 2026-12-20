export type Role = 'PATIENT' | 'DOCTOR' | 'RECEPTIONIST' | 'ADMIN';

export type OAuth2ProviderId = 'google' | 'facebook';

export interface OAuth2ProviderInfo {
  id: OAuth2ProviderId;
  name: string;
  configured: boolean;
  authorizationUrl: string;
}

export interface AuthUserSummary {
  id: number;
  fullName: string;
  email: string;
  role: Role;
}

export interface AuthResponse {
  accessToken: string;
  refreshToken: string;
  tokenType: string;
  expiresIn: number;
  user: AuthUserSummary;
}

export interface RegisterRequest {
  fullName: string;
  email: string;
  phone: string;
  password: string;
  confirmPassword: string;
  acceptTerms: boolean;
}

export interface RegisterResponse {
  userId: number;
  patientId: number;
  patientCode: string;
  fullName: string;
  email: string;
  role: Role;
  message: string;
}

export interface LoginRequest {
  email: string;
  password: string;
}

export interface RefreshTokenRequest {
  refreshToken?: string;
}

export interface LogoutRequest {
  refreshToken?: string;
}

export interface StoredSession {
  accessToken: string;
  refreshToken: string;
  expiresAt: number;
  user: AuthUserSummary;
}

export const ROLE_LABELS: Record<Role, string> = {
  PATIENT: 'Bệnh nhân',
  DOCTOR: 'Bác sĩ',
  RECEPTIONIST: 'Lễ tân',
  ADMIN: 'Quản trị viên',
};

export const ROLE_DEFAULT_ROUTES: Record<Role, string> = {
  PATIENT: '/patient/appointments',
  DOCTOR: '/doctor/schedule',
  RECEPTIONIST: '/receptionist/desk',
  ADMIN: '/admin/dashboard',
};
