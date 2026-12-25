import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { AxiosError, AxiosHeaders } from 'axios';
import { MemoryRouter } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { authApi } from '../api/authApi';
import { AuthProvider } from '../context/AuthContext';
import { AppRouter } from '../routes/AppRouter';

vi.mock('../api/authApi', () => ({
  authApi: {
    login: vi.fn(),
    register: vi.fn(),
    refreshToken: vi.fn(),
    logout: vi.fn(),
    forgotPassword: vi.fn(),
    resetPassword: vi.fn(),
    getOAuth2Providers: vi.fn(),
    getOAuth2AuthorizationUrl: vi.fn(
      (provider: string) => `http://localhost:8080/oauth2/authorization/${provider}`,
    ),
  },
}));

function renderAppAt(initialRoute: string) {
  return render(
    <MemoryRouter initialEntries={[initialRoute]}>
      <AuthProvider>
        <AppRouter />
      </AuthProvider>
    </MemoryRouter>,
  );
}

describe('SCR-02 Authentication Flows (Login, Register & Logout)', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    window.localStorage.clear();
  });

  it('hiển thị lỗi validation inline khi submit form đăng nhập rỗng', async () => {
    const user = userEvent.setup();
    renderAppAt('/auth/login');

    await user.click(screen.getByRole('button', { name: /đăng nhập/i }));

    expect(screen.getByText('Email không được để trống.')).toBeInTheDocument();
    expect(screen.getByText('Mật khẩu không được để trống.')).toBeInTheDocument();
    expect(authApi.login).not.toHaveBeenCalled();
  });

  it('hiển thị thông báo lỗi từ Backend khi sai mật khẩu (401)', async () => {
    const user = userEvent.setup();
    const axiosError = new AxiosError(
      'Unauthorized',
      'ERR_BAD_REQUEST',
      undefined,
      undefined,
      {
        status: 401,
        statusText: 'Unauthorized',
        headers: {},
        config: { headers: new AxiosHeaders() },
        data: {
          timestamp: '2026-12-14T10:00:00+07:00',
          status: 401,
          errorCode: 'INVALID_CREDENTIALS',
          message: 'Email hoặc mật khẩu không chính xác.',
          path: '/api/v1/auth/login',
          fieldErrors: [],
        },
      },
    );
    vi.mocked(authApi.login).mockRejectedValueOnce(axiosError);

    renderAppAt('/auth/login');

    await user.type(screen.getByLabelText(/email/i), 'patient@clinic.vn');
    await user.type(screen.getByLabelText(/^mật khẩu/i), 'WrongPass1!');
    await user.click(screen.getByRole('button', { name: /đăng nhập/i }));

    expect(
      await screen.findByText('Email hoặc mật khẩu không chính xác.'),
    ).toBeInTheDocument();
  });

  it('đăng nhập thành công lưu phiên và đăng xuất xóa phiên về trang đăng nhập', async () => {
    const user = userEvent.setup();
    vi.mocked(authApi.login).mockResolvedValueOnce({
      accessToken: 'jwt-access-token',
      refreshToken: 'jwt-refresh-token',
      tokenType: 'Bearer',
      expiresIn: 1800,
      user: {
        id: 10,
        fullName: 'Nguyễn Văn An',
        email: 'an@clinic.vn',
        role: 'PATIENT',
      },
    });
    vi.mocked(authApi.logout).mockResolvedValueOnce(undefined);

    renderAppAt('/auth/login');

    await user.type(screen.getByLabelText(/email/i), 'an@clinic.vn');
    await user.type(screen.getByLabelText(/^mật khẩu/i), 'StrongPass1!');
    await user.click(screen.getByRole('button', { name: /đăng nhập/i }));

    expect(await screen.findByText(/Lịch khám của tôi & Hồ sơ sức khỏe/i)).toBeInTheDocument();
    expect(window.localStorage.getItem('cabs_auth_session')).toContain('jwt-access-token');

    await user.click(screen.getByRole('button', { name: /đăng xuất/i }));

    await waitFor(() => {
      expect(screen.getByRole('heading', { name: /đăng nhập hệ thống/i })).toBeInTheDocument();
    });
    expect(window.localStorage.getItem('cabs_auth_session')).toBeNull();
    expect(authApi.logout).toHaveBeenCalledWith('jwt-refresh-token');
  });

  it('kiểm tra validation đăng ký bệnh nhân và chuyển sang đăng nhập khi thành công', async () => {
    const user = userEvent.setup();
    vi.mocked(authApi.register).mockResolvedValueOnce({
      userId: 12,
      patientId: 5,
      patientCode: 'PAT-20261214-0005',
      fullName: 'Trần Thị Bình',
      email: 'binh@clinic.vn',
      role: 'PATIENT',
      message: 'Đăng ký tài khoản bệnh nhân thành công.',
    });

    renderAppAt('/auth/register');

    await user.type(screen.getByLabelText(/họ và tên/i), 'Trần Thị Bình');
    await user.type(screen.getByLabelText(/email/i), 'binh@clinic.vn');
    await user.type(screen.getByLabelText(/số điện thoại/i), '12345');
    await user.type(screen.getByLabelText(/^mật khẩu/i), 'weak');
    await user.type(screen.getByLabelText(/^xác nhận mật khẩu/i), 'other');
    await user.click(screen.getByRole('button', { name: /đăng ký tài khoản bệnh nhân/i }));

    expect(
      screen.getByText(/Số điện thoại phải đúng định dạng Việt Nam/i),
    ).toBeInTheDocument();
    expect(screen.getByText(/Mật khẩu xác nhận không khớp/i)).toBeInTheDocument();
    expect(
      screen.getByText(/Bạn phải đồng ý với chính sách bảo mật dữ liệu y tế/i),
    ).toBeInTheDocument();
    expect(authApi.register).not.toHaveBeenCalled();

    await user.clear(screen.getByLabelText(/số điện thoại/i));
    await user.type(screen.getByLabelText(/số điện thoại/i), '0912345678');
    await user.clear(screen.getByLabelText(/^mật khẩu/i));
    await user.type(screen.getByLabelText(/^mật khẩu/i), 'StrongPass1!');
    await user.clear(screen.getByLabelText(/^xác nhận mật khẩu/i));
    await user.type(screen.getByLabelText(/^xác nhận mật khẩu/i), 'StrongPass1!');
    await user.click(screen.getByRole('checkbox'));
    await user.click(screen.getByRole('button', { name: /đăng ký tài khoản bệnh nhân/i }));

    expect(await screen.findByText(/PAT-20261214-0005/)).toBeInTheDocument();
    expect(screen.getByDisplayValue('binh@clinic.vn')).toBeInTheDocument();
  });

  it('hiển thị nút Google/Facebook trên trang Đăng nhập & Đăng ký và báo rõ nếu chưa cấu hình Client ID', async () => {
    const user = userEvent.setup();
    vi.mocked(authApi.getOAuth2Providers).mockResolvedValueOnce([
      { id: 'google', name: 'Google', configured: false, authorizationUrl: '/oauth2/authorization/google' },
      { id: 'facebook', name: 'Facebook', configured: false, authorizationUrl: '/oauth2/authorization/facebook' },
    ]);

    renderAppAt('/auth/login');

    const googleBtn = screen.getByRole('button', { name: /Tiếp tục với Google/i });
    const facebookBtn = screen.getByRole('button', { name: /Tiếp tục với Facebook/i });
    expect(googleBtn).toBeInTheDocument();
    expect(facebookBtn).toBeInTheDocument();

    await user.click(googleBtn);
    expect(
      await screen.findByText(/GOOGLE_CLIENT_ID \/ GOOGLE_CLIENT_SECRET/i),
    ).toBeInTheDocument();
  });

  it('xử lý OAuth2 callback (/auth/oauth2/callback) không chứa refreshToken trong URL fragment (chế độ HttpOnly cookie)', async () => {
    window.location.hash =
      '#accessToken=oauth-access-cookie-only&expiresIn=1800&userId=42&fullName=Nguy%E1%BB%85n%20OAuth&email=oauth%40gmail.com&role=PATIENT&provider=GOOGLE';

    renderAppAt('/auth/oauth2/callback');

    await waitFor(() => {
      expect(window.localStorage.getItem('cabs_auth_session')).toContain('oauth-access-cookie-only');
    });
    expect(screen.getByText(/Nguyễn OAuth/i)).toBeInTheDocument();

    window.location.hash = '';
  });

  it('hỗ trợ luồng Quên mật khẩu (/auth/forgot-password) và Đặt lại mật khẩu (/auth/reset-password) kết nối API thật', async () => {
    const user = userEvent.setup();
    vi.mocked(authApi.forgotPassword).mockResolvedValueOnce({
      message: 'Nếu email tồn tại trong hệ thống, hướng dẫn đặt lại mật khẩu đã được gửi.',
    });
    vi.mocked(authApi.resetPassword).mockResolvedValueOnce({
      message: 'Đặt lại mật khẩu thành công. Vui lòng đăng nhập lại bằng mật khẩu mới.',
    });

    const view = renderAppAt('/auth/forgot-password');
    await user.type(screen.getByLabelText(/email đăng ký/i), 'patient@clinic.vn');
    await user.click(screen.getByRole('button', { name: /gửi yêu cầu đặt lại mật khẩu/i }));

    await waitFor(() => {
      expect(authApi.forgotPassword).toHaveBeenCalledWith('patient@clinic.vn');
    });
    expect(
      await screen.findByText(/hướng dẫn đặt lại mật khẩu đã được gửi/i),
    ).toBeInTheDocument();
    view.unmount();

    renderAppAt('/auth/reset-password?token=reset-token-abc');
    await user.type(screen.getByLabelText(/^mật khẩu mới/i), 'NewStrong@2026');
    await user.type(screen.getByLabelText(/^xác nhận mật khẩu mới/i), 'NewStrong@2026');
    await user.click(screen.getByRole('button', { name: /xác nhận đặt lại mật khẩu/i }));

    await waitFor(() => {
      expect(authApi.resetPassword).toHaveBeenCalledWith({
        token: 'reset-token-abc',
        newPassword: 'NewStrong@2026',
        confirmPassword: 'NewStrong@2026',
      });
    });
    expect(
      await screen.findByText(/Vui lòng đăng nhập lại bằng mật khẩu mới/i),
    ).toBeInTheDocument();
  });
});
