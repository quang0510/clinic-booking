import { Route, Routes } from 'react-router-dom';
import { AppLayout } from '../components/AppLayout';
import { AdminDashboardPage } from '../pages/admin/AdminDashboardPage';
import { AdminManagementPage } from '../pages/admin/AdminManagementPage';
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
import { OAuth2CallbackPage } from '../pages/public/OAuth2CallbackPage';
import { RegisterPage } from '../pages/public/RegisterPage';
import { ResetPasswordPage } from '../pages/public/ResetPasswordPage';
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
        <Route path="/auth/reset-password" element={<ResetPasswordPage />} />
        <Route path="/reset-password" element={<ResetPasswordPage />} />
        <Route path="/auth/oauth2/callback" element={<OAuth2CallbackPage />} />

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

        {/* Admin & Receptionist operational/reporting screens: SCR-10, SCR-11 (SRS Table 5.1.1 & 5.5.2) */}
        <Route element={<ProtectedRoute allowedRoles={['ADMIN', 'RECEPTIONIST']} />}>
          <Route path="/admin/management" element={<AdminManagementPage />} />
          <Route path="/admin/dashboard" element={<AdminDashboardPage />} />
        </Route>

        <Route path="/forbidden" element={<ForbiddenPage />} />
        <Route path="*" element={<NotFoundPage />} />
      </Route>
    </Routes>
  );
}
