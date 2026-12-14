import { Route, Routes } from 'react-router-dom';
import { AppLayout } from '../components/AppLayout';
import { ScreenPlaceholder } from '../components/ScreenPlaceholder';
import { ForbiddenPage } from '../pages/common/ForbiddenPage';
import { NotFoundPage } from '../pages/common/NotFoundPage';
import { DoctorDetailPage } from '../pages/public/DoctorDetailPage';
import { ForgotPasswordPage } from '../pages/public/ForgotPasswordPage';
import { HomePage } from '../pages/public/HomePage';
import { LoginPage } from '../pages/public/LoginPage';
import { RegisterPage } from '../pages/public/RegisterPage';
import { ProtectedRoute } from './ProtectedRoute';

export function AppRouter() {
  return (
    <Routes>
      <Route element={<AppLayout />}>
        {/* Public screens: SCR-01, SCR-02, SCR-04 (Chi tiết bác sĩ & slot trống) */}
        <Route path="/" element={<HomePage />} />
        <Route path="/doctors/:doctorId" element={<DoctorDetailPage />} />
        <Route path="/auth/login" element={<LoginPage />} />
        <Route path="/auth/register" element={<RegisterPage />} />
        <Route path="/auth/forgot-password" element={<ForgotPasswordPage />} />

        {/* Patient screens: SCR-03, SCR-04, SCR-05 */}
        <Route element={<ProtectedRoute allowedRoles={['PATIENT']} />}>
          <Route
            path="/patient/ai-triage"
            element={
              <ScreenPlaceholder
                screenCode="SCR-03"
                title="Trợ lý AI Gợi ý chuyên khoa"
                description="Nhập triệu chứng để AI gợi ý chuyên khoa tham khảo, phát hiện dấu hiệu cấp cứu 115 và chuyển nhanh sang đặt lịch."
                plannedTask="Task T35"
              />
            }
          />
          <Route
            path="/patient/booking"
            element={
              <ScreenPlaceholder
                screenCode="SCR-04"
                title="Wizard Đặt lịch khám 3 bước"
                description="Chọn chuyên khoa & bác sĩ, chọn khung giờ trống chống trùng lịch và xác nhận đặt hẹn."
                plannedTask="Task T36"
              />
            }
          />
          <Route
            path="/patient/appointments"
            element={
              <ScreenPlaceholder
                screenCode="SCR-05"
                title="Lịch khám của tôi & Hồ sơ sức khỏe"
                description="Theo dõi lịch hẹn sắp tới, hủy/đổi lịch khám và xem hồ sơ bệnh án điện tử cá nhân."
                plannedTask="Task T36"
              />
            }
          />
        </Route>

        {/* Common authenticated screens: SCR-06 */}
        <Route element={<ProtectedRoute allowedRoles={['PATIENT', 'DOCTOR', 'RECEPTIONIST', 'ADMIN']} />}>
          <Route
            path="/profile"
            element={
              <ScreenPlaceholder
                screenCode="SCR-06"
                title="Hồ sơ cá nhân & Bảo mật tài khoản"
                description="Cập nhật thông tin cá nhân, tiền sử dị ứng (bệnh nhân) và đổi mật khẩu."
                plannedTask="Task T36"
              />
            }
          />
          <Route
            path="/notifications"
            element={
              <ScreenPlaceholder
                screenCode="SCR-06"
                title="Trung tâm thông báo"
                description="Xem thông báo xác nhận lịch, nhắc lịch tự động và cập nhật từ phòng khám."
                plannedTask="Task T36"
              />
            }
          />
        </Route>

        {/* Receptionist screen: SCR-07 */}
        <Route element={<ProtectedRoute allowedRoles={['RECEPTIONIST', 'ADMIN']} />}>
          <Route
            path="/receptionist/desk"
            element={
              <ScreenPlaceholder
                screenCode="SCR-07"
                title="Quầy điều phối Lễ tân"
                description="Xác nhận/từ chối lịch hẹn, check-in bệnh nhân đến khám, đánh dấu no-show và đặt lịch khách walk-in."
                plannedTask="Task T37"
              />
            }
          />
        </Route>

        {/* Doctor screens: SCR-08, SCR-09 */}
        <Route element={<ProtectedRoute allowedRoles={['DOCTOR']} />}>
          <Route
            path="/doctor/schedule"
            element={
              <ScreenPlaceholder
                screenCode="SCR-08"
                title="Lịch khám của Bác sĩ"
                description="Danh sách bệnh nhân theo ca khám trong ngày và truy cập nhanh hồ sơ bệnh án."
                plannedTask="Task T38"
              />
            }
          />
          <Route
            path="/doctor/emr"
            element={
              <ScreenPlaceholder
                screenCode="SCR-09"
                title="Hồ sơ Bệnh án điện tử & Tóm tắt AI"
                description="Xem tóm tắt tiền sử/dị ứng bằng AI, ghi chẩn đoán, kê đơn thuốc và in đơn."
                plannedTask="Task T38"
              />
            }
          />
          <Route
            path="/doctor/emr/:appointmentId"
            element={
              <ScreenPlaceholder
                screenCode="SCR-09"
                title="Chi tiết Bệnh án & Tóm tắt AI"
                description="Ghi nhận khám lâm sàng, đơn thuốc và lịch tái khám cho lịch hẹn được chọn."
                plannedTask="Task T38"
              />
            }
          />
        </Route>

        {/* Admin screens: SCR-10, SCR-11 */}
        <Route element={<ProtectedRoute allowedRoles={['ADMIN']} />}>
          <Route
            path="/admin/management"
            element={
              <ScreenPlaceholder
                screenCode="SCR-10"
                title="Quản trị danh mục & Ca làm việc"
                description="Quản lý chuyên khoa, tài khoản bác sĩ/lễ tân, ca làm việc, sinh slot khám và lịch nghỉ."
                plannedTask="Task T39"
              />
            }
          />
          <Route
            path="/admin/dashboard"
            element={
              <ScreenPlaceholder
                screenCode="SCR-11"
                title="Dashboard thống kê & Audit AI"
                description="Theo dõi số lượt khám, tỷ lệ hoàn thành/no-show, xuất CSV và nhật ký an toàn AI."
                plannedTask="Task T39"
              />
            }
          />
        </Route>

        <Route path="/forbidden" element={<ForbiddenPage />} />
        <Route path="*" element={<NotFoundPage />} />
      </Route>
    </Routes>
  );
}
