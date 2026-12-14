import { Link } from 'react-router-dom';
import { useAuth } from '../hooks/useAuth';
import { ROLE_LABELS } from '../types/auth';

interface ScreenPlaceholderProps {
  screenCode: string;
  title: string;
  description: string;
  plannedTask: string;
}

export function ScreenPlaceholder({
  screenCode,
  title,
  description,
  plannedTask,
}: ScreenPlaceholderProps) {
  const { user } = useAuth();

  return (
    <section className="card screen-placeholder">
      <div>
        <span className="badge badge-primary">
          {screenCode} • {plannedTask}
        </span>
      </div>
      <h1>{title}</h1>
      <p>{description}</p>
      {user && (
        <p>
          Đang truy cập với tài khoản <strong>{user.fullName}</strong> ({ROLE_LABELS[user.role]}).
        </p>
      )}
      <div>
        <Link to="/" className="btn btn-secondary">
          Về Trang chủ
        </Link>
      </div>
    </section>
  );
}
