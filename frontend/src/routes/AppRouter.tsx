import { Route, Routes } from 'react-router-dom';
import { AppLayout } from '../components/AppLayout';
import { ScreenPlaceholder } from '../components/ScreenPlaceholder';
import { ForbiddenPage } from '../pages/common/ForbiddenPage';
import { NotFoundPage } from '../pages/common/NotFoundPage';
import { NotificationsPage } from '../pages/common/NotificationsPage';
import { ProfilePage } from '../pages/common/ProfilePage';
import { DoctorEmrPage } from '../pages/doctor/DoctorEmrPage';
import { DoctorSchedulePage } from '../pages/doctor/DoctorSchedulePage';
import { AiTriagePage } from '../pages/patient/AiTriagePage';
import { BookingWizardPage } from '../pages/patient/BookingWizardPage';
import { MyAppointmentsPage } from '../pages/patient/MyAppointmentsPage';
import { DoctorDetailPage } from '../pages/public/DoctorDetailPage';
import { ForgotPasswordPage } from '../pages/public/ForgotPasswordPage';
import { HomePage } from '../pages/public/HomePage';
import { LoginPage } from '../pages/public/LoginPage';
import { RegisterPage } from '../pages/public/RegisterPage';
import { ReceptionistDeskPage } from '../pages/receptionist/ReceptionistDeskPage';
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
          <Route path="/patient/ai-triage" element={<AiTriagePage />} />
          <Route path="/patient/booking" element={<BookingWizardPage />} />
          <Route path="/patient/appointments" element={<MyAppointmentsPage />} />
        </Route>

        {/* Common authenticated screens: SCR-06 */}
        <Route element={<ProtectedRoute allowedRoles={['PATIENT', 'DOCTOR', 'RECEPTIONIST', 'ADMIN']} />}>
          <Route path="/profile" element={<ProfilePage />} />
          <Route path="/notifications" element={<NotificationsPage />} />
        </Route>

        {/* Receptionist screen: SCR-07 */}
        <Route element={<ProtectedRoute allowedRoles={['RECEPTIONIST', 'ADMIN']} />}>
          <Route path="/receptionist/desk" element={<ReceptionistDeskPage />} />
        </Route>

        {/* Doctor screens: SCR-08, SCR-09 */}
        <Route element={<ProtectedRoute allowedRoles={['DOCTOR']} />}>
          <Route path="/doctor/schedule" element={<DoctorSchedulePage />} />
          <Route path="/doctor/emr" element={<DoctorEmrPage />} />
          <Route path="/doctor/emr/:appointmentId" element={<DoctorEmrPage />} />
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
