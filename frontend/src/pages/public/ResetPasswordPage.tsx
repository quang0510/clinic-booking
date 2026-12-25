import { ArrowLeft, CheckCircle2, Eye, EyeOff, KeyRound } from 'lucide-react';
import { useState, type FormEvent } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { authApi } from '../../api/authApi';
import { AlertBanner } from '../../components/AlertBanner';
import { normalizeApiError } from '../../utils/errorHandler';
import { evaluatePasswordRules, STRONG_PASSWORD_REGEX } from '../../utils/validation';
import { AuthShowcaseLayout } from './AuthShowcaseLayout';

export function ResetPasswordPage() {
  const [searchParams] = useSearchParams();
  const initialToken = searchParams.get('token') ?? '';

  const [token, setToken] = useState(initialToken);
  const [newPassword, setNewPassword] = useState('');
  const [confirmPassword, setConfirmPassword] = useState('');
  const [showPasswords, setShowPasswords] = useState(false);
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({});
  const [apiError, setApiError] = useState<string | null>(null);
  const [successMessage, setSuccessMessage] = useState<string | null>(null);
  const [isSubmitting, setIsSubmitting] = useState(false);

  const passwordRules = evaluatePasswordRules(newPassword);

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const errors: Record<string, string> = {};

    if (!token.trim()) {
      errors.token = 'Mã đặt lại mật khẩu không được để trống.';
    }
    if (!newPassword) {
      errors.newPassword = 'Mật khẩu mới không được để trống.';
    } else if (!STRONG_PASSWORD_REGEX.test(newPassword)) {
      errors.newPassword =
        'Mật khẩu mới dài 8–64 ký tự, gồm chữ hoa, chữ thường, chữ số và ký tự đặc biệt.';
    }
    if (!confirmPassword) {
      errors.confirmPassword = 'Xác nhận mật khẩu mới không được để trống.';
    } else if (confirmPassword !== newPassword) {
      errors.confirmPassword = 'Mật khẩu xác nhận không khớp.';
    }

    if (Object.keys(errors).length > 0) {
      setFieldErrors(errors);
      return;
    }

    setFieldErrors({});
    setApiError(null);
    setSuccessMessage(null);
    setIsSubmitting(true);

    try {
      const response = await authApi.resetPassword({
        token: token.trim(),
        newPassword,
        confirmPassword,
      });
      setSuccessMessage(
        response.message || 'Đặt lại mật khẩu thành công. Bạn có thể đăng nhập bằng mật khẩu mới.',
      );
      setNewPassword('');
      setConfirmPassword('');
    } catch (err) {
      const normalized = normalizeApiError(err);
      setFieldErrors(normalized.fieldErrors);
      setApiError(normalized.message);
    } finally {
      setIsSubmitting(false);
    }
  }

  return (
    <AuthShowcaseLayout showTabs={false}>
      <h2 className="auth-heading">Đặt lại mật khẩu</h2>
      <p className="auth-subheading">
        Thiết lập mật khẩu mới đạt chuẩn bảo mật BR-02 cho tài khoản của bạn.
      </p>

      <div className="form-stack">
        {successMessage && (
          <AlertBanner variant="success" title="Đặt lại mật khẩu thành công">
            {successMessage}
          </AlertBanner>
        )}

        {apiError && <AlertBanner variant="error">{apiError}</AlertBanner>}

        {!successMessage && (
          <form className="form-stack" onSubmit={handleSubmit} noValidate>
            {!initialToken && (
              <div className="form-field">
                <label htmlFor="reset-token" className="form-label">
                  Mã xác thực (Token từ Email)<span className="form-required">*</span>
                </label>
                <input
                  id="reset-token"
                  type="text"
                  placeholder="Dán mã đặt lại mật khẩu nhận được trong email"
                  className={`form-input ${fieldErrors.token ? 'is-invalid' : ''}`}
                  value={token}
                  disabled={isSubmitting}
                  onChange={(e) => {
                    setToken(e.target.value);
                    if (fieldErrors.token) setFieldErrors((p) => ({ ...p, token: '' }));
                  }}
                />
                {fieldErrors.token && (
                  <p className="field-error" role="alert">
                    {fieldErrors.token}
                  </p>
                )}
              </div>
            )}

            <div className="form-field">
              <label htmlFor="reset-new-password" className="form-label">
                Mật khẩu mới<span className="form-required">*</span>
              </label>
              <div className="input-wrapper">
                <input
                  id="reset-new-password"
                  type={showPasswords ? 'text' : 'password'}
                  autoComplete="new-password"
                  className={`form-input has-trailing ${fieldErrors.newPassword ? 'is-invalid' : ''}`}
                  value={newPassword}
                  disabled={isSubmitting}
                  onChange={(e) => {
                    setNewPassword(e.target.value);
                    if (fieldErrors.newPassword) {
                      setFieldErrors((p) => ({ ...p, newPassword: '' }));
                    }
                  }}
                />
                <button
                  type="button"
                  className="input-trailing-btn"
                  aria-label={showPasswords ? 'Ẩn mật khẩu' : 'Hiện mật khẩu'}
                  onClick={() => setShowPasswords((prev) => !prev)}
                >
                  {showPasswords ? <EyeOff size={17} /> : <Eye size={17} />}
                </button>
              </div>
              {fieldErrors.newPassword && (
                <p className="field-error" role="alert">
                  {fieldErrors.newPassword}
                </p>
              )}

              <div className="password-rules" aria-label="Tiêu chuẩn mật khẩu mạnh">
                <span className={`password-rule-item ${passwordRules.minLength ? 'is-valid' : ''}`}>
                  <CheckCircle2 size={13} /> 8–64 ký tự
                </span>
                <span className={`password-rule-item ${passwordRules.hasUppercase ? 'is-valid' : ''}`}>
                  <CheckCircle2 size={13} /> Có chữ in hoa (A–Z)
                </span>
                <span className={`password-rule-item ${passwordRules.hasLowercase ? 'is-valid' : ''}`}>
                  <CheckCircle2 size={13} /> Có chữ thường (a–z)
                </span>
                <span className={`password-rule-item ${passwordRules.hasDigit ? 'is-valid' : ''}`}>
                  <CheckCircle2 size={13} /> Có chữ số (0–9)
                </span>
                <span className={`password-rule-item ${passwordRules.hasSpecialChar ? 'is-valid' : ''}`}>
                  <CheckCircle2 size={13} /> Có ký tự đặc biệt
                </span>
              </div>
            </div>

            <div className="form-field">
              <label htmlFor="reset-confirm-password" className="form-label">
                Xác nhận mật khẩu mới<span className="form-required">*</span>
              </label>
              <input
                id="reset-confirm-password"
                type={showPasswords ? 'text' : 'password'}
                autoComplete="new-password"
                className={`form-input ${fieldErrors.confirmPassword ? 'is-invalid' : ''}`}
                value={confirmPassword}
                disabled={isSubmitting}
                onChange={(e) => {
                  setConfirmPassword(e.target.value);
                  if (fieldErrors.confirmPassword) {
                    setFieldErrors((p) => ({ ...p, confirmPassword: '' }));
                  }
                }}
              />
              {fieldErrors.confirmPassword && (
                <p className="field-error" role="alert">
                  {fieldErrors.confirmPassword}
                </p>
              )}
            </div>

            <button type="submit" className="btn btn-primary btn-full" disabled={isSubmitting}>
              <KeyRound size={17} aria-hidden="true" />
              <span>{isSubmitting ? 'Đang cập nhật...' : 'Xác nhận đặt lại mật khẩu'}</span>
            </button>
          </form>
        )}

        <Link to="/auth/login" className="btn btn-secondary btn-full">
          <ArrowLeft size={16} aria-hidden="true" />
          <span>Quay lại trang đăng nhập</span>
        </Link>
      </div>
    </AuthShowcaseLayout>
  );
}
