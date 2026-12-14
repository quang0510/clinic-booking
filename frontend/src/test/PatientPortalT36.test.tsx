import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import axios from 'axios';
import { MemoryRouter } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { clinicApi } from '../api/clinicApi';
import { notificationApi } from '../api/notificationApi';
import { patientApi } from '../api/patientApi';
import { AuthProvider } from '../context/AuthContext';
import { AppRouter } from '../routes/AppRouter';
import type { DoctorSummary, Specialty, TimeSlot } from '../types/clinic';
import type {
  AppointmentItem,
  MedicalRecordDetail,
  NotificationListResponse,
  PatientProfile,
} from '../types/patient';
import { saveSessionFromAuthResponse } from '../utils/storage';

vi.mock('../api/clinicApi', () => ({
  clinicApi: {
    getSpecialties: vi.fn(),
    searchDoctors: vi.fn(),
    getDoctorById: vi.fn(),
    getDoctorSlots: vi.fn(),
  },
}));

vi.mock('../api/patientApi', () => ({
  patientApi: {
    createAppointment: vi.fn(),
    getMyAppointments: vi.fn(),
    cancelAppointment: vi.fn(),
    rescheduleAppointment: vi.fn(),
    getMyProfile: vi.fn(),
    updateMyProfile: vi.fn(),
    getMyMedicalRecords: vi.fn(),
  },
}));

vi.mock('../api/notificationApi', () => ({
  notificationApi: {
    getNotifications: vi.fn(),
    markAsRead: vi.fn(),
    markAllAsRead: vi.fn(),
  },
}));

const MOCK_SPECIALTIES: Specialty[] = [
  {
    id: 1,
    code: 'INTERNAL_MEDICINE',
    name: 'Nội Tổng quát',
    description: 'Khám tổng quát',
    isActive: true,
  },
  {
    id: 2,
    code: 'CARDIOLOGY',
    name: 'Nội Tim mạch',
    description: 'Khám tim mạch',
    isActive: true,
  },
];

const MOCK_DOCTORS: DoctorSummary[] = [
  {
    id: 1,
    fullName: 'Nguyễn Văn An',
    title: 'BS.CKII',
    specialtyId: 1,
    specialtyCode: 'INTERNAL_MEDICINE',
    specialtyName: 'Nội Tổng quát',
    licenseNumber: 'CCHN-HN-00101',
    yearsOfExperience: 15,
    consultationFee: 250000,
    roomNumber: 'P.101',
    bio: 'Chuyên gia Nội Tổng quát.',
    status: 'ACTIVE',
    availableSlotsCount: 4,
  },
  {
    id: 2,
    fullName: 'Trần Thị Bình',
    title: 'ThS.BS',
    specialtyId: 2,
    specialtyCode: 'CARDIOLOGY',
    specialtyName: 'Nội Tim mạch',
    licenseNumber: 'CCHN-HN-00102',
    yearsOfExperience: 12,
    consultationFee: 350000,
    roomNumber: 'P.201',
    bio: 'Chuyên sâu Nội Tim mạch.',
    status: 'ACTIVE',
    availableSlotsCount: 3,
  },
];

const MOCK_SLOTS: TimeSlot[] = [
  {
    id: 201,
    doctorId: 2,
    slotDate: '2026-12-16',
    startTime: '08:00:00',
    endTime: '08:30:00',
    maxPatients: 1,
    bookedCount: 1,
    status: 'FULL',
  },
  {
    id: 202,
    doctorId: 2,
    slotDate: '2026-12-16',
    startTime: '08:30:00',
    endTime: '09:00:00',
    maxPatients: 1,
    bookedCount: 0,
    status: 'AVAILABLE',
  },
  {
    id: 203,
    doctorId: 2,
    slotDate: '2026-12-16',
    startTime: '09:00:00',
    endTime: '09:30:00',
    maxPatients: 1,
    bookedCount: 0,
    status: 'AVAILABLE',
  },
  {
    id: 204,
    doctorId: 2,
    slotDate: '2026-12-16',
    startTime: '14:00:00',
    endTime: '14:30:00',
    maxPatients: 1,
    bookedCount: 0,
    status: 'BLOCKED',
  },
];

const MOCK_PROFILE: PatientProfile = {
  id: 1,
  patientCode: 'PAT-20261201-0001',
  fullName: 'Nguyễn Minh Khôi',
  email: 'patient1@clinic.local',
  phone: '0913000001',
  dateOfBirth: '1988-05-14',
  gender: 'MALE',
  address: '120 Nguyễn Trãi, Thanh Xuân, Hà Nội',
  bloodType: 'O+',
  allergies: 'Dị ứng Penicillin',
  chronicConditions: 'Tăng huyết áp độ 1',
  emergencyContactName: 'Nguyễn Thị Lan',
  emergencyContactPhone: '0913000099',
};

const MOCK_NOTIFICATIONS: NotificationListResponse = {
  unreadCount: 2,
  items: [
    {
      id: 501,
      type: 'APPOINTMENT_CONFIRMED',
      title: 'Lịch khám APT-20261216-0008 đã được xác nhận',
      message: 'Lịch khám với ThS.BS Trần Thị Bình lúc 08:30 ngày 16/12/2026 đã được xác nhận.',
      appointmentId: 1001,
      isRead: false,
      createdAt: '2026-12-14T10:15:00+07:00',
    },
    {
      id: 502,
      type: 'APPOINTMENT_REMINDER_24H',
      title: 'Nhắc lịch khám ngày mai',
      message: 'Vui lòng đến phòng khám trước giờ hẹn 15 phút.',
      appointmentId: 1001,
      isRead: false,
      createdAt: '2026-12-14T09:00:00+07:00',
    },
  ],
};

function seedPatientSession() {
  saveSessionFromAuthResponse({
    accessToken: 'patient-access-token',
    refreshToken: 'patient-refresh-token',
    tokenType: 'Bearer',
    expiresIn: 1800,
    user: {
      id: 10,
      fullName: 'Nguyễn Minh Khôi',
      email: 'patient1@clinic.local',
      role: 'PATIENT',
    },
  });
}

function renderApp(initialEntry: string | { pathname: string; search?: string; state?: unknown }) {
  return render(
    <MemoryRouter initialEntries={[initialEntry]}>
      <AuthProvider>
        <AppRouter />
      </AuthProvider>
    </MemoryRouter>,
  );
}

describe('Task T36 — Wizard Đặt lịch 3 bước (SCR-04), Lịch khám của tôi (SCR-05), Hồ sơ SK & Chuông thông báo (SCR-06)', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    window.localStorage.clear();
    seedPatientSession();

    vi.mocked(clinicApi.getSpecialties).mockResolvedValue({
      data: MOCK_SPECIALTIES,
      isFallback: false,
    });
    vi.mocked(clinicApi.searchDoctors).mockResolvedValue({
      data: MOCK_DOCTORS,
      isFallback: false,
    });
    vi.mocked(clinicApi.getDoctorById).mockResolvedValue({
      data: MOCK_DOCTORS[1],
      isFallback: false,
    });
    vi.mocked(clinicApi.getDoctorSlots).mockResolvedValue({
      data: MOCK_SLOTS,
      isFallback: false,
    });
    vi.mocked(patientApi.getMyAppointments).mockResolvedValue({
      data: [],
      isFallback: false,
    });
    vi.mocked(patientApi.getMyMedicalRecords).mockResolvedValue({
      data: [],
      isFallback: false,
    });
    vi.mocked(patientApi.getMyProfile).mockResolvedValue({
      data: MOCK_PROFILE,
      isFallback: false,
    });
    vi.mocked(notificationApi.getNotifications).mockResolvedValue({
      data: MOCK_NOTIFICATIONS,
      isFallback: false,
    });
    vi.mocked(notificationApi.markAsRead).mockResolvedValue({
      data: undefined,
      isFallback: false,
    });
    vi.mocked(notificationApi.markAllAsRead).mockResolvedValue({
      data: undefined,
      isFallback: false,
    });
  });

  it('hoàn thành Wizard Đặt lịch 3 bước (khóa slot FULL/BLOCKED, nhập triệu chứng, xác nhận đặt lịch) và xử lý lỗi 409 Conflict tự tải lại slot', async () => {
    const user = userEvent.setup();

    const conflictError = new axios.AxiosError(
      'Conflict',
      'ERR_BAD_REQUEST',
      undefined,
      undefined,
      {
        status: 409,
        statusText: 'Conflict',
        headers: {},
        config: { headers: new axios.AxiosHeaders() },
        data: {
          timestamp: '2026-12-14T15:50:00+07:00',
          status: 409,
          errorCode: 'SLOT_ALREADY_FULL',
          message: 'Khung giờ này vừa có người đặt, vui lòng chọn khung giờ khác.',
          path: '/api/v1/appointments',
          fieldErrors: [],
        },
      },
    );

    // Lần 1 gọi createAppointment trả về 409 Conflict -> UI phải tự reload slot và quay lại Bước 1
    vi.mocked(patientApi.createAppointment)
      .mockRejectedValueOnce(conflictError)
      .mockResolvedValueOnce({
        data: {
          id: 2024,
          appointmentCode: 'APT-20261216-0024',
          status: 'PENDING',
          doctorId: 2,
          doctorName: 'ThS.BS Trần Thị Bình',
          doctorTitle: 'ThS.BS',
          specialtyName: 'Nội Tim mạch',
          roomNumber: 'P.201',
          consultationFee: 350000,
          timeSlotId: 203,
          slotDate: '2026-12-16',
          startTime: '09:00',
          endTime: '09:30',
          symptoms: 'Hồi hộp đánh trống ngực khi leo cầu thang',
          rescheduleCount: 0,
          requiresReschedule: false,
          canCancel: true,
          canReschedule: true,
          createdAt: '2026-12-14T16:00:00+07:00',
        },
        isFallback: false,
      });

    renderApp({
      pathname: '/patient/booking',
      search: '?doctorId=2&date=2026-12-16&aiSessionId=8f3c2d10-4b2a-4c11-9e12-123456789abc',
      state: {
        symptoms: 'Hồi hộp đánh trống ngực khi leo cầu thang',
        aiSessionId: '8f3c2d10-4b2a-4c11-9e12-123456789abc',
      },
    });

    // Bước 1: Chọn khung giờ — FULL (08:00) và BLOCKED (14:00) bị khóa
    const fullBtn = await screen.findByRole('button', { name: /08:00 – 08:30/i });
    const availBtn1 = screen.getByRole('button', { name: /08:30 – 09:00/i });
    const blockedBtn = screen.getByRole('button', { name: /14:00 – 14:30/i });

    expect(fullBtn).toBeDisabled();
    expect(blockedBtn).toBeDisabled();
    expect(availBtn1).toBeEnabled();

    await user.click(availBtn1);
    await user.click(screen.getByRole('button', { name: /Tiếp tục sang Bước 2/i }));

    // Bước 2: Triệu chứng kế thừa từ AI 1 sẵn sàng trong ô nhập
    const symptomInput = await screen.findByLabelText(/Triệu chứng \/ Lý do khám/i);
    expect(symptomInput).toHaveValue('Hồi hộp đánh trống ngực khi leo cầu thang');
    await user.click(screen.getByRole('button', { name: /Tiếp tục sang Bước 3/i }));

    // Bước 3: Xem tóm tắt & Xác nhận đặt lịch -> Gặp lỗi 409 Conflict
    expect(await screen.findByText(/Xác nhận thông tin đặt lịch/i)).toBeInTheDocument();

    // Khi 409 xảy ra, danh sách slot mới trả slot 202 đã FULL, chỉ còn slot 203 AVAILABLE
    vi.mocked(clinicApi.getDoctorSlots).mockResolvedValueOnce({
      data: MOCK_SLOTS.map((s) =>
        s.id === 202 ? { ...s, bookedCount: 1, status: 'FULL' } : s,
      ),
      isFallback: false,
    });

    await user.click(screen.getByRole('button', { name: /Xác nhận đặt lịch/i }));

    // Hiển thị thông báo 409 rõ ràng và tự tải lại danh sách slot ở Bước 1
    expect(
      await screen.findByText(/Khung giờ này vừa có người đặt, vui lòng chọn khung giờ khác/i),
    ).toBeInTheDocument();

    const reloadedSlot202 = await screen.findByRole('button', { name: /08:30 – 09:00/i });
    expect(reloadedSlot202).toBeDisabled();

    // Chọn khung giờ mới 09:00 – 09:30 (slot 203) và đặt thành công
    const slot203Btn = screen.getByRole('button', { name: /09:00 – 09:30/i });
    await user.click(slot203Btn);
    await user.click(screen.getByRole('button', { name: /Tiếp tục sang Bước 2/i }));
    await user.click(await screen.findByRole('button', { name: /Tiếp tục sang Bước 3/i }));
    await user.click(await screen.findByRole('button', { name: /Xác nhận đặt lịch/i }));

    await waitFor(() => {
      expect(patientApi.createAppointment).toHaveBeenLastCalledWith({
        doctorId: 2,
        timeSlotId: 203,
        symptoms: 'Hồi hộp đánh trống ngực khi leo cầu thang',
        aiSessionId: '8f3c2d10-4b2a-4c11-9e12-123456789abc',
      });
    });

    expect(
      await screen.findByRole('heading', { name: /Phiếu hẹn khám bệnh • APT-20261216-0024/i }),
    ).toBeInTheDocument();
  });

  it('hiển thị Lịch khám của tôi (SCR-05): khóa Hủy/Đổi khi vi phạm BR-11/BR-12, cho phép Hủy/Đổi lịch hợp lệ và xem Bệnh án + Đơn thuốc', async () => {
    const user = userEvent.setup();

    const appointments: AppointmentItem[] = [
      {
        id: 1001,
        appointmentCode: 'APT-20261216-0001',
        status: 'CONFIRMED',
        doctorId: 2,
        doctorName: 'ThS.BS Trần Thị Bình',
        doctorTitle: 'ThS.BS',
        specialtyId: 2,
        specialtyName: 'Nội Tim mạch',
        roomNumber: 'P.201',
        consultationFee: 350000,
        timeSlotId: 202,
        slotDate: '2026-12-16',
        startTime: '08:30',
        endTime: '09:00',
        symptoms: 'Khám định kỳ tăng huyết áp',
        rescheduleCount: 0,
        requiresReschedule: false,
        canCancel: true,
        canReschedule: true,
        createdAt: '2026-12-14T08:00:00+07:00',
      },
      {
        id: 1002,
        appointmentCode: 'APT-20261214-0002',
        status: 'CONFIRMED',
        doctorId: 1,
        doctorName: 'BS.CKII Nguyễn Văn An',
        doctorTitle: 'BS.CKII',
        specialtyId: 1,
        specialtyName: 'Nội Tổng quát',
        roomNumber: 'P.101',
        consultationFee: 250000,
        timeSlotId: 102,
        slotDate: '2026-12-14',
        startTime: '17:00',
        endTime: '17:30',
        symptoms: 'Mệt mỏi nhẹ',
        rescheduleCount: 2,
        requiresReschedule: false,
        canCancel: false,
        canReschedule: false,
        actionBlockedReason: 'Chỉ được tự hủy/đổi trước giờ khám tối thiểu 4 giờ và tối đa 2 lần đổi.',
        createdAt: '2026-12-13T08:00:00+07:00',
      },
      {
        id: 1003,
        appointmentCode: 'APT-20261205-0001',
        status: 'COMPLETED',
        doctorId: 1,
        doctorName: 'BS.CKII Nguyễn Văn An',
        doctorTitle: 'BS.CKII',
        specialtyId: 1,
        specialtyName: 'Nội Tổng quát',
        roomNumber: 'P.101',
        consultationFee: 250000,
        timeSlotId: 101,
        slotDate: '2026-12-05',
        startTime: '08:00',
        endTime: '08:30',
        symptoms: 'Đau đầu buổi sáng',
        rescheduleCount: 0,
        requiresReschedule: false,
        canCancel: false,
        canReschedule: false,
        hasMedicalRecord: true,
        createdAt: '2026-12-04T10:00:00+07:00',
      },
    ];

    const records: MedicalRecordDetail[] = [
      {
        id: 701,
        appointmentId: 1003,
        appointmentCode: 'APT-20261205-0001',
        visitDate: '2026-12-05',
        doctorName: 'BS.CKII Nguyễn Văn An',
        specialtyName: 'Nội Tổng quát',
        chiefComplaint: 'Đau đầu nhẹ buổi sáng, tăng huyết áp nhẹ',
        vitalSigns: 'HA: 142/88 mmHg • Mạch: 78 l/p • Nhiệt độ: 36.6°C',
        diagnosis: 'Tăng huyết áp vô căn độ 1',
        icd10Code: 'I10',
        labResults: 'Điện tâm đồ nhịp xoang đều',
        doctorNotes: 'Giảm muối dưới 5g/ngày, tái khám sau 4 tuần.',
        followUpDate: '2027-01-02',
        prescriptions: [
          {
            id: 1,
            medicineName: 'Amlodipine 5mg',
            dosage: '1 viên (5mg)',
            frequency: '1 lần/ngày (buổi sáng)',
            durationDays: 30,
            instructions: 'Uống sau ăn sáng',
          },
        ],
      },
    ];

    vi.mocked(patientApi.getMyAppointments).mockResolvedValue({
      data: appointments,
      isFallback: false,
    });
    vi.mocked(patientApi.getMyMedicalRecords).mockResolvedValue({
      data: records,
      isFallback: false,
    });
    vi.mocked(patientApi.rescheduleAppointment).mockResolvedValueOnce({
      data: {
        ...appointments[0],
        timeSlotId: 203,
        startTime: '09:00',
        endTime: '09:30',
        rescheduleCount: 1,
      },
      isFallback: false,
    });
    vi.mocked(patientApi.cancelAppointment).mockResolvedValueOnce({
      data: {
        ...appointments[0],
        status: 'CANCELLED',
        cancelReason: 'Bận công tác đột xuất ngoài tỉnh',
        canCancel: false,
        canReschedule: false,
      },
      isFallback: false,
    });

    renderApp('/patient/appointments');

    // Tab "Sắp tới" hiển thị 2 lịch CONFIRMED
    const card1 = await screen.findByTestId('appointment-card-1001');
    const card2 = screen.getByTestId('appointment-card-1002');

    // Card 1002 vi phạm BR-11/BR-12 -> nút Hủy và Đổi bị disabled kèm lý do
    expect(within(card2).getByRole('button', { name: /Hủy lịch/i })).toBeDisabled();
    expect(within(card2).getByRole('button', { name: /Đổi lịch/i })).toBeDisabled();
    expect(within(card2).getByText(/tối thiểu 4 giờ/i)).toBeInTheDocument();

    // Đổi lịch trên Card 1001
    await user.click(within(card1).getByRole('button', { name: /Đổi lịch/i }));
    const rescheduleDialog = await screen.findByRole('dialog', { name: /Đổi khung giờ khám/i });
    const newSlotBtn = await within(rescheduleDialog).findByRole('button', {
      name: /09:00 – 09:30/i,
    });
    await user.click(newSlotBtn);
    await user.type(
      within(rescheduleDialog).getByLabelText(/Lý do đổi lịch/i),
      'Muốn lùi xuống 30 phút',
    );
    await user.click(within(rescheduleDialog).getByRole('button', { name: /Xác nhận đổi lịch/i }));

    await waitFor(() => {
      expect(patientApi.rescheduleAppointment).toHaveBeenCalledWith(1001, {
        newTimeSlotId: 203,
        reason: 'Muốn lùi xuống 30 phút',
      });
    });

    // Hủy lịch trên Card 1001 (kiểm tra validation lý do >= 5 ký tự)
    await user.click(within(card1).getByRole('button', { name: /Hủy lịch/i }));
    const cancelDialog = await screen.findByRole('dialog', { name: /Xác nhận hủy lịch khám/i });
    await user.type(within(cancelDialog).getByLabelText(/Lý do hủy lịch/i), 'Bận');
    await user.click(within(cancelDialog).getByRole('button', { name: /Xác nhận hủy/i }));
    expect(await within(cancelDialog).findByText(/tối thiểu 5 ký tự/i)).toBeInTheDocument();

    await user.clear(within(cancelDialog).getByLabelText(/Lý do hủy lịch/i));
    await user.type(
      within(cancelDialog).getByLabelText(/Lý do hủy lịch/i),
      'Bận công tác đột xuất ngoài tỉnh',
    );
    await user.click(within(cancelDialog).getByRole('button', { name: /Xác nhận hủy/i }));

    await waitFor(() => {
      expect(patientApi.cancelAppointment).toHaveBeenCalledWith(1001, {
        cancelReason: 'Bận công tác đột xuất ngoài tỉnh',
      });
    });

    // Chuyển sang Tab "Lịch sử" -> Xem chi tiết bệnh án & đơn thuốc
    await user.click(screen.getByRole('tab', { name: /Lịch sử/i }));
    const historyCard = await screen.findByTestId('appointment-card-1003');
    await user.click(within(historyCard).getByRole('button', { name: /Xem bệnh án & đơn thuốc/i }));

    const emrModal = await screen.findByRole('dialog', { name: /Hồ sơ bệnh án & Đơn thuốc/i });
    expect(within(emrModal).getByText(/Tăng huyết áp vô căn độ 1/i)).toBeInTheDocument();
    expect(within(emrModal).getByText(/Amlodipine 5mg/i)).toBeInTheDocument();
    expect(within(emrModal).getByRole('button', { name: /In bệnh án \/ đơn thuốc/i })).toBeInTheDocument();
  });

  it('cập nhật Hồ sơ sức khỏe cá nhân (SCR-06: chặn ngày sinh tương lai AC-2, lưu dị ứng/nhóm máu AC-1) và hoạt động chuông thông báo In-app', async () => {
    const user = userEvent.setup();

    vi.mocked(patientApi.updateMyProfile).mockImplementation(async (payload) => ({
      data: {
        ...MOCK_PROFILE,
        ...payload,
      },
      isFallback: false,
    }));

    renderApp('/profile');

    // Kiểm tra chuông thông báo trên Header hiển thị badge unreadCount = 2
    const bellButton = await screen.findByRole('button', { name: /Thông báo/i });
    expect(within(bellButton).getByText('2')).toBeInTheDocument();

    await user.click(bellButton);
    const dropdown = await screen.findByTestId('notification-dropdown');
    expect(
      within(dropdown).getByText(/Lịch khám APT-20261216-0008 đã được xác nhận/i),
    ).toBeInTheDocument();

    await user.click(within(dropdown).getByRole('button', { name: /Đánh dấu tất cả đã đọc/i }));
    await waitFor(() => {
      expect(notificationApi.markAllAsRead).toHaveBeenCalledTimes(1);
    });
    expect(within(bellButton).queryByText('2')).not.toBeInTheDocument();

    // Form Hồ sơ cá nhân & y tế nền (FR-PAT-01)
    const dobInput = await screen.findByLabelText(/Ngày sinh/i);
    expect(dobInput).toHaveValue('1988-05-14');

    // Nhập ngày sinh tương lai 2030-01-01 -> báo lỗi validation (FR-PAT-01 AC-2)
    await user.clear(dobInput);
    await user.type(dobInput, '2030-01-01');
    await user.click(screen.getByRole('button', { name: /Lưu thay đổi hồ sơ/i }));

    expect(
      await screen.findByText(/Ngày sinh phải nhỏ hơn ngày hiện tại/i),
    ).toBeInTheDocument();
    expect(patientApi.updateMyProfile).not.toHaveBeenCalled();

    // Sửa lại ngày sinh hợp lệ + cập nhật dị ứng & nhóm máu (FR-PAT-01 AC-1)
    await user.clear(dobInput);
    await user.type(dobInput, '1988-05-14');
    await user.selectOptions(screen.getByLabelText(/Nhóm máu/i), 'O+');
    const allergyInput = screen.getByLabelText(/Tiền sử dị ứng/i);
    await user.clear(allergyInput);
    await user.type(allergyInput, 'Dị ứng Penicillin và Ibuprofen');

    await user.click(screen.getByRole('button', { name: /Lưu thay đổi hồ sơ/i }));

    await waitFor(() => {
      expect(patientApi.updateMyProfile).toHaveBeenCalledWith(
        expect.objectContaining({
          bloodType: 'O+',
          allergies: 'Dị ứng Penicillin và Ibuprofen',
          dateOfBirth: '1988-05-14',
        }),
      );
    });

    expect(await screen.findByText(/Cập nhật hồ sơ sức khỏe thành công/i)).toBeInTheDocument();
  });
});
