import { CalendarPlus, ShieldCheck, Sparkles } from 'lucide-react';
import { Link } from 'react-router-dom';
import { useAuth } from '../../hooks/useAuth';
import { ROLE_DEFAULT_ROUTES, ROLE_LABELS } from '../../types/auth';

export function HomePage() {
  const { isAuthenticated, user } = useAuth();

  return (
    <div>
      <section className="hero-banner">
        <h1>Phòng khám Đa khoa CABS — Đặt lịch khám nhanh chóng & tin cậy</h1>
        <p>
          Chủ động chọn chuyên khoa, bác sĩ và khung giờ khám trống theo thời gian thực. Hỗ trợ
          trợ lý AI gợi ý chuyên khoa kèm cảnh báo y tế an toàn.
        </p>
        <div className="hero-actions">
          {isAuthenticated && user ? (
            <Link to={ROLE_DEFAULT_ROUTES[user.role]} className="btn hero-btn-light">
              Vào không gian {ROLE_LABELS[user.role]}
            </Link>
          ) : (
            <>
              <Link to="/auth/register" className="btn hero-btn-light">
                Đăng ký tài khoản bệnh nhân
              </Link>
              <Link to="/auth/login" className="btn hero-btn-outline">
                Đăng nhập hệ thống
              </Link>
            </>
          )}
        </div>
      </section>

      <section className="feature-grid" aria-label="Tính năng nổi bật">
        <article className="feature-card">
          <span className="feature-card-icon" aria-hidden="true">
            <CalendarPlus size={20} />
          </span>
          <h3>Đặt lịch 3 bước chống trùng</h3>
          <p>
            Xem khung giờ trống theo thời gian thực (`AVAILABLE` / `FULL` / `BLOCKED`) và giữ chỗ
            tức thì không lo đặt trùng.
          </p>
        </article>

        <article className="feature-card">
          <span className="feature-card-icon" aria-hidden="true">
            <Sparkles size={20} />
          </span>
          <h3>Trợ lý AI gợi ý chuyên khoa</h3>
          <p>
            Mô tả triệu chứng bằng tiếng Việt để nhận gợi ý chuyên khoa tham khảo cùng phát hiện
            dấu hiệu cần cấp cứu 115.
          </p>
        </article>

        <article className="feature-card">
          <span className="feature-card-icon" aria-hidden="true">
            <ShieldCheck size={20} />
          </span>
          <h3>Hồ sơ sức khỏe tập trung</h3>
          <p>
            Lưu trữ lịch sử khám, đơn thuốc, hẹn tái khám và phân quyền chặt chẽ giữa Bệnh nhân,
            Bác sĩ, Lễ tân và Quản trị viên.
          </p>
        </article>
      </section>
    </div>
  );
}
