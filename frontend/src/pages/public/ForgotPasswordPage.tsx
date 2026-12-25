import { ArrowLeft, KeyRound, Mail } from 'lucide-react';
import { useState, type FormEvent } from 'react';
import { Link } from 'react-router-dom';
import { authApi } from '../../api/authApi';
import { AlertBanner } from '../../components/AlertBanner';
import { normalizeApiError } from '../../utils/errorHandler';
import { EMAIL_REGEX } from '../../utils/validation';
import { AuthShowcaseLayout } from './AuthShowcaseLayout';

export function ForgotPasswordPage() {
  const [email, setEmail] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [apiError, setApiError] = useState<string | null>(null);
  const [successMessage, setSuccessMessage] = useState<string | null>(null);
  const [isSubmitting, setIsSubmitting] = useState(false);

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const trimmed = email.trim();
    if (!trimmed) {
      setError('Email không được để trống.');
      return;
    }
    if (!EMAIL_REGEX.test(trimmed)) {
      setError('Email không đúng định dạng.');
      return;
    }

    setError(null);
    setApiError(null);
    setSuccessMessage(null);
    setIsSubmitting(true);

    try {
      const response = await authApi.forgotPassword(trimmed);
      setSuccessMessage(
        response.message ||
          'Nếu email tồn tại trong hệ thống, hướng dẫn đặt lại mật khẩu đã được gửi vào hộp thư của bạn.',
      );
    } catch (err) {
      setApiError(normalizeApiError(err).message);
    } finally {
      setIsSubmitting(false);
    }
  }

  return (
    <AuthShowcaseLayout showTabs={false}>
      <h2 className="auth-heading">Quên mật khẩu</h2>
      <p className="auth-subheading">
        Nhập email đã đăng ký để nhận liên kết đặt lại mật khẩu an toàn (hiệu lực 15 phút).
      </p>

      <div className="form-stack">
        {successMessage && (
          <AlertBanner variant="success" title="Yêu cầu đã được ghi nhận">
            {successMessage}
          </AlertBanner>
        )}

        {apiError && <AlertBanner variant="error">{apiError}</AlertBanner>}

        <form className="form-stack" onSubmit={handleSubmit} noValidate>
          <div className="form-field">
            <label htmlFor="forgot-email" className="form-label">
              Email đăng ký<span className="form-required">*</span>
            </label>
            <input
              id="forgot-email"
              type="email"
              autoComplete="email"
              placeholder="vd: benhnhan@email.com"
              className={`form-input ${error ? 'is-invalid' : ''}`}
              value={email}
              disabled={isSubmitting}
              onChange={(e) => {
                setEmail(e.target.value);
                setError(null);
                setApiError(null);
              }}
            />
            {error && (
              <p className="field-error" role="alert">
                {error}
              </p>
            )}
          </div>

          <button type="submit" className="btn btn-primary btn-full" disabled={isSubmitting}>
            <Mail size={17} aria-hidden="true" />
            <span>{isSubmitting ? 'Đang gửi yêu cầu...' : 'Gửi yêu cầu đặt lại mật khẩu'}</span>
          </button>
        </form>

        <div className="auth-footer-links">
          <Link to="/auth/login" className="btn btn-ghost">
            <ArrowLeft size={16} aria-hidden="true" />
            <span>Quay lại đăng nhập</span>
          </Link>
          <Link to="/auth/reset-password" className="btn btn-ghost">
            <KeyRound size={15} aria-hidden="true" />
            <span>Đã có mã đặt lại?</span>
          </Link>
        </div>
      </div>
    </AuthShowcaseLayout>
  );
}
