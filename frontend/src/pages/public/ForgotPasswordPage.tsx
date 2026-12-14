import { ArrowLeft, Mail } from 'lucide-react';
import { useState, type FormEvent } from 'react';
import { Link } from 'react-router-dom';
import { AlertBanner } from '../../components/AlertBanner';
import { EMAIL_REGEX } from '../../utils/validation';
import { AuthShowcaseLayout } from './AuthShowcaseLayout';

export function ForgotPasswordPage() {
  const [email, setEmail] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [submitted, setSubmitted] = useState(false);

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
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
    setSubmitted(true);
  }

  return (
    <AuthShowcaseLayout showTabs={false}>
      <h2 className="auth-heading">Quên mật khẩu</h2>
      <p className="auth-subheading">
        Nhập email đã đăng ký để nhận hướng dẫn đặt lại mật khẩu (tích hợp hoàn chỉnh cùng API
        FR-AUTH-04 ở Task T08).
      </p>

      <div className="form-stack">
        {submitted && (
          <AlertBanner variant="info" title="Yêu cầu đã được ghi nhận">
            Nếu email tồn tại trong hệ thống, mã OTP đặt lại mật khẩu sẽ được gửi trong ít phút.
            (Đang chờ nối API <code>/api/v1/auth/forgot-password</code> ở T08.)
          </AlertBanner>
        )}

        <form className="form-stack" onSubmit={handleSubmit} noValidate>
          <div className="form-field">
            <label htmlFor="forgot-email" className="form-label">
              Email đăng ký<span className="form-required">*</span>
            </label>
            <input
              id="forgot-email"
              type="email"
              placeholder="vd: benhnhan@email.com"
              className={`form-input ${error ? 'is-invalid' : ''}`}
              value={email}
              onChange={(e) => {
                setEmail(e.target.value);
                setError(null);
              }}
            />
            {error && (
              <p className="field-error" role="alert">
                {error}
              </p>
            )}
          </div>

          <button type="submit" className="btn btn-primary btn-full">
            <Mail size={17} aria-hidden="true" />
            <span>Gửi yêu cầu đặt lại mật khẩu</span>
          </button>
        </form>

        <Link to="/auth/login" className="btn btn-ghost">
          <ArrowLeft size={16} aria-hidden="true" />
          <span>Quay lại đăng nhập</span>
        </Link>
      </div>
    </AuthShowcaseLayout>
  );
}
