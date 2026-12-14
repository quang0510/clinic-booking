import { ShieldAlert } from 'lucide-react';
import { Link } from 'react-router-dom';
import { useAuth } from '../../hooks/useAuth';
import { ROLE_DEFAULT_ROUTES, ROLE_LABELS } from '../../types/auth';

export function ForbiddenPage() {
  const { user } = useAuth();

  return (
    <section className="card screen-placeholder">
      <div style={{ display: 'flex', alignItems: 'center', gap: 10, color: 'var(--color-danger)' }}>
        <ShieldAlert size={26} aria-hidden="true" />
        <h1>403 — Không có quyền truy cập</h1>
      </div>
      <p>
        Tài khoản hiện tại{user ? ` (${ROLE_LABELS[user.role]})` : ''} không được phép truy cập
        chức năng này theo phân quyền RBAC của phòng khám.
      </p>
      <div style={{ display: 'flex', gap: 10, flexWrap: 'wrap' }}>
        {user ? (
          <Link to={ROLE_DEFAULT_ROUTES[user.role]} className="btn btn-primary">
            Quay về trang chính của {ROLE_LABELS[user.role]}
          </Link>
        ) : (
          <Link to="/auth/login" className="btn btn-primary">
            Đăng nhập
          </Link>
        )}
        <Link to="/" className="btn btn-secondary">
          Về Trang chủ
        </Link>
      </div>
    </section>
  );
}
