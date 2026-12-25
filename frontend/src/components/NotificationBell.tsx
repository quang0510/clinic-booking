import { Bell, CheckCheck, ExternalLink } from 'lucide-react';
import { useCallback, useEffect, useRef, useState } from 'react';
import { Link, useLocation, useNavigate } from 'react-router-dom';
import { notificationApi } from '../api/notificationApi';
import { useAuth } from '../hooks/useAuth';
import { ROLE_DEFAULT_ROUTES } from '../types/auth';
import type { NotificationItem } from '../types/patient';
import { formatDateTimeVN } from '../utils/dateTime';

export const NOTIFICATIONS_UPDATED_EVENT = 'cabs:notifications-updated';

export function emitNotificationsUpdated() {
  window.dispatchEvent(new Event(NOTIFICATIONS_UPDATED_EVENT));
}

export function NotificationBell() {
  const { isAuthenticated, user } = useAuth();
  const navigate = useNavigate();
  const location = useLocation();
  const containerRef = useRef<HTMLDivElement | null>(null);

  const [open, setOpen] = useState<boolean>(false);
  const [unreadCount, setUnreadCount] = useState<number>(0);
  const [items, setItems] = useState<NotificationItem[]>([]);
  const [loading, setLoading] = useState<boolean>(false);
  const [markingAll, setMarkingAll] = useState<boolean>(false);

  const fetchNotifications = useCallback(async () => {
    if (!isAuthenticated) return;
    setLoading(true);
    try {
      const res = await notificationApi.getNotifications(false);
      setUnreadCount(res.data.unreadCount);
      setItems(res.data.items.slice(0, 8));
    } catch {
      // Giữ trạng thái hiện tại nếu tải ngầm thông báo lỗi
    } finally {
      setLoading(false);
    }
  }, [isAuthenticated]);

  useEffect(() => {
    void fetchNotifications();
  }, [fetchNotifications, location.pathname]);

  useEffect(() => {
    const handler = () => {
      void fetchNotifications();
    };
    window.addEventListener(NOTIFICATIONS_UPDATED_EVENT, handler);
    return () => {
      window.removeEventListener(NOTIFICATIONS_UPDATED_EVENT, handler);
    };
  }, [fetchNotifications]);

  useEffect(() => {
    if (!open) return;
    function handleOutsideClick(event: MouseEvent) {
      if (containerRef.current && !containerRef.current.contains(event.target as Node)) {
        setOpen(false);
      }
    }
    document.addEventListener('mousedown', handleOutsideClick);
    return () => {
      document.removeEventListener('mousedown', handleOutsideClick);
    };
  }, [open]);

  if (!isAuthenticated || !user) return null;

  async function handleSelectItem(item: NotificationItem) {
    if (!item.isRead) {
      try {
        await notificationApi.markAsRead(item.id);
        setItems((prev) =>
          prev.map((n) => (n.id === item.id ? { ...n, isRead: true } : n)),
        );
        setUnreadCount((prev) => Math.max(0, prev - 1));
      } catch {
        // Vẫn điều hướng ngay cả khi đánh dấu đọc gặp lỗi mạng
      }
    }
    setOpen(false);
    if (user?.role === 'DOCTOR' && item.appointmentId) {
      navigate(`/doctor/emr/${item.appointmentId}`);
      return;
    }
    const targetRoute = user ? ROLE_DEFAULT_ROUTES[user.role] : '/notifications';
    navigate(targetRoute);
  }

  async function handleMarkAllRead() {
    if (markingAll || unreadCount === 0) return;
    setMarkingAll(true);
    try {
      await notificationApi.markAllAsRead();
      setItems((prev) => prev.map((item) => ({ ...item, isRead: true })));
      setUnreadCount(0);
    } catch {
      // Giữ nguyên danh sách chưa đọc nếu API gặp lỗi mạng
    } finally {
      setMarkingAll(false);
    }
  }

  return (
    <div className="notif-bell-wrapper" ref={containerRef}>
      <button
        type="button"
        className="notif-bell-btn"
        aria-label={
          unreadCount > 0 ? `Thông báo (${unreadCount} chưa đọc)` : 'Thông báo'
        }
        aria-expanded={open}
        aria-haspopup="dialog"
        onClick={() => setOpen((prev) => !prev)}
      >
        <Bell size={19} aria-hidden="true" />
        {unreadCount > 0 && (
          <span className="notif-badge" aria-live="polite">
            {unreadCount > 99 ? '99+' : unreadCount}
          </span>
        )}
      </button>

      {open && (
        <div
          className="notif-dropdown"
          data-testid="notification-dropdown"
          role="dialog"
          aria-label="Danh sách thông báo mới"
        >
          <div className="notif-dropdown-header">
            <div>
              <strong>Thông báo</strong>
              <span className="field-hint"> ({unreadCount} chưa đọc)</span>
            </div>
            <button
              type="button"
              className="btn btn-ghost notif-mark-all-btn"
              disabled={unreadCount === 0 || markingAll}
              onClick={() => void handleMarkAllRead()}
            >
              <CheckCheck size={15} aria-hidden="true" />
              <span>Đánh dấu tất cả đã đọc</span>
            </button>
          </div>

          <div className="notif-dropdown-list">
            {loading && items.length === 0 ? (
              <p className="notif-empty-text">Đang tải thông báo...</p>
            ) : items.length === 0 ? (
              <p className="notif-empty-text">Hiện chưa có thông báo mới.</p>
            ) : (
              items.map((item) => (
                <button
                  key={item.id}
                  type="button"
                  className={`notif-item-btn ${item.isRead ? 'is-read' : 'is-unread'}`}
                  onClick={() => void handleSelectItem(item)}
                >
                  <div className="notif-item-top">
                    <span className="notif-item-title">{item.title}</span>
                    {!item.isRead && <span className="notif-unread-dot" aria-hidden="true" />}
                  </div>
                  <p className="notif-item-msg">{item.message}</p>
                  <span className="notif-item-time">{formatDateTimeVN(item.createdAt)}</span>
                </button>
              ))
            )}
          </div>

          <div className="notif-dropdown-footer">
            <Link
              to="/notifications"
              className="notif-view-all-link"
              onClick={() => setOpen(false)}
            >
              <span>Xem tất cả thông báo</span>
              <ExternalLink size={14} aria-hidden="true" />
            </Link>
          </div>
        </div>
      )}
    </div>
  );
}
