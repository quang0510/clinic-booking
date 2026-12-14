import { AlertCircle, AlertTriangle, CheckCircle2, Info } from 'lucide-react';
import type { ReactNode } from 'react';

type AlertVariant = 'error' | 'success' | 'warning' | 'info';

interface AlertBannerProps {
  variant: AlertVariant;
  title?: string;
  children: ReactNode;
}

const ICONS: Record<AlertVariant, typeof AlertCircle> = {
  error: AlertCircle,
  success: CheckCircle2,
  warning: AlertTriangle,
  info: Info,
};

export function AlertBanner({ variant, title, children }: AlertBannerProps) {
  const Icon = ICONS[variant];

  return (
    <div className={`alert alert-${variant}`} role="alert">
      <Icon className="alert-icon" size={18} aria-hidden="true" />
      <div className="alert-content">
        {title && <p className="alert-title">{title}</p>}
        <div>{children}</div>
      </div>
    </div>
  );
}
