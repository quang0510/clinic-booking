import { useState } from 'react';
import { authApi } from '../api/authApi';
import type { OAuth2ProviderId } from '../types/auth';
import { AlertBanner } from './AlertBanner';

interface SocialAuthButtonsProps {
  mode: 'login' | 'register';
  disabled?: boolean;
}

function GoogleIcon({ size = 18 }: { size?: number }) {
  return (
    <svg width={size} height={size} viewBox="0 0 24 24" aria-hidden="true" className="social-logo-svg">
      <path
        fill="#4285F4"
        d="M23.49 12.27c0-.79-.07-1.54-.2-2.27H12v4.3h6.45a5.52 5.52 0 0 1-2.39 3.62v3h3.87c2.26-2.08 3.56-5.15 3.56-8.65Z"
      />
      <path
        fill="#34A853"
        d="M12 24c3.24 0 5.96-1.07 7.95-2.91l-3.87-3c-1.07.72-2.45 1.15-4.08 1.15-3.14 0-5.8-2.12-6.75-4.97H1.25v3.1A12 12 0 0 0 12 24Z"
      />
      <path
        fill="#FBBC05"
        d="M5.25 14.27a7.2 7.2 0 0 1 0-4.54V6.63H1.25a12 12 0 0 0 0 10.74l4-3.1Z"
      />
      <path
        fill="#EA4335"
        d="M12 4.76c1.76 0 3.34.61 4.59 1.8l3.44-3.44C17.95 1.19 15.24 0 12 0A12 12 0 0 0 1.25 6.63l4 3.1C6.2 6.88 8.86 4.76 12 4.76Z"
      />
    </svg>
  );
}

function FacebookIcon({ size = 18, variant = 'brand' }: { size?: number; variant?: 'brand' | 'white' }) {
  if (variant === 'white') {
    return (
      <svg width={size} height={size} viewBox="0 0 24 24" aria-hidden="true" className="social-logo-svg">
        <path
          fill="#FFFFFF"
          d="M13.5 21v-7.5h2.52l.38-2.93H13.5V8.7c0-.85.24-1.43 1.45-1.43h1.55V4.65c-.27-.04-1.19-.12-2.26-.12-2.24 0-3.77 1.37-3.77 3.88v2.16H7.94v2.93h2.53V21h3.03Z"
        />
      </svg>
    );
  }
  return (
    <svg width={size} height={size} viewBox="0 0 24 24" aria-hidden="true" className="social-logo-svg">
      <path
        fill="#1877F2"
        d="M24 12.07C24 5.41 18.63 0 12 0S0 5.41 0 12.07C0 18.1 4.39 23.1 10.13 24v-8.44H7.08v-3.49h3.05V9.41c0-3.02 1.79-4.69 4.53-4.69 1.31 0 2.68.24 2.68.24v2.96h-1.51c-1.49 0-1.95.93-1.95 1.88v2.27h3.33l-.53 3.49h-2.8V24C19.61 23.1 24 18.1 24 12.07Z"
      />
    </svg>
  );
}

export function SocialAuthButtons({ mode, disabled = false }: SocialAuthButtonsProps) {
  const [loadingProvider, setLoadingProvider] = useState<OAuth2ProviderId | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  const dividerLabel = mode === 'login' ? 'Hoặc đăng nhập bằng' : 'Hoặc đăng ký bằng';
  const googleLabel = mode === 'login' ? 'Tiếp tục với Google' : 'Đăng ký với Google';
  const facebookLabel = mode === 'login' ? 'Tiếp tục với Facebook' : 'Đăng ký với Facebook';

  async function handleSocialAuth(provider: OAuth2ProviderId) {
    setNotice(null);
    setLoadingProvider(provider);

    const providerName = provider === 'google' ? 'Google' : 'Facebook';
    const envVarHint =
      provider === 'google'
        ? 'GOOGLE_CLIENT_ID / GOOGLE_CLIENT_SECRET'
        : 'FACEBOOK_CLIENT_ID / FACEBOOK_CLIENT_SECRET';

    try {
      const providers = await authApi.getOAuth2Providers();
      const matched = providers.find((item) => item.id === provider);

      if (matched && !matched.configured) {
        setNotice(
          `Đăng nhập bằng ${providerName} chưa được cấu hình Client ID trên máy chủ. Vui lòng điền ${envVarHint} trong tệp .env và khởi động lại Backend.`,
        );
        setLoadingProvider(null);
        return;
      }

      window.location.assign(authApi.getOAuth2AuthorizationUrl(provider));
    } catch {
      setNotice(
        `Không thể kết nối máy chủ xác thực OAuth2 (${providerName}). Vui lòng kiểm tra Backend đang chạy và đã cấu hình ${envVarHint}.`,
      );
      setLoadingProvider(null);
    }
  }

  return (
    <div className="social-auth-block">
      <div className="social-auth-divider" role="separator" aria-label={dividerLabel}>
        <span>{dividerLabel}</span>
      </div>

      {notice && (
        <AlertBanner variant="info" title="Cấu hình OAuth2">
          {notice}
        </AlertBanner>
      )}

      {mode === 'login' ? (
        <div className="social-auth-grid">
          <button
            type="button"
            className="btn social-btn social-btn-google"
            onClick={() => void handleSocialAuth('google')}
            disabled={disabled || loadingProvider !== null}
          >
            <GoogleIcon size={18} />
            <span>{loadingProvider === 'google' ? 'Đang chuyển tới Google...' : 'Tiếp tục với Google'}</span>
          </button>

          <button
            type="button"
            className="btn social-btn social-btn-facebook"
            onClick={() => void handleSocialAuth('facebook')}
            disabled={disabled || loadingProvider !== null}
          >
            <FacebookIcon size={18} variant="brand" />
            <span>
              {loadingProvider === 'facebook' ? 'Đang chuyển tới Facebook...' : 'Tiếp tục với Facebook'}
            </span>
          </button>
        </div>
      ) : (
        <div className="social-auth-icons">
          <button
            type="button"
            className="social-icon-btn social-icon-btn-google"
            aria-label={googleLabel}
            title={googleLabel}
            onClick={() => void handleSocialAuth('google')}
            disabled={disabled || loadingProvider !== null}
          >
            {loadingProvider === 'google' ? (
              <span className="spinner" aria-hidden="true" />
            ) : (
              <GoogleIcon size={26} />
            )}
          </button>

          <button
            type="button"
            className="social-icon-btn social-icon-btn-facebook"
            aria-label={facebookLabel}
            title={facebookLabel}
            onClick={() => void handleSocialAuth('facebook')}
            disabled={disabled || loadingProvider !== null}
          >
            {loadingProvider === 'facebook' ? (
              <span className="spinner social-spinner-light" aria-hidden="true" />
            ) : (
              <FacebookIcon size={26} variant="white" />
            )}
          </button>
        </div>
      )}

      <p className="social-auth-footnote">
        Đăng nhập nhanh qua Google / Facebook áp dụng cho tài khoản <strong>Bệnh nhân</strong>.
      </p>
    </div>
  );
}
