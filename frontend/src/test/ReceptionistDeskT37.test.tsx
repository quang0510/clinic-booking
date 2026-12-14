import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import axios from 'axios';
import { MemoryRouter } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { clinicApi } from '../api/clinicApi';
import { notificationApi } from '../api/notificationApi';
import { receptionistApi } from '../api/receptionistApi';
import { AuthProvider } from '../context/AuthContext';
import { AppRouter } from '../routes/AppRouter';
import type { DoctorSummary, Specialty, TimeSlot } from '../types/clinic';
import type { NotificationListResponse } from '../types/patient';
import type {
  ReceptionistAppointmentItem,
  ReceptionistPatientItem,
} from '../types/receptionist';
import { saveSessionFromAuthResponse } from '../utils/storage';

vi.mock('../api/clinicApi', () => ({
  clinicApi: {
    getSpecialties: vi.fn(),
    searchDoctors: vi.fn(),
    getDoctorById: vi.fn(),
    getDoctorSlots: vi.fn(),
  },
}));

vi.mock('../api/receptionistApi', () => ({
  receptionistApi: {
    getAppointments: vi.fn(),
    confirmAppointment: vi.fn(),
    rejectAppointment: vi.fn(),
    checkInAppointment: vi.fn(),
    markNoShow: vi.fn(),
    cancelAppointment: vi.fn(),
    rescheduleAppointment: vi.fn(),
    createWalkInAppointment: vi.fn(),
    searchPatients: vi.fn(),
    createWalkInPatient: vi.fn(),
    updatePatientAdminInfo: vi.fn(),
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
    description: 'Khám nội tổng quát',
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
    id: 101,
    doctorId: 1,
    slotDate: '2026-12-14',
    startTime: '08:00:00',
    endTime: '08:30:00',
    maxPatients: 1,
    bookedCount: 1,
    status: 'FULL',
  },
  {
    id: 102,
    doctorId: 1,
    slotDate: '2026-12-14',
    startTime: '09:00:00',
    endTime: '09:30:00',
    maxPatients: 1,
    bookedCount: 0,
    status: 'AVAILABLE',
  },
  {
    id: 103,
    doctorId: 1,
    slotDate: '2026-12-14',
    startTime: '09:30:00',
    endTime: '10:00:00',
    maxPatients: 1,
    bookedCount: 0,
    status: 'AVAILABLE',
  },
  {
    id: 104,
    doctorId: 1,
    slotDate: '2026-12-14',
    startTime: '14:00:00',
    endTime: '14:30:00',
    maxPatients: 1,
    bookedCount: 0,
    status: 'BLOCKED',
  },
];

const MOCK_PATIENTS: ReceptionistPatientItem[] = [
  {
    id: 1,
    userId: 10,
    patientCode: 'PAT-20261201-0001',
    fullName: 'Nguyễn Minh Khôi',
    phone: '0913000001',
    email: 'patient1@clinic.local',
    dateOfBirth: '1988-05-14',
    gender: 'MALE',
    address: '120 Nguyễn Trãi, Thanh Xuân, Hà Nội',
    isWalkIn: false,
  },
  {
    id: 2,
    userId: 11,
    patientCode: 'PAT-20261201-0002',
    fullName: 'Trần Ngọc Linh',
    phone: '0913000002',
    email: 'patient2@clinic.local',
    dateOfBirth: '1996-11-22',
    gender: 'FEMALE',
    address: '45 Cầu Giấy, Hà Nội',
    isWalkIn: false,
  },
];

const MOCK_NOTIFICATIONS: NotificationListResponse = {
  unreadCount: 0,
  items: [],
};

function makeInitialAppointments(): ReceptionistAppointmentItem[] {
  return [
    {
      id: 3001,
      appointmentCode: 'APT-20261214-0001',
      status: 'PENDING',
      patientId: 1,
      patientCode: 'PAT-20261201-0001',
      patientName: 'Nguyễn Minh Khôi',
      patientPhone: '0913000001',
      isWalkIn: false,
      doctorId: 1,
      doctorName: 'BS.CKII Nguyễn Văn An',
      doctorTitle: 'BS.CKII',
      specialtyId: 1,
      specialtyName: 'Nội Tổng quát',
      roomNumber: 'P.101',
      consultationFee: 250000,
      timeSlotId: 102,
      slotDate: '2026-12-14',
      startTime: '08:30',
      endTime: '09:00',
      symptoms: 'Đau đầu nhẹ và muốn kiểm tra huyết áp',
      rescheduleCount: 0,
      requiresReschedule: false,
      canCancel: true,
      canReschedule: true,
      createdAt: '2026-12-14T07:30:00+07:00',
    },
    {
      id: 3002,
      appointmentCode: 'APT-20261214-0002',
      status: 'PENDING',
      patientId: 2,
      patientCode: 'PAT-20261201-0002',
      patientName: 'Trần Ngọc Linh',
      patientPhone: '0913000002',
      isWalkIn: false,
      doctorId: 2,
      doctorName: 'ThS.BS Trần Thị Bình',
      doctorTitle: 'ThS.BS',
      specialtyId: 2,
      specialtyName: 'Nội Tim mạch',
      roomNumber: 'P.201',
      consultationFee: 350000,
      timeSlotId: 202,
      slotDate: '2026-12-14',
      startTime: '09:00',
      endTime: '09:30',
      symptoms: 'Đau rát họng 2 ngày nhưng đặt nhầm khoa Tim mạch',
      rescheduleCount: 0,
      requiresReschedule: false,
      canCancel: true,
      canReschedule: true,
      createdAt: '2026-12-14T07:45:00+07:00',
    },
    {
      id: 3003,
      appointmentCode: 'APT-20261214-0003',
      status: 'CONFIRMED',
      patientId: 1,
      patientCode: 'PAT-20261201-0001',
      patientName: 'Nguyễn Minh Khôi',
      patientPhone: '0913000001',
      isWalkIn: false,
      doctorId: 2,
      doctorName: 'ThS.BS Trần Thị Bình',
      doctorTitle: 'ThS.BS',
      specialtyId: 2,
      specialtyName: 'Nội Tim mạch',
      roomNumber: 'P.201',
      consultationFee: 350000,
      timeSlotId: 203,
      slotDate: '2026-12-14',
      startTime: '10:00',
      endTime: '10:30',
      symptoms: 'Tái khám tim mạch định kỳ',
      rescheduleCount: 0,
      requiresReschedule: false,
      canCancel: true,
      canReschedule: true,
      createdAt: '2026-12-13T15:00:00+07:00',
    },
    {
      id: 3004,
      appointmentCode: 'APT-20261214-0004',
      status: 'CONFIRMED',
      patientId: 2,
      patientCode: 'PAT-20261201-0002',
      patientName: 'Trần Ngọc Linh',
      patientPhone: '0913000002',
      isWalkIn: false,
      doctorId: 1,
      doctorName: 'BS.CKII Nguyễn Văn An',
      doctorTitle: 'BS.CKII',
      specialtyId: 1,
      specialtyName: 'Nội Tổng quát',
      roomNumber: 'P.101',
      consultationFee: 250000,
      timeSlotId: 101,
      slotDate: '2026-12-14',
      startTime: '08:00',
      endTime: '08:30',
      symptoms: 'Khám sức khỏe tổng quát',
      rescheduleCount: 0,
      requiresReschedule: false,
      canCancel: true,
      canReschedule: true,
      createdAt: '2026-12-13T16:00:00+07:00',
    },
  ];
}

function seedReceptionistSession() {
  saveSessionFromAuthResponse({
    accessToken: 'rc-access-token',
    refreshToken: 'rc-refresh-token',
    tokenType: 'Bearer',
    expiresIn: 1800,
    user: {
      id: 2,
      fullName: 'Lê Thị Mai',
      email: 'reception@clinic.local',
      role: 'RECEPTIONIST',
    },
  });
}

function renderApp(initialEntry = '/receptionist/desk') {
  return render(
    <MemoryRouter initialEntries={[initialEntry]}>
      <AuthProvider>
        <AppRouter />
      </AuthProvider>
    </MemoryRouter>,
  );
}

describe('Task T37 — Quầy Lễ tân SCR-07: điều phối lịch ngày, Xác nhận/Từ chối, Check-in, No-show & Walk-in', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    window.localStorage.clear();
    seedReceptionistSession();

    vi.mocked(clinicApi.getSpecialties).mockResolvedValue({
      data: MOCK_SPECIALTIES,
      isFallback: false,
    });
    vi.mocked(clinicApi.searchDoctors).mockResolvedValue({
      data: MOCK_DOCTORS,
      isFallback: false,
    });
    vi.mocked(clinicApi.getDoctorSlots).mockResolvedValue({
      data: MOCK_SLOTS,
      isFallback: false,
    });
    vi.mocked(receptionistApi.getAppointments).mockResolvedValue({
      data: makeInitialAppointments(),
      isFallback: false,
    });
    vi.mocked(receptionistApi.searchPatients).mockResolvedValue({
      data: MOCK_PATIENTS,
      isFallback: false,
    });
    vi.mocked(notificationApi.getNotifications).mockResolvedValue({
      data: MOCK_NOTIFICATIONS,
      isFallback: false,
    });
  });

  it('lọc nhanh theo mã hẹn/SĐT, Xác nhận 1-click (PENDING -> CONFIRMED) và Từ chối bắt buộc lý do >= 5 ký tự (FR-APT-01)', async () => {
    const user = userEvent.setup();
    const initial = makeInitialAppointments();

    vi.mocked(receptionistApi.confirmAppointment).mockResolvedValueOnce({
      data: {
        ...initial[0],
        status: 'CONFIRMED',
        confirmedAt: '2026-12-14T08:00:00+07:00',
      },
      isFallback: false,
    });

    vi.mocked(receptionistApi.rejectAppointment).mockResolvedValueOnce({
      data: {
        ...initial[1],
        status: 'REJECTED',
        rejectReason: 'Triệu chứng phù hợp chuyên khoa Tai Mũi Họng hơn Tim mạch',
        canCancel: false,
        canReschedule: false,
      },
      isFallback: false,
    });

    renderApp('/receptionist/desk');

    const row3001 = await screen.findByTestId('rc-appointment-row-3001');
    expect(screen.getByTestId('rc-appointment-row-3002')).toBeInTheDocument();

    // Lọc nhanh theo SĐT 0913000001 -> ẩn các lịch của SĐT khác
    const searchInput = screen.getByPlaceholderText(/Tìm mã hẹn APT-.*, SĐT, tên hoặc mã BN/i);
    await user.type(searchInput, '0913000001');
    expect(screen.getByTestId('rc-appointment-row-3001')).toBeInTheDocument();
    expect(screen.queryByTestId('rc-appointment-row-3002')).not.toBeInTheDocument();

    // Xóa bộ lọc tìm kiếm để thấy lại toàn bộ
    await user.clear(searchInput);
    expect(await screen.findByTestId('rc-appointment-row-3002')).toBeInTheDocument();

    // 1-click Xác nhận trên dòng 3001
    await user.click(within(row3001).getByRole('button', { name: /^Xác nhận$/i }));

    await waitFor(() => {
      expect(receptionistApi.confirmAppointment).toHaveBeenCalledWith(3001);
    });
    expect(within(screen.getByTestId('rc-appointment-row-3001')).getByText('Đã xác nhận')).toBeInTheDocument();

    // Nhấn Từ chối trên dòng 3002 -> kiểm tra chặn lý do rỗng / < 5 ký tự (FR-APT-01 AC-2)
    const row3002 = screen.getByTestId('rc-appointment-row-3002');
    await user.click(within(row3002).getByRole('button', { name: /^Từ chối$/i }));

    const rejectDialog = await screen.findByRole('dialog', { name: /Từ chối lịch khám chờ duyệt/i });
    await user.type(within(rejectDialog).getByLabelText(/Lý do từ chối/i), 'Sai');
    await user.click(within(rejectDialog).getByRole('button', { name: /Xác nhận từ chối/i }));
    expect(await within(rejectDialog).findByText(/tối thiểu 5 ký tự/i)).toBeInTheDocument();
    expect(receptionistApi.rejectAppointment).not.toHaveBeenCalled();

    await user.clear(within(rejectDialog).getByLabelText(/Lý do từ chối/i));
    await user.type(
      within(rejectDialog).getByLabelText(/Lý do từ chối/i),
      'Triệu chứng phù hợp chuyên khoa Tai Mũi Họng hơn Tim mạch',
    );
    await user.click(within(rejectDialog).getByRole('button', { name: /Xác nhận từ chối/i }));

    await waitFor(() => {
      expect(receptionistApi.rejectAppointment).toHaveBeenCalledWith(3002, {
        rejectReason: 'Triệu chứng phù hợp chuyên khoa Tai Mũi Họng hơn Tim mạch',
      });
    });
    expect(within(screen.getByTestId('rc-appointment-row-3002')).getByText('Từ chối')).toBeInTheDocument();
  });

  it('thực hiện Check-in cấp số thứ tự (hỗ trợ Check-in trễ lateOverride) và đánh dấu No-show (FR-APT-02, FR-APT-03)', async () => {
    const user = userEvent.setup();
    const initial = makeInitialAppointments();

    vi.mocked(receptionistApi.checkInAppointment).mockResolvedValueOnce({
      data: {
        ...initial[2],
        status: 'CHECKED_IN',
        queueNumber: 5,
        checkedInAt: '2026-12-14T10:18:00+07:00',
        checkInNote: 'Bác sĩ Bình đồng ý tiếp nhận trễ 18 phút',
        canCancel: false,
        canReschedule: false,
      },
      isFallback: false,
    });

    vi.mocked(receptionistApi.markNoShow).mockResolvedValueOnce({
      data: {
        ...initial[3],
        status: 'NO_SHOW',
        noShowNote: 'Quá 20 phút kể từ 08:00 chưa đến quầy check-in',
        canCancel: false,
        canReschedule: false,
      },
      isFallback: false,
    });

    renderApp('/receptionist/desk');

    // Mở hộp thoại Check-in trễ trên lịch CONFIRMED 3003
    const row3003 = await screen.findByTestId('rc-appointment-row-3003');
    await user.click(within(row3003).getByRole('button', { name: /Check-in/i }));

    const checkInDialog = await screen.findByRole('dialog', { name: /Xác nhận Check-in bệnh nhân/i });
    await user.click(within(checkInDialog).getByLabelText(/Xác nhận Check-in trễ/i));
    await user.type(
      within(checkInDialog).getByLabelText(/Ghi chú Check-in/i),
      'Bác sĩ Bình đồng ý tiếp nhận trễ 18 phút',
    );
    await user.click(within(checkInDialog).getByRole('button', { name: /Hoàn tất Check-in/i }));

    await waitFor(() => {
      expect(receptionistApi.checkInAppointment).toHaveBeenCalledWith(3003, {
        lateOverride: true,
        note: 'Bác sĩ Bình đồng ý tiếp nhận trễ 18 phút',
      });
    });

    const updatedRow3003 = screen.getByTestId('rc-appointment-row-3003');
    expect(within(updatedRow3003).getByText('Đã check-in')).toBeInTheDocument();
    expect(within(updatedRow3003).getByText(/STT #5/i)).toBeInTheDocument();

    // Đánh dấu No-show trên lịch CONFIRMED 3004 (FR-APT-03 A1 / BR-16)
    const row3004 = screen.getByTestId('rc-appointment-row-3004');
    await user.click(within(row3004).getByRole('button', { name: /No-show/i }));

    const noShowDialog = await screen.findByRole('dialog', { name: /Đánh dấu vắng mặt \(No-show\)/i });
    await user.type(
      within(noShowDialog).getByLabelText(/Ghi chú vắng mặt/i),
      'Quá 20 phút kể từ 08:00 chưa đến quầy check-in',
    );
    await user.click(within(noShowDialog).getByRole('button', { name: /Xác nhận No-show/i }));

    await waitFor(() => {
      expect(receptionistApi.markNoShow).toHaveBeenCalledWith(3004, {
        note: 'Quá 20 phút kể từ 08:00 chưa đến quầy check-in',
      });
    });

    expect(
      within(screen.getByTestId('rc-appointment-row-3004')).getByText(/Vắng mặt \(No-show\)/i),
    ).toBeInTheDocument();
  });

  it('tạo mới hồ sơ khách Walk-in không có email, đặt lịch hộ Walk-in trạng thái CONFIRMED ngay (xử lý 409 Conflict tự tải lại slot) và tra cứu BN tuân thủ BR-18', async () => {
    const user = userEvent.setup();

    const createdWalkInPatient: ReceptionistPatientItem = {
      id: 3,
      userId: null,
      patientCode: 'PAT-20261214-0003',
      fullName: 'Phạm Quốc Bảo',
      phone: '0913000003',
      email: null,
      dateOfBirth: '1979-03-08',
      gender: 'MALE',
      address: '88 Giải Phóng, Hai Bà Trưng, Hà Nội',
      isWalkIn: true,
    };

    vi.mocked(receptionistApi.createWalkInPatient).mockResolvedValueOnce({
      data: createdWalkInPatient,
      isFallback: false,
    });

    const slotConflictError = new axios.AxiosError(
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
          timestamp: '2026-12-14T08:55:00+07:00',
          status: 409,
          errorCode: 'SLOT_ALREADY_FULL',
          message: 'Khung giờ này vừa có người đặt, vui lòng chọn khung giờ khác.',
          path: '/api/v1/appointments',
          fieldErrors: [],
        },
      },
    );

    vi.mocked(receptionistApi.createWalkInAppointment)
      .mockRejectedValueOnce(slotConflictError)
      .mockResolvedValueOnce({
        data: {
          id: 3099,
          appointmentCode: 'APT-20261214-0099',
          status: 'CONFIRMED',
          patientId: 3,
          patientCode: 'PAT-20261214-0003',
          patientName: 'Phạm Quốc Bảo',
          patientPhone: '0913000003',
          isWalkIn: true,
          doctorId: 1,
          doctorName: 'BS.CKII Nguyễn Văn An',
          doctorTitle: 'BS.CKII',
          specialtyId: 1,
          specialtyName: 'Nội Tổng quát',
          roomNumber: 'P.101',
          consultationFee: 250000,
          timeSlotId: 103,
          slotDate: '2026-12-14',
          startTime: '09:30',
          endTime: '10:00',
          symptoms: 'Khám kiểm tra đường huyết tại quầy walk-in',
          rescheduleCount: 0,
          requiresReschedule: false,
          canCancel: true,
          canReschedule: true,
          createdAt: '2026-12-14T08:56:00+07:00',
        },
        isFallback: false,
      });

    renderApp('/receptionist/desk');

    // Mở Modal Đặt lịch Walk-in
    const walkInBtn = await screen.findByRole('button', { name: /Đặt lịch Walk-in/i });
    await user.click(walkInBtn);

    const walkInDialog = await screen.findByRole('dialog', { name: /Đặt lịch Walk-in/i });

    // Chuyển sang Tab tạo hồ sơ khách Walk-in mới (FR-PAT-02 AC-2)
    await user.click(within(walkInDialog).getByRole('button', { name: /Tạo hồ sơ Walk-in mới/i }));

    await user.type(within(walkInDialog).getByLabelText(/Họ và tên bệnh nhân/i), 'Phạm Quốc Bảo');
    await user.type(within(walkInDialog).getByLabelText(/Số điện thoại/i), '0913000003');
    await user.type(within(walkInDialog).getByLabelText(/Ngày sinh/i), '1979-03-08');
    await user.selectOptions(within(walkInDialog).getByLabelText(/Giới tính/i), 'MALE');
    await user.type(
      within(walkInDialog).getByLabelText(/Địa chỉ/i),
      '88 Giải Phóng, Hai Bà Trưng, Hà Nội',
    );

    await user.click(
      within(walkInDialog).getByRole('button', { name: /Lưu hồ sơ & Chọn bệnh nhân này/i }),
    );

    await waitFor(() => {
      expect(receptionistApi.createWalkInPatient).toHaveBeenCalledWith({
        fullName: 'Phạm Quốc Bảo',
        phone: '0913000003',
        dateOfBirth: '1979-03-08',
        gender: 'MALE',
        email: '',
        address: '88 Giải Phóng, Hai Bà Trưng, Hà Nội',
      });
    });

    expect(await within(walkInDialog).findByText(/PAT-20261214-0003/i)).toBeInTheDocument();

    // Kiểm tra khóa slot FULL (08:00) và BLOCKED (14:00), chọn slot AVAILABLE 09:00 – 09:30 (102)
    const fullSlotBtn = await within(walkInDialog).findByRole('button', { name: /08:00 – 08:30/i });
    const availSlot102 = within(walkInDialog).getByRole('button', { name: /09:00 – 09:30/i });
    const blockedSlotBtn = within(walkInDialog).getByRole('button', { name: /14:00 – 14:30/i });

    expect(fullSlotBtn).toBeDisabled();
    expect(blockedSlotBtn).toBeDisabled();
    expect(availSlot102).toBeEnabled();

    await user.click(availSlot102);
    await user.type(
      within(walkInDialog).getByLabelText(/Triệu chứng \/ Lý do khám/i),
      'Khám kiểm tra đường huyết tại quầy walk-in',
    );

    // Giả lập lần đầu gặp 409 Conflict -> slot 102 chuyển sang FULL khi reload
    vi.mocked(clinicApi.getDoctorSlots).mockResolvedValueOnce({
      data: MOCK_SLOTS.map((s) => (s.id === 102 ? { ...s, bookedCount: 1, status: 'FULL' } : s)),
      isFallback: false,
    });

    await user.click(within(walkInDialog).getByRole('button', { name: /Tạo lịch hẹn Walk-in/i }));

    expect(
      await within(walkInDialog).findByText(
        /Khung giờ này vừa có người đặt, vui lòng chọn khung giờ khác/i,
      ),
    ).toBeInTheDocument();

    const reloadedSlot102 = await within(walkInDialog).findByRole('button', {
      name: /09:00 – 09:30/i,
    });
    expect(reloadedSlot102).toBeDisabled();

    // Chọn slot 09:30 – 10:00 (103) và đặt thành công trạng thái CONFIRMED
    await user.click(within(walkInDialog).getByRole('button', { name: /09:30 – 10:00/i }));
    await user.click(within(walkInDialog).getByRole('button', { name: /Tạo lịch hẹn Walk-in/i }));

    await waitFor(() => {
      expect(receptionistApi.createWalkInAppointment).toHaveBeenLastCalledWith({
        patientId: 3,
        doctorId: 1,
        timeSlotId: 103,
        symptoms: 'Khám kiểm tra đường huyết tại quầy walk-in',
      });
    });

    // Lịch Walk-in mới xuất hiện ngay trong bảng điều phối với trạng thái CONFIRMED
    const newRow = await screen.findByTestId('rc-appointment-row-3099');
    expect(within(newRow).getByText('APT-20261214-0099')).toBeInTheDocument();
    expect(within(newRow).getByText('Đã xác nhận')).toBeInTheDocument();

    // Chuyển sang Tab "Tra cứu hồ sơ Bệnh nhân" (FR-PAT-02 AC-1 & BR-18)
    await user.click(screen.getByRole('tab', { name: /Tra cứu hồ sơ Bệnh nhân/i }));
    expect(await screen.findByText('PAT-20261201-0001')).toBeInTheDocument();
    expect(
      screen.getByText(/Lễ tân chỉ truy cập thông tin hành chính \(BR-18\)/i),
    ).toBeInTheDocument();
  });

  it('xử lý 409 Conflict trùng email khi tạo khách Walk-in (gợi ý chọn hồ sơ hiện có FR-PAT-02 E1), 409 khi Xác nhận lịch vừa bị hủy (FR-APT-01 E1) và Hủy/Sửa hành chính tại quầy', async () => {
    const user = userEvent.setup();
    const initial = makeInitialAppointments();

    // 1) 409 Conflict khi Lễ tân nhấn Xác nhận nhưng bệnh nhân vừa tự hủy trước đó (FR-APT-01 E1)
    const confirmConflict = new axios.AxiosError(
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
          timestamp: '2026-12-14T08:10:00+07:00',
          status: 409,
          errorCode: 'APPOINTMENT_ALREADY_CANCELLED',
          message: 'Lịch khám đã thay đổi trạng thái thành CANCELLED.',
          path: '/api/v1/appointments/3001/confirm',
          fieldErrors: [],
        },
      },
    );
    vi.mocked(receptionistApi.confirmAppointment).mockRejectedValueOnce(confirmConflict);

    // Lần gọi getAppointments tiếp theo sau 409 trả dòng 3001 đã CANCELLED
    vi.mocked(receptionistApi.getAppointments)
      .mockResolvedValueOnce({ data: initial, isFallback: false })
      .mockResolvedValueOnce({
        data: initial.map((a) => (a.id === 3001 ? { ...a, status: 'CANCELLED' } : a)),
        isFallback: false,
      });

    vi.mocked(receptionistApi.cancelAppointment).mockResolvedValueOnce({
      data: {
        ...initial[2],
        status: 'CANCELLED',
        cancelReason: 'Bệnh nhân gọi điện báo hủy trong vòng 2 giờ trước khám',
        canCancel: false,
        canReschedule: false,
      },
      isFallback: false,
    });

    const duplicateEmailError = new axios.AxiosError(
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
          timestamp: '2026-12-14T08:15:00+07:00',
          status: 409,
          errorCode: 'EMAIL_ALREADY_EXISTS',
          message: 'Email patient1@clinic.local đã tồn tại trong hệ thống.',
          path: '/api/v1/patients',
          fieldErrors: [],
        },
      },
    );
    vi.mocked(receptionistApi.createWalkInPatient).mockRejectedValueOnce(duplicateEmailError);

    vi.mocked(receptionistApi.updatePatientAdminInfo).mockResolvedValueOnce({
      data: {
        ...MOCK_PATIENTS[0],
        address: '99 Lê Văn Lương, Thanh Xuân, Hà Nội',
      },
      isFallback: false,
    });

    renderApp('/receptionist/desk');

    const row3001 = await screen.findByTestId('rc-appointment-row-3001');
    await user.click(within(row3001).getByRole('button', { name: /^Xác nhận$/i }));

    expect(
      await screen.findByText(/Lịch khám đã thay đổi trạng thái thành CANCELLED/i),
    ).toBeInTheDocument();
    await waitFor(() => {
      expect(
        within(screen.getByTestId('rc-appointment-row-3001')).getByText('Đã hủy'),
      ).toBeInTheDocument();
    });

    // 2) Lễ tân hủy hộ lịch CONFIRMED 3003 trong vòng 4 giờ trước khám (BR-11 / FR-BOK-03 A1)
    const row3003 = screen.getByTestId('rc-appointment-row-3003');
    await user.click(within(row3003).getByRole('button', { name: /Hủy lịch/i }));
    const cancelDialog = await screen.findByRole('dialog', {
      name: /Hủy lịch khám tại quầy Lễ tân/i,
    });
    await user.type(
      within(cancelDialog).getByLabelText(/Lý do hủy lịch/i),
      'Bệnh nhân gọi điện báo hủy trong vòng 2 giờ trước khám',
    );
    await user.click(within(cancelDialog).getByRole('button', { name: /Xác nhận hủy lịch/i }));
    await waitFor(() => {
      expect(receptionistApi.cancelAppointment).toHaveBeenCalledWith(3003, {
        cancelReason: 'Bệnh nhân gọi điện báo hủy trong vòng 2 giờ trước khám',
      });
    });

    // 3) Tạo khách Walk-in trùng email -> hiển thị nút gợi ý "Chuyển sang chọn hồ sơ hiện có" (FR-PAT-02 E1)
    await user.click(screen.getByRole('button', { name: /Đặt lịch Walk-in/i }));
    const walkInDialog = await screen.findByRole('dialog', { name: /Đặt lịch Walk-in/i });
    await user.click(within(walkInDialog).getByRole('button', { name: /Tạo hồ sơ Walk-in mới/i }));

    await user.type(within(walkInDialog).getByLabelText(/Họ và tên bệnh nhân/i), 'Nguyễn Minh Khôi');
    await user.type(within(walkInDialog).getByLabelText(/Số điện thoại/i), '0913000001');
    await user.type(within(walkInDialog).getByLabelText(/Ngày sinh/i), '1988-05-14');
    await user.type(within(walkInDialog).getByLabelText(/Email/i), 'patient1@clinic.local');
    await user.click(
      within(walkInDialog).getByRole('button', { name: /Lưu hồ sơ & Chọn bệnh nhân này/i }),
    );

    expect(
      await within(walkInDialog).findByText(/Email patient1@clinic.local đã tồn tại/i),
    ).toBeInTheDocument();

    const suggestExistingBtn = within(walkInDialog).getByRole('button', {
      name: /Chuyển sang chọn hồ sơ hiện có/i,
    });
    await user.click(suggestExistingBtn);

    const searchExistingInput = within(walkInDialog).getByLabelText(/Tìm bệnh nhân đã có hồ sơ/i);
    expect(searchExistingInput).toHaveValue('patient1@clinic.local');
    await user.click(within(walkInDialog).getByRole('button', { name: /Đóng hộp thoại/i }));

    // 4) Sửa thông tin hành chính bệnh nhân trên tab Tra cứu Bệnh nhân (FR-PAT-02 A1)
    await user.click(screen.getByRole('tab', { name: /Tra cứu hồ sơ Bệnh nhân/i }));
    const ptRow1 = await screen.findByTestId('rc-patient-row-1');
    await user.click(within(ptRow1).getByRole('button', { name: /Sửa hành chính/i }));

    const editPtDialog = await screen.findByRole('dialog', {
      name: /Cập nhật thông tin hành chính bệnh nhân/i,
    });
    const addrInput = within(editPtDialog).getByLabelText(/Địa chỉ liên hệ/i);
    await user.clear(addrInput);
    await user.type(addrInput, '99 Lê Văn Lương, Thanh Xuân, Hà Nội');
    await user.click(within(editPtDialog).getByRole('button', { name: /Lưu thông tin hành chính/i }));

    await waitFor(() => {
      expect(receptionistApi.updatePatientAdminInfo).toHaveBeenCalledWith(
        1,
        expect.objectContaining({
          address: '99 Lê Văn Lương, Thanh Xuân, Hà Nội',
        }),
      );
    });
    expect(await screen.findByText('99 Lê Văn Lương, Thanh Xuân, Hà Nội')).toBeInTheDocument();
  });
});
