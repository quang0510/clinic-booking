import { render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { beforeEach, describe, expect, it } from 'vitest';
import { AuthProvider } from '../context/AuthContext';
import { AppRouter } from '../routes/AppRouter';
import type { Role } from '../types/auth';
import { saveSessionFromAuthResponse } from '../utils/storage';

function seedSession(role: Role) {
  saveSessionFromAuthResponse({
    accessToken: `token-${role}`,
    refreshToken: `refresh-${role}`,
    tokenType: 'Bearer',
    expiresIn: 1800,
    user: {
      id: 1,
      fullName: `Người dùng ${role}`,
      email: `${role.toLowerCase()}@clinic.vn`,
      role,
    },
  });
}

function renderAt(path: string) {
  return render(
    <MemoryRouter initialEntries={[path]}>
      <AuthProvider>
        <AppRouter />
      </AuthProvider>
    </MemoryRouter>,
  );
}

describe('ProtectedRoute RBAC (4 vai trò)', () => {
  beforeEach(() => {
    window.localStorage.clear();
  });

  it('chuyển hướng về /auth/login khi chưa đăng nhập', () => {
    renderAt('/patient/appointments');
    expect(screen.getByRole('heading', { name: /đăng nhập hệ thống/i })).toBeInTheDocument();
  });

  it('chặn PATIENT truy cập màn hình DOCTOR và chuyển sang 403', () => {
    seedSession('PATIENT');
    renderAt('/doctor/schedule');
    expect(screen.getByText(/403 — Không có quyền truy cập/i)).toBeInTheDocument();
  });

  it('chặn PATIENT truy cập màn hình ADMIN và chuyển sang 403', () => {
    seedSession('PATIENT');
    renderAt('/admin/dashboard');
    expect(screen.getByText(/403 — Không có quyền truy cập/i)).toBeInTheDocument();
  });

  it('chặn PATIENT truy cập màn hình Quầy Lễ tân SCR-07 và chuyển sang 403', () => {
    seedSession('PATIENT');
    renderAt('/receptionist/desk');
    expect(screen.getByText(/403 — Không có quyền truy cập/i)).toBeInTheDocument();
  });

  it('cho phép RECEPTIONIST xem Báo cáo SCR-11 nhưng ẩn tab Nhật ký Audit AI của riêng ADMIN (SRS FR-RPT-01)', () => {
    seedSession('RECEPTIONIST');
    renderAt('/admin/dashboard');
    expect(screen.getByRole('heading', { name: /Dashboard thống kê & Audit AI/i })).toBeInTheDocument();
    expect(screen.getByRole('tab', { name: /Báo cáo & Thống kê/i })).toBeInTheDocument();
    expect(screen.queryByRole('tab', { name: /Nhật ký Audit AI/i })).not.toBeInTheDocument();
  });

  it('chặn RECEPTIONIST truy cập màn hình Hồ sơ bệnh án SCR-09 của DOCTOR (BR-18)', () => {
    seedSession('RECEPTIONIST');
    renderAt('/doctor/emr/4001');
    expect(screen.getByText(/403 — Không có quyền truy cập/i)).toBeInTheDocument();
  });

  it('cho phép DOCTOR truy cập màn hình SCR-08', () => {
    seedSession('DOCTOR');
    renderAt('/doctor/schedule');
    expect(screen.getByRole('heading', { name: /Lịch khám của Bác sĩ/i })).toBeInTheDocument();
  });

  it('cho phép DOCTOR truy cập màn hình SCR-09', () => {
    seedSession('DOCTOR');
    renderAt('/doctor/emr');
    expect(
      screen.getByRole('heading', { name: /Hồ sơ Bệnh án điện tử & Tóm tắt AI/i }),
    ).toBeInTheDocument();
  });

  it('cho phép ADMIN truy cập màn hình SCR-11', () => {
    seedSession('ADMIN');
    renderAt('/admin/dashboard');
    expect(screen.getByRole('heading', { name: /Dashboard thống kê & Audit AI/i })).toBeInTheDocument();
  });

  it('chặn DOCTOR truy cập SCR-10 nhưng cho RECEPTIONIST xem giới hạn 2 tab Ca làm việc & Lịch nghỉ (SRS Table 5.1.1)', async () => {
    seedSession('DOCTOR');
    const view = renderAt('/admin/management');
    expect(screen.getByText(/403 — Không có quyền truy cập/i)).toBeInTheDocument();
    view.unmount();

    window.localStorage.clear();
    seedSession('RECEPTIONIST');
    renderAt('/admin/management');
    expect(
      await screen.findByRole('heading', { name: /Quản trị Danh mục, Nhân sự & Lịch làm việc/i }),
    ).toBeInTheDocument();
    expect(screen.queryByRole('tab', { name: /Tài khoản & RBAC/i })).not.toBeInTheDocument();
    expect(screen.queryByRole('tab', { name: /Chuyên khoa/i })).not.toBeInTheDocument();
    expect(screen.queryByRole('tab', { name: /Hồ sơ Bác sĩ/i })).not.toBeInTheDocument();
    expect(screen.getByRole('tab', { name: /Ca làm việc & Slot/i })).toBeInTheDocument();
    expect(screen.getByRole('tab', { name: /Lịch nghỉ bác sĩ/i })).toBeInTheDocument();
  });

  it('cho phép ADMIN truy cập màn hình Quản trị SCR-10 (/admin/management) với đủ 5 phân mục CRUD', async () => {
    seedSession('ADMIN');
    renderAt('/admin/management');
    expect(
      await screen.findByRole('heading', { name: /Quản trị Danh mục, Nhân sự & Lịch làm việc/i }),
    ).toBeInTheDocument();
    expect(screen.getByRole('tab', { name: /Tài khoản & RBAC/i })).toBeInTheDocument();
    expect(screen.getByRole('tab', { name: /Chuyên khoa/i })).toBeInTheDocument();
    expect(screen.getByRole('tab', { name: /Hồ sơ Bác sĩ/i })).toBeInTheDocument();
    expect(screen.getByRole('tab', { name: /Ca làm việc & Slot/i })).toBeInTheDocument();
    expect(screen.getByRole('tab', { name: /Duyệt lịch nghỉ/i })).toBeInTheDocument();
  });
});
