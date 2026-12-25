import { useEffect } from 'react';
import { useNavigate } from 'react-router-dom';
import { useAuth } from '../../hooks/useAuth';
import { ROLE_DEFAULT_ROUTES, type AuthResponse, type Role } from '../../types/auth';
import { AuthShowcaseLayout } from './AuthShowcaseLayout';

const VALID_ROLES = new Set<Role>(['PATIENT', 'DOCTOR', 'RECEPTIONIST', 'ADMIN']);

export function OAuth2CallbackPage() {
  const { completeOAuth2Login } = useAuth();
  const navigate = useNavigate();

  useEffect(() => {
    const rawHash = window.location.hash.startsWith('#')
      ? window.location.hash.slice(1)
      : window.location.hash;
    const params = new URLSearchParams(rawHash || window.location.search);

    const errorMessage = params.get('error');
    if (errorMessage) {
      navigate('/auth/login', {
        replace: true,
        state: { oauthError: errorMessage },
      });
      return;
    }

    const accessToken = params.get('accessToken');
    const refreshToken = params.get('refreshToken') ?? '';
    const userIdRaw = params.get('userId');
    const parsedUserId = userIdRaw ? Number(userIdRaw) : Number.NaN;
    const fullName = params.get('fullName');
    const email = params.get('email');
    const roleRaw = params.get('role') as Role | null;
    const expiresInRaw = Number(params.get('expiresIn') || 1800);

    if (
      !accessToken ||
      !Number.isFinite(parsedUserId) ||
      parsedUserId <= 0 ||
      !fullName ||
      !email ||
      !roleRaw ||
      !VALID_ROLES.has(roleRaw)
    ) {
      navigate('/auth/login', {
        replace: true,
        state: {
          oauthError: 'Phản hồi xác thực từ bên thứ ba không đầy đủ. Vui lòng thử đăng nhập lại.',
        },
      });
      return;
    }

    const authResponse: AuthResponse = {
      accessToken,
      refreshToken,
      tokenType: 'Bearer',
      expiresIn: Number.isFinite(expiresInRaw) && expiresInRaw > 0 ? expiresInRaw : 1800,
      user: {
        id: parsedUserId,
        fullName,
        email,
        role: roleRaw,
      },
    };

    completeOAuth2Login(authResponse);
    navigate(ROLE_DEFAULT_ROUTES[roleRaw], { replace: true });
  }, [completeOAuth2Login, navigate]);

  return (
    <AuthShowcaseLayout>
      <h2 className="auth-heading">Đang hoàn tất đăng nhập...</h2>
      <p className="auth-subheading">
        Hệ thống đang xác thực phiên làm việc từ tài khoản bên thứ ba, vui lòng chờ trong giây lát.
      </p>
      <div className="oauth-callback-loading" role="status" aria-live="polite">
        <span className="spinner" aria-hidden="true" />
        <span>Đang đồng bộ thông tin tài khoản Bệnh nhân...</span>
      </div>
    </AuthShowcaseLayout>
  );
}
