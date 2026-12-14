import { Bell, Check, CheckCheck, RefreshCw } from 'lucide-react';
import { useCallback, useEffect, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { notificationApi } from '../../api/notificationApi';
import { AlertBanner } from '../../components/AlertBanner';
import { emitNotificationsUpdated } from '../../components/NotificationBell';
import { useAuth } from '../../hooks/useAuth';
import { ROLE_DEFAULT_ROUTES } from '../../types/auth';
import type { NotificationItem } from '../../types/patient';
import { formatDateTimeVN } from '../../utils/dateTime';
import { normalizeApiError } from '../../utils/errorHandler';

export function NotificationsPage() {
  const { user } = useAuth();
  const navigate = useNavigate();

  const [unreadOnly, setUnreadOnly] = useState<boolean>(false);
  const [unreadCount, setUnreadCount] = useState<number>(0);
  const [items, setItems] = useState<NotificationItem[]>([]);
  const [loading, setLoading] = useState<boolean>(true);
  const [error, setError] = useState<string | null>(null);
  const [markingAll, setMarkingAll] = useState<boolean>(false);

  const loadNotifications = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const res = await notificationApi.getNotifications(unreadOnly);
      setUnreadCount(res.data.unreadCount);
      setItems(res.data.items);
    } catch (err) {
      setError(normalizeApiError(err).message);
    } finally {
      setLoading(false);
    }
  }, [unreadOnly]);

  useEffect(() => {
    void loadNotifications();
  }, [loadNotifications]);

  async function handleMarkItemRead(item: NotificationItem) {
    if (item.isRead) return;
    try {
      await notificationApi.markAsRead(item.id);
      setItems((prev) => {
        if (unreadOnly) return prev.filter((n) => n.id !== item.id);
        return prev.map((n) => (n.id === item.id ? { ...n, isRead: true } : n));
      });
      setUnreadCount((prev) => Math.max(0, prev - 1));
      emitNotificationsUpdated();
    } catch (err) {
      setError(normalizeApiError(err).message);
    }
  }

  async function handleOpenNotification(item: NotificationItem) {
    await handleMarkItemRead(item);
    if (user) {
      navigate(ROLE_DEFAULT_ROUTES[user.role]);
    }
  }

  async function handleMarkAllRead() {
    if (markingAll || unreadCount === 0) return;
    setMarkingAll(true);
    setError(null);
    try {
      await notificationApi.markAllAsRead();
      setItems((prev) => (unreadOnly ? [] : prev.map((n) => ({ ...n, isRead: true }))));
      setUnreadCount(0);
      emitNotificationsUpdated();
    } catch (err) {
      setError(normalizeApiError(err).message);
    } finally {
      setMarkingAll(false);
    }
  }

  return (
    <div className="appointments-stack">
      <section className="card">
        <div className="wizard-top-row">
          <div>
            <span className="badge badge-primary">SCR-06 • Trung tâm thông báo In-app</span>
            <h1 className="section-title">Trung tâm thông báo ({unreadCount} chưa đọc)</h1>
            <p className="section-subtitle">
              Theo dõi các thông báo xác nhận lịch khám, nhắc lịch tự động trước 24h / 2h và cập nhật
              hồ sơ bệnh án từ phòng khám.
            </p>
          </div>

          <div className="appointments-header-actions">
            <button
              type="button"
              className="btn btn-secondary"
              onClick={() => void loadNotifications()}
              disabled={loading}
            >
              <RefreshCw size={15} aria-hidden="true" />
              <span>Tải lại</span>
            </button>
            <button
              type="button"
              className="btn btn-primary"
              disabled={unreadCount === 0 || markingAll}
              onClick={() => void handleMarkAllRead()}
            >
              <CheckCheck size={16} aria-hidden="true" />
              <span>Đánh dấu tất cả đã đọc</span>
            </button>
          </div>
        </div>

        <div className="appointments-toolbar">
          <div className="appointments-tabs" role="tablist" aria-label="Bộ lọc thông báo">
            <button
              type="button"
              role="tab"
              aria-selected={!unreadOnly}
              className={`appointments-tab-btn ${!unreadOnly ? 'is-active' : ''}`}
              onClick={() => setUnreadOnly(false)}
            >
              <span>Tất cả thông báo</span>
            </button>
            <button
              type="button"
              role="tab"
              aria-selected={unreadOnly}
              className={`appointments-tab-btn ${unreadOnly ? 'is-active' : ''}`}
              onClick={() => setUnreadOnly(true)}
            >
              <span>Chưa đọc ({unreadCount})</span>
            </button>
          </div>
        </div>
      </section>

      {error && (
        <AlertBanner variant="error" title="Không thể tải thông báo">
          {error}
        </AlertBanner>
      )}

      {loading ? (
        <div className="card" aria-busy="true">
          <p className="field-hint">Đang tải danh sách thông báo...</p>
        </div>
      ) : items.length === 0 ? (
        <div className="card empty-state">
          <Bell size={34} className="empty-state-icon" aria-hidden="true" />
          <h3>
            {unreadOnly
              ? 'Bạn đã đọc toàn bộ thông báo!'
              : 'Hiện chưa có thông báo nào trong hộp thư'}
          </h3>
          <p>Các thông báo xác nhận và nhắc lịch khám sẽ tự động hiển thị tại đây.</p>
        </div>
      ) : (
        <div className="notif-page-list">
          {items.map((item) => (
            <article
              key={item.id}
              className={`card notif-page-card ${item.isRead ? 'is-read' : 'is-unread'}`}
            >
              <div className="notif-page-main">
                <div className="notif-item-top">
                  <strong className="notif-page-title">{item.title}</strong>
                  {!item.isRead && <span className="badge badge-primary">Mới</span>}
                </div>
                <p className="notif-page-msg">{item.message}</p>
                <span className="notif-item-time">{formatDateTimeVN(item.createdAt)}</span>
              </div>

              <div className="notif-page-actions">
                <button
                  type="button"
                  className="btn btn-secondary"
                  onClick={() => void handleOpenNotification(item)}
                >
                  <span>Xem lịch liên quan</span>
                </button>
                {!item.isRead && (
                  <button
                    type="button"
                    className="btn btn-ghost"
                    onClick={() => void handleMarkItemRead(item)}
                  >
                    <Check size={15} aria-hidden="true" />
                    <span>Đã đọc</span>
                  </button>
                )}
              </div>
            </article>
          ))}
        </div>
      )}
    </div>
  );
}
