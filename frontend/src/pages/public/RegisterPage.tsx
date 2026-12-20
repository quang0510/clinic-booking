import { Check, Circle, Eye, EyeOff, UserPlus } from 'lucide-react';
import { useState, type FormEvent } from 'react';
import { Link, Navigate, useNavigate } from 'react-router-dom';
import { AlertBanner } from '../../components/AlertBanner';
import { SocialAuthButtons } from '../../components/SocialAuthButtons';
import { useAuth } from '../../hooks/useAuth';
import { ROLE_DEFAULT_ROUTES, type RegisterRequest } from '../../types/auth';
import { normalizeApiError } from '../../utils/errorHandler';
import { evaluatePasswordRules, validateRegisterForm } from '../../utils/validation';
import { AuthShowcaseLayout } from './AuthShowcaseLayout';

const INITIAL_FORM: RegisterRequest = {
  fullName: '',
  email: '',
  phone: '',
  password: '',
  confirmPassword: '',
  acceptTerms: false,
};

export function RegisterPage() {
  const { isAuthenticated, user, register } = useAuth();
  const navigate = useNavigate();

  const [form, setForm] = useState<RegisterRequest>(INITIAL_FORM);
  const [showPassword, setShowPassword] = useState(false);
  const [showConfirmPassword, setShowConfirmPassword] = useState(false);
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({});
  const [submitError, setSubmitError] = useState<string | null>(null);
  const [isSubmitting, setIsSubmitting] = useState(false);

  if (isAuthenticated && user) {
    return <Navigate to={ROLE_DEFAULT_ROUTES[user.role]} replace />;
  }

  const passwordRules = evaluatePasswordRules(form.password);

  function updateField<K extends keyof RegisterRequest>(field: K, value: RegisterRequest[K]) {
    setForm((prev) => ({ ...prev, [field]: value }));
    if (fieldErrors[field]) {
      setFieldErrors((prev) => {
        const next = { ...prev };
        delete next[field];
        return next;
      });
    }
    if (submitError) setSubmitError(null);
  }

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setSubmitError(null);

    const errors = validateRegisterForm(form);
    if (Object.keys(errors).length > 0) {
      setFieldErrors(errors);
      return;
    }

    setFieldErrors({});
    setIsSubmitting(true);

    try {
      const result = await register(form);
      navigate('/auth/login', {
        replace: true,
        state: {
          registeredEmail: result.email,
          registeredMessage: `${result.message} Mã bệnh nhân của bạn là ${result.patientCode}. Vui lòng đăng nhập để đặt lịch khám.`,
        },
      });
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
      <h2 className="auth-heading">Đăng ký tài khoản bệnh nhân</h2>
      <p className="auth-subheading">
        Tạo hồ sơ bệnh nhân để đặt lịch khám, theo dõi kết quả và nhận nhắc lịch tự động.
      </p>

      <div className="form-stack">
        {submitError && <AlertBanner variant="error">{submitError}</AlertBanner>}

        <form className="form-stack" onSubmit={handleSubmit} noValidate>
          <div className="form-field">
            <label htmlFor="register-fullName" className="form-label">
              Họ và tên<span className="form-required">*</span>
            </label>
            <input
              id="register-fullName"
              name="fullName"
              type="text"
              autoComplete="name"
              placeholder="Nguyễn Văn An"
              className={`form-input ${fieldErrors.fullName ? 'is-invalid' : ''}`}
              value={form.fullName}
              onChange={(e) => updateField('fullName', e.target.value)}
              aria-invalid={Boolean(fieldErrors.fullName)}
              disabled={isSubmitting}
            />
            {fieldErrors.fullName && (
              <p className="field-error" role="alert">
                {fieldErrors.fullName}
              </p>
            )}
          </div>

          <div className="form-field">
            <label htmlFor="register-email" className="form-label">
              Email<span className="form-required">*</span>
            </label>
            <input
              id="register-email"
              name="email"
              type="email"
              autoComplete="email"
              placeholder="nguyenvanan@email.com"
              className={`form-input ${fieldErrors.email ? 'is-invalid' : ''}`}
              value={form.email}
              onChange={(e) => updateField('email', e.target.value)}
              aria-invalid={Boolean(fieldErrors.email)}
              disabled={isSubmitting}
            />
            {fieldErrors.email && (
              <p className="field-error" role="alert">
                {fieldErrors.email}
              </p>
            )}
          </div>

          <div className="form-field">
            <label htmlFor="register-phone" className="form-label">
              Số điện thoại<span className="form-required">*</span>
            </label>
            <input
              id="register-phone"
              name="phone"
              type="tel"
              autoComplete="tel"
              placeholder="0912345678 hoặc +84912345678"
              className={`form-input ${fieldErrors.phone ? 'is-invalid' : ''}`}
              value={form.phone}
              onChange={(e) => updateField('phone', e.target.value)}
              aria-invalid={Boolean(fieldErrors.phone)}
              disabled={isSubmitting}
            />
            {fieldErrors.phone && (
              <p className="field-error" role="alert">
                {fieldErrors.phone}
              </p>
            )}
          </div>

          <div className="form-field">
            <label htmlFor="register-password" className="form-label">
              Mật khẩu<span className="form-required">*</span>
            </label>
            <div className="input-wrapper">
              <input
                id="register-password"
                name="password"
                type={showPassword ? 'text' : 'password'}
                autoComplete="new-password"
                placeholder="Tối thiểu 8 ký tự mạnh"
                className={`form-input has-trailing ${fieldErrors.password ? 'is-invalid' : ''}`}
                value={form.password}
                onChange={(e) => updateField('password', e.target.value)}
                aria-invalid={Boolean(fieldErrors.password)}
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
            <div className="password-rules" aria-label="Tiêu chuẩn mật khẩu">
              <span className={`password-rule-item ${passwordRules.minLength ? 'is-valid' : ''}`}>
                {passwordRules.minLength ? <Check size={14} /> : <Circle size={12} />}
                8–64 ký tự
              </span>
              <span className={`password-rule-item ${passwordRules.hasUppercase ? 'is-valid' : ''}`}>
                {passwordRules.hasUppercase ? <Check size={14} /> : <Circle size={12} />}
                Có chữ in hoa (A–Z)
              </span>
              <span className={`password-rule-item ${passwordRules.hasLowercase ? 'is-valid' : ''}`}>
                {passwordRules.hasLowercase ? <Check size={14} /> : <Circle size={12} />}
                Có chữ thường (a–z)
              </span>
              <span className={`password-rule-item ${passwordRules.hasDigit ? 'is-valid' : ''}`}>
                {passwordRules.hasDigit ? <Check size={14} /> : <Circle size={12} />}
                Có chữ số (0–9)
              </span>
              <span className={`password-rule-item ${passwordRules.hasSpecialChar ? 'is-valid' : ''}`}>
                {passwordRules.hasSpecialChar ? <Check size={14} /> : <Circle size={12} />}
                Có ký tự đặc biệt (!@#...)
              </span>
            </div>
            {fieldErrors.password && (
              <p className="field-error" role="alert">
                {fieldErrors.password}
              </p>
            )}
          </div>

          <div className="form-field">
            <label htmlFor="register-confirmPassword" className="form-label">
              Xác nhận mật khẩu<span className="form-required">*</span>
            </label>
            <div className="input-wrapper">
              <input
                id="register-confirmPassword"
                name="confirmPassword"
                type={showConfirmPassword ? 'text' : 'password'}
                autoComplete="new-password"
                placeholder="Nhập lại mật khẩu"
                className={`form-input has-trailing ${fieldErrors.confirmPassword ? 'is-invalid' : ''}`}
                value={form.confirmPassword}
                onChange={(e) => updateField('confirmPassword', e.target.value)}
                aria-invalid={Boolean(fieldErrors.confirmPassword)}
                disabled={isSubmitting}
              />
              <button
                type="button"
                className="input-trailing-btn"
                onClick={() => setShowConfirmPassword((prev) => !prev)}
                aria-label={showConfirmPassword ? 'Ẩn xác nhận mật khẩu' : 'Hiện xác nhận mật khẩu'}
                disabled={isSubmitting}
              >
                {showConfirmPassword ? <EyeOff size={18} /> : <Eye size={18} />}
              </button>
            </div>
            {fieldErrors.confirmPassword && (
              <p className="field-error" role="alert">
                {fieldErrors.confirmPassword}
              </p>
            )}
          </div>

          <div className="form-field">
            <label className="checkbox-label" htmlFor="register-acceptTerms">
              <input
                id="register-acceptTerms"
                name="acceptTerms"
                type="checkbox"
                checked={form.acceptTerms}
                onChange={(e) => updateField('acceptTerms', e.target.checked)}
                disabled={isSubmitting}
              />
              <span>
                Tôi đồng ý với <strong>Chính sách bảo mật dữ liệu y tế</strong> và điều khoản sử
                dụng dịch vụ của Phòng khám CABS.
              </span>
            </label>
            {fieldErrors.acceptTerms && (
              <p className="field-error" role="alert">
                {fieldErrors.acceptTerms}
              </p>
            )}
          </div>

          <button type="submit" className="btn btn-primary btn-full" disabled={isSubmitting}>
            {isSubmitting ? (
              <>
                <span className="spinner" aria-hidden="true" />
                <span>Đang tạo tài khoản...</span>
              </>
            ) : (
              <>
                <UserPlus size={17} aria-hidden="true" />
                <span>Đăng ký tài khoản bệnh nhân</span>
              </>
            )}
          </button>
        </form>

        <SocialAuthButtons mode="register" disabled={isSubmitting} />
      </div>

      <p className="auth-divider-note">
        Đã có tài khoản?{' '}
        <Link to="/auth/login">
          <strong>Đăng nhập ngay</strong>
        </Link>
      </p>
    </AuthShowcaseLayout>
  );
}
