import { CalendarCheck2, ShieldCheck, Sparkles, Stethoscope } from 'lucide-react';
import type { ReactNode } from 'react';
import { NavLink } from 'react-router-dom';

interface AuthShowcaseLayoutProps {
  children: ReactNode;
  showTabs?: boolean;
}

export function AuthShowcaseLayout({ children, showTabs = true }: AuthShowcaseLayoutProps) {
  return (
    <section className="auth-page">
      <div className="auth-showcase">
        <span className="auth-showcase-badge">
          <Stethoscope size={15} aria-hidden="true" />
          Hệ thống Đặt lịch Phòng khám Đa khoa
        </span>
        <h1>Chăm sóc sức khỏe chủ động, đặt lịch nhanh không chờ đợi</h1>
        <p>
          Nền tảng quản lý lịch hẹn và hồ sơ sức khỏe điện tử dành cho bệnh nhân, bác sĩ,
          lễ tân và quản trị viên phòng khám.
        </p>
        <ul className="auth-feature-list">
          <li className="auth-feature-item">
            <CalendarCheck2 size={18} aria-hidden="true" />
            <span>Chọn bác sĩ và khung giờ khám minh bạch, chống trùng lịch tức thì.</span>
          </li>
          <li className="auth-feature-item">
            <Sparkles size={18} aria-hidden="true" />
            <span>Trợ lý AI gợi ý chuyên khoa tham khảo và cảnh báo dấu hiệu cấp cứu 115.</span>
          </li>
          <li className="auth-feature-item">
            <ShieldCheck size={18} aria-hidden="true" />
            <span>Bảo mật dữ liệu y tế chuẩn RBAC 4 vai trò và xác thực JWT an toàn.</span>
          </li>
        </ul>
      </div>

      <div className="auth-card">
        {showTabs && (
          <div className="auth-tabs" role="tablist" aria-label="Chuyển đổi đăng nhập và đăng ký">
            <NavLink
              to="/auth/login"
              className={({ isActive }) => `auth-tab ${isActive ? 'active' : ''}`}
            >
              Đăng nhập
            </NavLink>
            <NavLink
              to="/auth/register"
              className={({ isActive }) => `auth-tab ${isActive ? 'active' : ''}`}
            >
              Đăng ký bệnh nhân
            </NavLink>
          </div>
        )}
        {children}
      </div>
    </section>
  );
}
