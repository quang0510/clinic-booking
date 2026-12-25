import { Eye, EyeOff, LogIn } from 'lucide-react';
import { useState, type FormEvent } from 'react';
import { Link, Navigate, useLocation, useNavigate } from 'react-router-dom';
import { AlertBanner } from '../../components/AlertBanner';
import { SocialAuthButtons } from '../../components/SocialAuthButtons';
import { useAuth } from '../../hooks/useAuth';
import { ROLE_DEFAULT_ROUTES } from '../../types/auth';
import { normalizeApiError } from '../../utils/errorHandler';
import { validateLoginForm } from '../../utils/validation';
import { AuthShowcaseLayout } from './AuthShowcaseLayout';

interface LoginLocationState {
  from?: string;
  registeredEmail?: string;
  registeredMessage?: string;
  oauthError?: string;
}

export function LoginPage() {
  const { isAuthenticated, user, login, sessionExpiredNotice, clearSessionExpiredNotice } =
    useAuth();
  const navigate = useNavigate();
  const location = useLocation();
  const state = (location.state as LoginLocationState | null) ?? null;

  const [email, setEmail] = useState(state?.registeredEmail ?? '');
  const [password, setPassword] = useState('');
  const [showPassword, setShowPassword] = useState(false);
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({});
  const [submitError, setSubmitError] = useState<string | null>(null);
  const [isSubmitting, setIsSubmitting] = useState(false);

  if (isAuthenticated && user) {
    return <Navigate to={ROLE_DEFAULT_ROUTES[user.role]} replace />;
  }

  function handleFieldChange(field: 'email' | 'password', value: string) {
    if (field === 'email') setEmail(value);
    if (field === 'password') setPassword(value);

    if (fieldErrors[field]) {
      setFieldErrors((prev) => {
        const next = { ...prev };
        delete next[field];
        return next;
      });
    }
    if (submitError) setSubmitError(null);
    if (sessionExpiredNotice) clearSessionExpiredNotice();
  }

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setSubmitError(null);

    const errors = validateLoginForm({ email, password });
    if (Object.keys(errors).length > 0) {
      setFieldErrors(errors);
      return;
    }

    setFieldErrors({});
    setIsSubmitting(true);

    try {
      const response = await login({ email, password });
      const role = response.user.role;
      const requestedFrom = state?.from;
      const isSafeRelativePath =
        typeof requestedFrom === 'string' &&
        /^\/(?!\/)/.test(requestedFrom) &&
        !requestedFrom.startsWith('/auth');
      const isRoleCompatible =
        isSafeRelativePath &&
        ((requestedFrom.startsWith('/patient') && role === 'PATIENT') ||
          (requestedFrom.startsWith('/doctor') && role === 'DOCTOR') ||
          (requestedFrom.startsWith('/receptionist') &&
            (role === 'RECEPTIONIST' || role === 'ADMIN')) ||
          (requestedFrom.startsWith('/admin') && (role === 'ADMIN' || role === 'RECEPTIONIST')) ||
          requestedFrom === '/' ||
          requestedFrom.startsWith('/doctors') ||
          requestedFrom === '/profile' ||
          requestedFrom === '/notifications');

      const targetRoute = isRoleCompatible ? requestedFrom : ROLE_DEFAULT_ROUTES[role];
      navigate(targetRoute, { replace: true });
    } catch (error) {
      const normalized = normalizeApiError(error);
      setFieldErrors(normalized.fieldErrors);
      setSubmitError(normalized.message);
    } finally {
      setIsSubmitting(false);
    }
  }

  return (
    <AuthShowcaseLayout>
      <h2 className="auth-heading">Đăng nhập hệ thống</h2>
      <p className="auth-subheading">
        Dùng cho Bệnh nhân, Bác sĩ, Lễ tân và Quản trị viên phòng khám.
      </p>

      <div className="form-stack">
        {state?.registeredMessage && (
          <AlertBanner variant="success" title="Đăng ký thành công">
            {state.registeredMessage}
          </AlertBanner>
        )}

        {sessionExpiredNotice && (
          <AlertBanner variant="warning" title="Phiên làm việc đã hết hạn">
            {sessionExpiredNotice}
          </AlertBanner>
        )}

        {submitError && <AlertBanner variant="error">{submitError}</AlertBanner>}
        {!submitError && state?.oauthError && (
          <AlertBanner variant="error" title="Đăng nhập bên thứ ba không thành công">
            {state.oauthError}
          </AlertBanner>
        )}

        <form className="form-stack" onSubmit={handleSubmit} noValidate>
          <div className="form-field">
            <label htmlFor="login-email" className="form-label">
              Email<span className="form-required">*</span>
            </label>
            <input
              id="login-email"
              name="email"
              type="email"
              autoComplete="email"
              placeholder="vd: benhnhan@email.com"
              className={`form-input ${fieldErrors.email ? 'is-invalid' : ''}`}
              value={email}
              onChange={(e) => handleFieldChange('email', e.target.value)}
              aria-invalid={Boolean(fieldErrors.email)}
              aria-describedby={fieldErrors.email ? 'login-email-error' : undefined}
              disabled={isSubmitting}
            />
            {fieldErrors.email && (
              <p id="login-email-error" className="field-error" role="alert">
                {fieldErrors.email}
              </p>
            )}
          </div>

          <div className="form-field">
            <label htmlFor="login-password" className="form-label">
              Mật khẩu<span className="form-required">*</span>
            </label>
            <div className="input-wrapper">
              <input
                id="login-password"
                name="password"
                type={showPassword ? 'text' : 'password'}
                autoComplete="current-password"
                placeholder="Nhập mật khẩu của bạn"
                className={`form-input has-trailing ${fieldErrors.password ? 'is-invalid' : ''}`}
                value={password}
                onChange={(e) => handleFieldChange('password', e.target.value)}
                aria-invalid={Boolean(fieldErrors.password)}
                aria-describedby={fieldErrors.password ? 'login-password-error' : undefined}
                disabled={isSubmitting}
              />
              <button
                type="button"
                className="input-trailing-btn"
                onClick={() => setShowPassword((prev) => !prev)}
                aria-label={showPassword ? 'Ẩn mật khẩu' : 'Hiện mật khẩu'}
                disabled={isSubmitting}
              >
                {showPassword ? <EyeOff size={18} /> : <Eye size={18} />}
              </button>
            </div>
            {fieldErrors.password && (
              <p id="login-password-error" className="field-error" role="alert">
                {fieldErrors.password}
              </p>
            )}
          </div>

          <div className="auth-footer-links">
            <span className="field-hint">Tài khoản tự khóa 15 phút nếu sai mật khẩu 5 lần liên tiếp.</span>
            <Link to="/auth/forgot-password">Quên mật khẩu?</Link>
          </div>

          <button type="submit" className="btn btn-primary btn-full" disabled={isSubmitting}>
            {isSubmitting ? (
              <>
                <span className="spinner" aria-hidden="true" />
                <span>Đang đăng nhập...</span>
              </>
            ) : (
              <>
                <LogIn size={17} aria-hidden="true" />
                <span>Đăng nhập</span>
              </>
            )}
          </button>
        </form>

        <SocialAuthButtons mode="login" disabled={isSubmitting} />
      </div>

      <p className="auth-divider-note">
        Chưa có tài khoản bệnh nhân?{' '}
        <Link to="/auth/register">
          <strong>Đăng ký ngay</strong>
        </Link>
      </p>
    </AuthShowcaseLayout>
  );
}
