import {
  Activity,
  BarChart3,
  Bell,
  CalendarCheck,
  CalendarPlus,
  ClipboardList,
  FileText,
  Home,
  LogOut,
  Menu,
  Settings,
  Sparkles,
  Stethoscope,
  UserCircle,
  X,
} from 'lucide-react';
import { useState, type ReactNode } from 'react';
import { Link, NavLink, Outlet, useNavigate } from 'react-router-dom';
import { useAuth } from '../hooks/useAuth';
import { ROLE_LABELS, type Role } from '../types/auth';
import { NotificationBell } from './NotificationBell';

interface NavItem {
  to: string;
  label: string;
  icon: ReactNode;
}

function getRoleNavItems(role: Role): NavItem[] {
  switch (role) {
    case 'PATIENT':
      return [
        { to: '/patient/ai-triage', label: 'AI Gợi ý chuyên khoa', icon: <Sparkles size={18} /> },
        { to: '/patient/booking', label: 'Đặt lịch khám', icon: <CalendarPlus size={18} /> },
        { to: '/patient/appointments', label: 'Lịch khám & Hồ sơ SK', icon: <CalendarCheck size={18} /> },
      ];
    case 'RECEPTIONIST':
      return [
        { to: '/receptionist/desk', label: 'Quầy điều phối Lễ tân', icon: <ClipboardList size={18} /> },
        { to: '/admin/management', label: 'Ca làm việc & Lịch nghỉ', icon: <Settings size={18} /> },
        { to: '/admin/dashboard', label: 'Báo cáo & Thống kê', icon: <BarChart3 size={18} /> },
      ];
    case 'DOCTOR':
      return [
        { to: '/doctor/schedule', label: 'Lịch khám của Bác sĩ', icon: <Stethoscope size={18} /> },
        { to: '/doctor/emr', label: 'Bệnh án & Tóm tắt AI', icon: <FileText size={18} /> },
      ];
    case 'ADMIN':
      return [
        { to: '/admin/dashboard', label: 'Dashboard & Audit AI', icon: <BarChart3 size={18} /> },
        { to: '/admin/management', label: 'Quản trị danh mục & ca', icon: <Settings size={18} /> },
        { to: '/receptionist/desk', label: 'Quầy điều phối Lễ tân', icon: <ClipboardList size={18} /> },
      ];
  }
}

function getInitials(fullName: string): string {
  const parts = fullName.trim().split(/\s+/).filter(Boolean);
  if (parts.length === 0) return 'U';
  if (parts.length === 1) return parts[0].slice(0, 2).toUpperCase();
  return `${parts[0][0]}${parts[parts.length - 1][0]}`.toUpperCase();
}

export function AppLayout() {
  const { isAuthenticated, user, logout } = useAuth();
  const navigate = useNavigate();
  const [sidebarOpen, setSidebarOpen] = useState(false);
  const [loggingOut, setLoggingOut] = useState(false);

  const roleNavItems = user ? getRoleNavItems(user.role) : [];

  async function handleLogout() {
    setLoggingOut(true);
    try {
      await logout();
      setSidebarOpen(false);
      navigate('/auth/login', { replace: true });
    } finally {
      setLoggingOut(false);
    }
  }

  return (
    <div className="app-shell">
      <header className="app-header">
        <div className="app-header-inner">
          <div className="brand-group">
            {isAuthenticated && (
              <button
                type="button"
                className="menu-toggle-btn"
                aria-label={sidebarOpen ? 'Đóng menu điều hướng' : 'Mở menu điều hướng'}
                aria-expanded={sidebarOpen}
                onClick={() => setSidebarOpen((prev) => !prev)}
              >
                {sidebarOpen ? <X size={20} /> : <Menu size={20} />}
              </button>
            )}
            <Link to="/" className="brand-link" onClick={() => setSidebarOpen(false)}>
              <span className="brand-icon" aria-hidden="true">
                <Activity size={20} />
              </span>
              <span className="brand-text">
                <span className="brand-title">Phòng khám CABS</span>
                <span className="brand-subtitle">Đặt lịch khám đa khoa thông minh</span>
              </span>
            </Link>
          </div>

          <nav className="header-nav" aria-label="Điều hướng chính">
            <NavLink to="/" end className={({ isActive }) => `header-nav-link ${isActive ? 'active' : ''}`}>
              Trang chủ
            </NavLink>
            {user?.role === 'PATIENT' && (
              <>
                <NavLink
                  to="/patient/ai-triage"
                  className={({ isActive }) => `header-nav-link ${isActive ? 'active' : ''}`}
                >
                  AI Gợi ý khoa
                </NavLink>
                <NavLink
                  to="/patient/booking"
                  className={({ isActive }) => `header-nav-link ${isActive ? 'active' : ''}`}
                >
                  Đặt lịch khám
                </NavLink>
              </>
            )}
          </nav>

          <div className="header-actions">
            {isAuthenticated && user ? (
              <>
                <NotificationBell />
                <div className="user-pill" title={`${user.fullName} (${ROLE_LABELS[user.role]})`}>
                  <span className="user-avatar" aria-hidden="true">
                    {getInitials(user.fullName)}
                  </span>
                  <span className="user-meta">
                    <span className="user-name">{user.fullName}</span>
                    <span className="user-role">{ROLE_LABELS[user.role]}</span>
                  </span>
                </div>
                <button
                  type="button"
                  className="btn btn-danger-outline"
                  onClick={handleLogout}
                  disabled={loggingOut}
                >
                  <LogOut size={16} aria-hidden="true" />
                  <span>{loggingOut ? 'Đang thoát...' : 'Đăng xuất'}</span>
                </button>
              </>
            ) : (
              <>
                <Link to="/auth/login" className="btn btn-secondary">
                  Đăng nhập
                </Link>
                <Link to="/auth/register" className="btn btn-primary">
                  Đăng ký
                </Link>
              </>
            )}
          </div>
        </div>
      </header>

      <div className="app-body">
        {isAuthenticated && user && (
          <>
            <div
              className={`sidebar-backdrop ${sidebarOpen ? 'is-open' : ''}`}
              onClick={() => setSidebarOpen(false)}
              aria-hidden="true"
            />
            <aside className={`app-sidebar ${sidebarOpen ? 'is-open' : ''}`} aria-label="Menu vai trò">
              <div>
                <p className="sidebar-section-title">Khám chữa bệnh</p>
                <nav className="sidebar-nav">
                  <NavLink
                    to="/"
                    end
                    onClick={() => setSidebarOpen(false)}
                    className={({ isActive }) => `sidebar-link ${isActive ? 'active' : ''}`}
                  >
                    <Home size={18} />
                    <span>Trang chủ & Tìm bác sĩ</span>
                  </NavLink>
                  {roleNavItems.map((item) => (
                    <NavLink
                      key={item.to}
                      to={item.to}
                      onClick={() => setSidebarOpen(false)}
                      className={({ isActive }) => `sidebar-link ${isActive ? 'active' : ''}`}
                    >
                      {item.icon}
                      <span>{item.label}</span>
                    </NavLink>
                  ))}
                </nav>
              </div>

              <div>
                <p className="sidebar-section-title">Tài khoản</p>
                <nav className="sidebar-nav">
                  <NavLink
                    to="/profile"
                    onClick={() => setSidebarOpen(false)}
                    className={({ isActive }) => `sidebar-link ${isActive ? 'active' : ''}`}
                  >
                    <UserCircle size={18} />
                    <span>Hồ sơ cá nhân</span>
                  </NavLink>
                  <NavLink
                    to="/notifications"
                    onClick={() => setSidebarOpen(false)}
                    className={({ isActive }) => `sidebar-link ${isActive ? 'active' : ''}`}
                  >
                    <Bell size={18} />
                    <span>Thông báo</span>
                  </NavLink>
                </nav>
              </div>
            </aside>
          </>
        )}

        <main className="app-main">
          <Outlet />
        </main>
      </div>

      <footer className="app-footer">
        <div className="app-footer-inner">
          <span>© 2026 Hệ thống Đặt lịch Phòng khám Đa khoa (CABS)</span>
          <span>Giờ chuẩn hệ thống: Asia/Ho_Chi_Minh (UTC+07:00) • Hỗ trợ khẩn cấp: 115</span>
        </div>
      </footer>
    </div>
  );
}
