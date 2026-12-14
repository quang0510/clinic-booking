import { Link } from 'react-router-dom';

export function NotFoundPage() {
  return (
    <section className="card screen-placeholder">
      <h1>404 — Không tìm thấy trang</h1>
      <p>Đường dẫn bạn yêu cầu không tồn tại hoặc đã được chuyển sang địa chỉ khác.</p>
      <div>
        <Link to="/" className="btn btn-primary">
          Quay về Trang chủ
        </Link>
      </div>
    </section>
  );
}
