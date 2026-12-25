import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import axios from 'axios';
import { MemoryRouter } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { adminApi } from '../api/adminApi';
import { notificationApi } from '../api/notificationApi';
import { AuthProvider } from '../context/AuthContext';
import {
  createFallbackAdminLeave,
  createFallbackDoctorSchedule,
  resetFallbackAdminStore,
  toggleFallbackSpecialtyStatus,
  updateFallbackAdminUserStatus,
} from '../data/fallbackAdminData';
import { AppRouter } from '../routes/AppRouter';
import type {
  AdminDoctorItem,
  AdminDoctorLeaveItem,
  AdminSpecialtyItem,
  AdminUserItem,
  DoctorScheduleItem,
} from '../types/admin';
import type { NotificationListResponse } from '../types/patient';
import { getClinicDateISO } from '../utils/dateTime';
import { saveSessionFromAuthResponse } from '../utils/storage';

vi.mock('../api/adminApi', () => ({
  adminApi: {
    getUsers: vi.fn(),
    createStaffUser: vi.fn(),
    updateUserStatus: vi.fn(),
    updateUserRole: vi.fn(),
    getSpecialties: vi.fn(),
    createSpecialty: vi.fn(),
    updateSpecialty: vi.fn(),
    updateSpecialtyStatus: vi.fn(),
    getDoctors: vi.fn(),
    createDoctor: vi.fn(),
    updateDoctor: vi.fn(),
    updateDoctorStatus: vi.fn(),
    getSchedules: vi.fn(),
    createSchedule: vi.fn(),
    toggleSlotBlock: vi.fn(),
    getDoctorLeaves: vi.fn(),
    createDoctorLeave: vi.fn(),
    approveDoctorLeave: vi.fn(),
    rejectDoctorLeave: vi.fn(),
  },
}));

vi.mock('../api/notificationApi', () => ({
  notificationApi: {
    getNotifications: vi.fn(),
    markAsRead: vi.fn(),
    markAllAsRead: vi.fn(),
  },
}));

const MOCK_NOTIFICATIONS: NotificationListResponse = {
  unreadCount: 0,
  items: [],
};

function makeUsers(): AdminUserItem[] {
  return [
    {
      id: 99,
      fullName: 'Quản trị viên Hệ thống',
      email: 'admin@clinic.local',
      phone: '0911000099',
      role: 'ADMIN',
      status: 'ACTIVE',
      lockedUntil: null,
      lastLoginAt: '2026-12-15T07:45:00+07:00',
      createdAt: '2026-12-01T08:00:00+07:00',
    },
    {
      id: 3,
      fullName: 'BS.CKII Nguyễn Văn An',
      email: 'bs.nguyenvanan@clinic.local',
      phone: '0912000001',
      role: 'DOCTOR',
      status: 'ACTIVE',
      lockedUntil: null,
      lastLoginAt: '2026-12-15T07:50:00+07:00',
      createdAt: '2026-12-01T08:05:00+07:00',
    },
    {
      id: 8,
      fullName: 'BS Trần Quốc Tuấn',
      email: 'bs.tuan@clinic.local',
      phone: '0912000008',
      role: 'DOCTOR',
      status: 'ACTIVE',
      lockedUntil: null,
      lastLoginAt: null,
      createdAt: '2026-12-14T10:00:00+07:00',
    },
    {
      id: 5,
      fullName: 'Lễ tân Nguyễn Mai Phương',
      email: 'reception@clinic.local',
      phone: '0912000005',
      role: 'RECEPTIONIST',
      status: 'ACTIVE',
      lockedUntil: null,
      lastLoginAt: '2026-12-15T07:30:00+07:00',
      createdAt: '2026-12-01T08:10:00+07:00',
    },
    {
      id: 21,
      fullName: 'Nguyễn Minh Khôi',
      email: 'patient.khoi@clinic.local',
      phone: '0913000001',
      role: 'PATIENT',
      status: 'ACTIVE',
      lockedUntil: null,
      lastLoginAt: '2026-12-14T20:10:00+07:00',
      createdAt: '2026-12-05T09:00:00+07:00',
    },
  ];
}

function makeSpecialties(): AdminSpecialtyItem[] {
  return [
    {
      id: 1,
      code: 'INTERNAL_MEDICINE',
      name: 'Nội Tổng quát',
      description: 'Khám tổng quát, sốt, mệt mỏi, khám sức khỏe định kỳ và bệnh lý nội khoa.',
      isActive: true,
      doctorCount: 1,
      upcomingAppointmentCount: 0,
    },
    {
      id: 2,
      code: 'CARDIOLOGY',
      name: 'Nội Tim mạch',
      description: 'Thăm khám tăng huyết áp, đau tức ngực, rối loạn nhịp tim và mạch vành.',
      isActive: true,
      doctorCount: 1,
      upcomingAppointmentCount: 2,
    },
    {
      id: 8,
      code: 'OPHTHALMOLOGY',
      name: 'Mắt',
      description: 'Thăm khám đau mắt đỏ, mờ mắt, khô mắt, tật khúc xạ và bệnh lý nhãn khoa.',
      isActive: false,
      doctorCount: 0,
      upcomingAppointmentCount: 0,
    },
  ];
}

function makeDoctors(): AdminDoctorItem[] {
  return [
    {
      id: 1,
      userId: 3,
      userEmail: 'bs.nguyenvanan@clinic.local',
      userPhone: '0912000001',
      fullName: 'Nguyễn Văn An',
      title: 'BS.CKII',
      specialtyId: 1,
      specialtyCode: 'INTERNAL_MEDICINE',
      specialtyName: 'Nội Tổng quát',
      licenseNumber: 'CCHN-HN-00101',
      yearsOfExperience: 15,
      consultationFee: 250000,
      roomNumber: 'P.101',
      bio: 'Chuyên gia Nội Tổng quát 15 năm kinh nghiệm.',
      status: 'ACTIVE',
    },
  ];
}

function makeSchedules(): DoctorScheduleItem[] {
  return [
    {
      id: 301,
      doctorId: 1,
      doctorName: 'BS.CKII Nguyễn Văn An',
      specialtyName: 'Nội Tổng quát',
      roomNumber: 'P.101',
      workDate: '2026-12-16',
      startTime: '08:00',
      endTime: '10:00',
      slotDurationMinutes: 30,
      maxPatientsPerSlot: 1,
      generatedSlotCount: 4,
      availableSlotCount: 3,
      bookedSlotCount: 1,
      blockedSlotCount: 0,
      slots: [
        {
          id: 9001,
          doctorId: 1,
          slotDate: '2026-12-16',
          startTime: '08:00',
          endTime: '08:30',
          maxPatients: 1,
          bookedCount: 1,
          status: 'FULL',
        },
        {
          id: 9002,
          doctorId: 1,
          slotDate: '2026-12-16',
          startTime: '08:30',
          endTime: '09:00',
          maxPatients: 1,
          bookedCount: 0,
          status: 'AVAILABLE',
        },
        {
          id: 9003,
          doctorId: 1,
          slotDate: '2026-12-16',
          startTime: '09:00',
          endTime: '09:30',
          maxPatients: 1,
          bookedCount: 0,
          status: 'AVAILABLE',
        },
        {
          id: 9004,
          doctorId: 1,
          slotDate: '2026-12-16',
          startTime: '09:30',
          endTime: '10:00',
          maxPatients: 1,
          bookedCount: 0,
          status: 'AVAILABLE',
        },
      ],
    },
  ];
}

function makeLeaves(): AdminDoctorLeaveItem[] {
  return [
    {
      id: 701,
      doctorId: 1,
      doctorName: 'BS.CKII Nguyễn Văn An',
      specialtyName: 'Nội Tổng quát',
      leaveType: 'PLANNED',
      startDateTime: '2026-12-18T08:00:00+07:00',
      endDateTime: '2026-12-18T12:00:00+07:00',
      reason: 'Tham dự hội thảo Tim mạch - Nội khoa toàn quốc',
      status: 'PENDING',
      affectedAppointmentCount: 2,
      affectedAppointmentCodes: ['APT-20261218-0001', 'APT-20261218-0002'],
      createdAt: '2026-12-15T08:00:00+07:00',
    },
  ];
}

function seedAdminSession() {
  saveSessionFromAuthResponse({
    accessToken: 'admin-access-token',
    refreshToken: 'admin-refresh-token',
    tokenType: 'Bearer',
    expiresIn: 1800,
    user: {
      id: 99,
      fullName: 'Quản trị viên Hệ thống',
      email: 'admin@clinic.local',
      role: 'ADMIN',
    },
  });
}

function renderApp(initialEntry = '/admin/management') {
  return render(
    <MemoryRouter initialEntries={[initialEntry]}>
      <AuthProvider>
        <AppRouter />
      </AuthProvider>
    </MemoryRouter>,
  );
}

function makeApiError(status: number, errorCode: string, message: string) {
  return new axios.AxiosError(message, 'ERR_BAD_REQUEST', undefined, undefined, {
    status,
    statusText: 'Error',
    headers: {},
    config: { headers: new axios.AxiosHeaders() },
    data: {
      timestamp: '2026-12-15T09:00:00+07:00',
      status,
      errorCode,
      message,
      path: '/api/v1/admin',
      fieldErrors: [],
    },
  });
}

describe('Task T39 — Màn hình Quản trị viên SCR-10 (CRUD Tài khoản, Chuyên khoa, Bác sĩ, Ca làm việc & Duyệt nghỉ)', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    window.localStorage.clear();
    seedAdminSession();

    vi.mocked(adminApi.getUsers).mockResolvedValue({ data: makeUsers(), isFallback: false });
    vi.mocked(adminApi.getSpecialties).mockResolvedValue({
      data: makeSpecialties(),
      isFallback: false,
    });
    vi.mocked(adminApi.getDoctors).mockResolvedValue({ data: makeDoctors(), isFallback: false });
    vi.mocked(adminApi.getSchedules).mockResolvedValue({
      data: makeSchedules(),
      isFallback: false,
    });
    vi.mocked(adminApi.getDoctorLeaves).mockResolvedValue({
      data: makeLeaves(),
      isFallback: false,
    });
    vi.mocked(notificationApi.getNotifications).mockResolvedValue({
      data: MOCK_NOTIFICATIONS,
      isFallback: false,
    });
  });

  it('Tab Tài khoản & RBAC (FR-AUTH-04): lọc theo vai trò/từ khóa, chặn tự khóa chính mình (E1), tạo tài khoản Lễ tân và khóa tài khoản Bác sĩ', async () => {
    const user = userEvent.setup({ delay: null });

    vi.mocked(adminApi.createStaffUser).mockResolvedValueOnce({
      data: {
        id: 105,
        fullName: 'Lễ tân Lê Thu Hà',
        email: 'letan.ha@clinic.local',
        phone: '0914567890',
        role: 'RECEPTIONIST',
        status: 'ACTIVE',
        lockedUntil: null,
        lastLoginAt: null,
        createdAt: '2026-12-15T09:10:00+07:00',
      },
      isFallback: false,
    });

    vi.mocked(adminApi.updateUserStatus).mockResolvedValueOnce({
      data: {
        ...makeUsers()[1],
        status: 'INACTIVE',
      },
      isFallback: false,
    });

    renderApp('/admin/management');

    // Dòng của chính tài khoản Admin đang đăng nhập (id 99) không cho tự khóa (FR-AUTH-04 E1)
    const selfRow = await screen.findByTestId('admin-user-row-99');
    const selfLockBtn = within(selfRow).getByRole('button', { name: /Đang dùng/i });
    expect(selfLockBtn).toBeDisabled();

    // Mở modal Tạo tài khoản nhân sự
    await user.click(screen.getByRole('button', { name: /Tạo tài khoản nhân sự/i }));
    const createDialog = await screen.findByRole('dialog', { name: /Tạo tài khoản nhân sự mới/i });

    // Submit rỗng -> hiển thị lỗi validation inline
    await user.click(within(createDialog).getByRole('button', { name: /Tạo tài khoản$/i }));
    expect(await within(createDialog).findByText(/Họ tên không được để trống/i)).toBeInTheDocument();
    expect(adminApi.createStaffUser).not.toHaveBeenCalled();

    // Nhập hợp lệ tài khoản RECEPTIONIST
    await user.type(within(createDialog).getByLabelText(/Họ và tên nhân sự/i), 'Lễ tân Lê Thu Hà');
    await user.type(within(createDialog).getByLabelText(/Email đăng nhập/i), 'letan.ha@clinic.local');
    await user.type(within(createDialog).getByLabelText(/Số điện thoại/i), '0914567890');
    await user.selectOptions(within(createDialog).getByLabelText(/Vai trò nhân sự/i), 'RECEPTIONIST');
    await user.click(within(createDialog).getByRole('button', { name: /Tạo tài khoản$/i }));

    await waitFor(() => {
      expect(adminApi.createStaffUser).toHaveBeenCalledWith({
        fullName: 'Lễ tân Lê Thu Hà',
        email: 'letan.ha@clinic.local',
        phone: '0914567890',
        role: 'RECEPTIONIST',
        password: '',
      });
    });
    expect(await screen.findByText('Lễ tân Lê Thu Hà')).toBeInTheDocument();

    // Khóa tài khoản Bác sĩ Nguyễn Văn An (id 3) qua hộp thoại xác nhận
    const doctorRow = screen.getByTestId('admin-user-row-3');
    await user.click(within(doctorRow).getByRole('button', { name: /Khóa tài khoản/i }));
    const confirmLockDialog = await screen.findByRole('dialog', {
      name: /Xác nhận khóa tài khoản/i,
    });
    await user.click(within(confirmLockDialog).getByRole('button', { name: /Xác nhận khóa/i }));

    await waitFor(() => {
      expect(adminApi.updateUserStatus).toHaveBeenCalledWith(3, { status: 'INACTIVE' });
    });
    expect(within(screen.getByTestId('admin-user-row-3')).getByText('Đã khóa')).toBeInTheDocument();
  });

  it('Tab Chuyên khoa (FR-DOC-01, BR-06, TC-04) & Hồ sơ Bác sĩ (FR-DOC-02): thêm chuyên khoa, chặn tắt chuyên khoa còn lịch hẹn tương lai và tạo hồ sơ Bác sĩ mới', async () => {
    const user = userEvent.setup({ delay: null });

    vi.mocked(adminApi.createSpecialty).mockResolvedValueOnce({
      data: {
        id: 9,
        code: 'NEUROLOGY',
        name: 'Nội Thần kinh',
        description: 'Thăm khám đau đầu, rối loạn tiền đình, mất ngủ và thần kinh ngoại biên.',
        isActive: true,
        doctorCount: 0,
        upcomingAppointmentCount: 0,
      },
      isFallback: false,
    });

    vi.mocked(adminApi.updateSpecialtyStatus).mockRejectedValueOnce(
      makeApiError(
        400,
        'SPECIALTY_HAS_UPCOMING_APPOINTMENTS',
        'Không thể ngừng hoạt động chuyên khoa Nội Tim mạch vì đang có 2 lịch khám PENDING/CONFIRMED trong tương lai (BR-06).',
      ),
    );

    vi.mocked(adminApi.createDoctor).mockResolvedValueOnce({
      data: {
        id: 5,
        userId: 8,
        userEmail: 'bs.tuan@clinic.local',
        userPhone: '0912000008',
        fullName: 'BS Trần Quốc Tuấn',
        title: 'ThS.BS',
        specialtyId: 2,
        specialtyCode: 'CARDIOLOGY',
        specialtyName: 'Nội Tim mạch',
        licenseNumber: 'CCHN-HN-12345',
        yearsOfExperience: 10,
        consultationFee: 320000,
        roomNumber: 'P.205',
        bio: 'Chuyên sâu Tim mạch và siêu âm tim.',
        status: 'ACTIVE',
      },
      isFallback: false,
    });

    renderApp('/admin/management');

    // Chuyển sang Tab Chuyên khoa
    await user.click(await screen.findByRole('tab', { name: /Chuyên khoa/i }));

    // Thử ngừng hoạt động chuyên khoa Nội Tim mạch (đang có 2 lịch tương lai) -> báo lỗi BR-06
    const cardioRow = await screen.findByTestId('admin-specialty-row-2');
    await user.click(within(cardioRow).getByRole('button', { name: /Ngừng hoạt động/i }));
    expect(
      await screen.findByText(/đang có 2 lịch khám PENDING\/CONFIRMED trong tương lai/i),
    ).toBeInTheDocument();

    // Thêm chuyên khoa mới NEUROLOGY
    await user.click(screen.getByRole('button', { name: /Thêm chuyên khoa/i }));
    const specDialog = await screen.findByRole('dialog', { name: /Thêm chuyên khoa mới/i });
    await user.type(within(specDialog).getByLabelText(/Mã chuyên khoa/i), 'NEUROLOGY');
    await user.type(within(specDialog).getByLabelText(/Tên chuyên khoa/i), 'Nội Thần kinh');
    await user.type(
      within(specDialog).getByLabelText(/Mô tả phạm vi khám/i),
      'Thăm khám đau đầu, rối loạn tiền đình, mất ngủ và thần kinh ngoại biên.',
    );
    await user.click(within(specDialog).getByRole('button', { name: /Lưu chuyên khoa/i }));

    await waitFor(() => {
      expect(adminApi.createSpecialty).toHaveBeenCalledWith({
        code: 'NEUROLOGY',
        name: 'Nội Thần kinh',
        description: 'Thăm khám đau đầu, rối loạn tiền đình, mất ngủ và thần kinh ngoại biên.',
      });
    });
    expect(await screen.findByText('Nội Thần kinh')).toBeInTheDocument();

    // Chuyển sang Tab Hồ sơ Bác sĩ
    await user.click(screen.getByRole('tab', { name: /Hồ sơ Bác sĩ/i }));
    await user.click(await screen.findByRole('button', { name: /Thêm hồ sơ bác sĩ/i }));
    const docDialog = await screen.findByRole('dialog', { name: /Thêm hồ sơ Bác sĩ/i });

    // Dropdown chuyên khoa chỉ cho chọn các chuyên khoa ACTIVE (không liệt kê Mắt đã INACTIVE theo BR-06)
    const specialtySelect = within(docDialog).getByLabelText(/Chuyên khoa hoạt động/i);
    expect(within(specialtySelect).queryByRole('option', { name: /^Mắt$/i })).not.toBeInTheDocument();

    await user.selectOptions(within(docDialog).getByLabelText(/Tài khoản Bác sĩ/i), '8');
    await user.selectOptions(specialtySelect, '2');
    await user.type(within(docDialog).getByLabelText(/Học vị \/ Chức danh/i), 'ThS.BS');
    await user.type(within(docDialog).getByLabelText(/Số chứng chỉ hành nghề/i), 'CCHN-HN-12345');
    const expInput = within(docDialog).getByLabelText(/Số năm kinh nghiệm/i);
    await user.clear(expInput);
    await user.type(expInput, '10');
    const feeInput = within(docDialog).getByLabelText(/Phí khám tham khảo/i);
    await user.clear(feeInput);
    await user.type(feeInput, '320000');
    await user.type(within(docDialog).getByLabelText(/Phòng khám số/i), 'P.205');
    await user.type(
      within(docDialog).getByLabelText(/Tiểu sử \/ Giới thiệu chuyên môn/i),
      'Chuyên sâu Tim mạch và siêu âm tim.',
    );
    await user.click(within(docDialog).getByRole('button', { name: /Lưu hồ sơ bác sĩ/i }));

    await waitFor(() => {
      expect(adminApi.createDoctor).toHaveBeenCalledWith(
        expect.objectContaining({
          userId: 8,
          specialtyId: 2,
          title: 'ThS.BS',
          licenseNumber: 'CCHN-HN-12345',
          yearsOfExperience: 10,
          consultationFee: 320000,
          roomNumber: 'P.205',
        }),
      );
    });
    expect(await screen.findByText('CCHN-HN-12345')).toBeInTheDocument();
  });

  it('Tab Ca làm việc & Slot (FR-SCH-01, BR-07, TC-05): tạo ca sinh 8 slot, hiển thị lỗi 409 khi ca chồng chéo và khóa thủ công slot chưa có người đặt', async () => {
    const user = userEvent.setup({ delay: null });

    const generatedEightSlots = Array.from({ length: 8 }, (_, idx) => {
      const startTotal = 8 * 60 + idx * 30;
      const endTotal = startTotal + 30;
      const pad = (n: number) => String(n).padStart(2, '0');
      return {
        id: 9500 + idx,
        doctorId: 1,
        slotDate: '2026-12-17',
        startTime: `${pad(Math.floor(startTotal / 60))}:${pad(startTotal % 60)}`,
        endTime: `${pad(Math.floor(endTotal / 60))}:${pad(endTotal % 60)}`,
        maxPatients: 1,
        bookedCount: 0,
        status: 'AVAILABLE' as const,
      };
    });

    vi.mocked(adminApi.createSchedule)
      .mockRejectedValueOnce(
        makeApiError(
          409,
          'SCHEDULE_OVERLAP',
          'Ca làm việc 09:00–12:00 giao nhau với ca 08:00–10:00 ngày 16/12/2026 của BS.CKII Nguyễn Văn An (BR-07).',
        ),
      )
      .mockResolvedValueOnce({
        data: {
          totalGeneratedSlots: 8,
          schedules: [
            {
              id: 302,
              doctorId: 1,
              doctorName: 'BS.CKII Nguyễn Văn An',
              specialtyName: 'Nội Tổng quát',
              roomNumber: 'P.101',
              workDate: '2026-12-17',
              startTime: '08:00',
              endTime: '12:00',
              slotDurationMinutes: 30,
              maxPatientsPerSlot: 1,
              generatedSlotCount: 8,
              availableSlotCount: 8,
              bookedSlotCount: 0,
              blockedSlotCount: 0,
              slots: generatedEightSlots,
            },
          ],
        },
        isFallback: false,
      });

    vi.mocked(adminApi.toggleSlotBlock).mockResolvedValueOnce({
      data: {
        ...makeSchedules()[0].slots[1],
        status: 'BLOCKED',
      },
      isFallback: false,
    });

    renderApp('/admin/management');
    await user.click(await screen.findByRole('tab', { name: /Ca làm việc & Slot/i }));

    // Slot 9001 đã FULL (bookedCount = 1) -> nút khóa thủ công bị disabled (FR-SCH-01 A1)
    const fullSlotCard = await screen.findByTestId('admin-slot-chip-9001');
    expect(within(fullSlotCard).getByRole('button')).toBeDisabled();

    // Slot 9002 đang AVAILABLE (bookedCount = 0) -> khóa thủ công sang BLOCKED
    const availSlotCard = screen.getByTestId('admin-slot-chip-9002');
    await user.click(within(availSlotCard).getByRole('button', { name: /Khóa slot/i }));
    await waitFor(() => {
      expect(adminApi.toggleSlotBlock).toHaveBeenCalledWith(301, 9002, true);
    });

    // Mở modal Tạo ca làm việc -> thử tạo ca trùng giờ -> báo lỗi 409 (BR-07, TC-05)
    await user.click(screen.getByRole('button', { name: /Tạo ca làm việc/i }));
    const schDialog = await screen.findByRole('dialog', {
      name: /Thiết lập ca làm việc & Sinh khung giờ/i,
    });

    const dateInput = within(schDialog).getByLabelText(/Ngày làm việc/i);
    const futureDay1 = getClinicDateISO(1);
    const futureDay2 = getClinicDateISO(2);
    await user.clear(dateInput);
    await user.type(dateInput, futureDay1);
    const startInput = within(schDialog).getByLabelText(/Giờ bắt đầu ca/i);
    await user.clear(startInput);
    await user.type(startInput, '09:00');
    const endInput = within(schDialog).getByLabelText(/Giờ kết thúc ca/i);
    await user.clear(endInput);
    await user.type(endInput, '12:00');

    await user.click(within(schDialog).getByRole('button', { name: /Tạo ca & Sinh slot/i }));
    expect(
      await within(schDialog).findByText(/giao nhau với ca 08:00–10:00/i),
    ).toBeInTheDocument();

    // Đổi sang ngày tương lai tiếp theo ca 08:00–12:00 -> sinh thành công 8 slot
    await user.clear(dateInput);
    await user.type(dateInput, futureDay2);
    await user.clear(startInput);
    await user.type(startInput, '08:00');
    await user.click(within(schDialog).getByRole('button', { name: /Tạo ca & Sinh slot/i }));

    await waitFor(() => {
      expect(adminApi.createSchedule).toHaveBeenCalledTimes(2);
    });
    expect(await screen.findByText(/Đã tạo 1 ca làm việc và sinh 8 khung giờ/i)).toBeInTheDocument();
  });

  it('Tab Duyệt lịch nghỉ (FR-SCH-02, BR-13, TC-06): hiển thị cảnh báo số lịch hẹn bị ảnh hưởng khi duyệt nghỉ và nhập trực tiếp lịch nghỉ đột xuất', async () => {
    const user = userEvent.setup({ delay: null });

    vi.mocked(adminApi.approveDoctorLeave).mockResolvedValueOnce({
      data: {
        ...makeLeaves()[0],
        status: 'APPROVED',
        blockedSlotCount: 8,
        approvedByName: 'Quản trị viên Hệ thống',
      },
      isFallback: false,
    });

    vi.mocked(adminApi.createDoctorLeave).mockResolvedValueOnce({
      data: {
        id: 702,
        doctorId: 1,
        doctorName: 'BS.CKII Nguyễn Văn An',
        specialtyName: 'Nội Tổng quát',
        leaveType: 'EMERGENCY',
        startDateTime: '2026-12-19T13:30:00+07:00',
        endDateTime: '2026-12-19T17:30:00+07:00',
        reason: 'Bác sĩ có lịch hội chẩn cấp cứu ngoại viện đột xuất',
        status: 'APPROVED',
        affectedAppointmentCount: 1,
        blockedSlotCount: 4,
        approvedByName: 'Quản trị viên Hệ thống',
        createdAt: '2026-12-15T09:20:00+07:00',
      },
      isFallback: false,
    });

    renderApp('/admin/management');
    await user.click(await screen.findByRole('tab', { name: /Duyệt lịch nghỉ/i }));

    const leaveRow = await screen.findByTestId('admin-leave-row-701');
    expect(within(leaveRow).getByText(/2 lịch hẹn bị ảnh hưởng/i)).toBeInTheDocument();

    // Bấm Duyệt -> mở hộp thoại xác nhận nêu rõ cảnh báo BR-13
    await user.click(within(leaveRow).getByRole('button', { name: /Duyệt nghỉ/i }));
    const approveDialog = await screen.findByRole('dialog', {
      name: /Xác nhận duyệt lịch nghỉ Bác sĩ/i,
    });
    expect(within(approveDialog).getByText(/APT-20261218-0001/i)).toBeInTheDocument();

    await user.click(
      within(approveDialog).getByRole('button', { name: /Xác nhận duyệt & Khóa slot/i }),
    );

    await waitFor(() => {
      expect(adminApi.approveDoctorLeave).toHaveBeenCalledWith(701);
    });
    expect(await screen.findByText(/Đã duyệt lịch nghỉ và khóa/i)).toBeInTheDocument();

    // Nhập trực tiếp lịch nghỉ đột xuất (EMERGENCY) -> áp dụng ngay APPROVED
    await user.click(screen.getByRole('button', { name: /Nhập lịch nghỉ \/ Nghỉ đột xuất/i }));
    const createLeaveDialog = await screen.findByRole('dialog', {
      name: /Nhập lịch nghỉ Bác sĩ/i,
    });
    await user.selectOptions(
      within(createLeaveDialog).getByLabelText(/Hình thức nghỉ/i),
      'EMERGENCY',
    );
    const startInput = within(createLeaveDialog).getByLabelText(/Thời gian bắt đầu nghỉ/i);
    const endInput = within(createLeaveDialog).getByLabelText(/Thời gian kết thúc nghỉ/i);
    const emergencyDay = getClinicDateISO(4);
    await user.clear(startInput);
    await user.type(startInput, `${emergencyDay}T13:30`);
    await user.clear(endInput);
    await user.type(endInput, `${emergencyDay}T17:30`);
    await user.type(
      within(createLeaveDialog).getByLabelText(/Lý do nghỉ/i),
      'Bác sĩ có lịch hội chẩn cấp cứu ngoại viện đột xuất',
    );
    await user.click(
      within(createLeaveDialog).getByRole('button', { name: /Áp dụng nghỉ đột xuất/i }),
    );

    await waitFor(() => {
      expect(adminApi.createDoctorLeave).toHaveBeenCalledWith({
        doctorId: 1,
        leaveType: 'EMERGENCY',
        startDateTime: `${emergencyDay}T13:30`,
        endDateTime: `${emergencyDay}T17:30`,
        reason: 'Bác sĩ có lịch hội chẩn cấp cứu ngoại viện đột xuất',
      });
    });
  });

  it('kiểm chứng trực tiếp domain engine trong fallbackAdminData: sinh đúng 8 slot 30p, chặn ca chồng chéo (TC-05), chặn tự khóa Admin (FR-AUTH-04 E1), chặn tắt khoa còn lịch (TC-04) và khóa slot khi nghỉ đột xuất (TC-06)', () => {
    resetFallbackAdminStore();

    // 1. Không cho tự khóa chính tài khoản Admin đang đăng nhập (FR-AUTH-04 E1)
    expect(() => updateFallbackAdminUserStatus(99, { status: 'INACTIVE' }, 99)).toThrow(
      /Không thể tự khóa tài khoản quản trị đang sử dụng/i,
    );

    // 2. Chặn tắt chuyên khoa đang có lịch hẹn PENDING/CONFIRMED tương lai (BR-06, TC-04)
    expect(() => toggleFallbackSpecialtyStatus(2, false)).toThrow(/lịch khám/i);

    // 3. Tạo ca 08:00–12:00 (slot 30p) -> sinh đúng 8 slot liên tiếp; tạo tiếp 11:00–14:00 cùng ngày bị chặn (BR-07, TC-05)
    const testWorkDate = getClinicDateISO(10);
    const created = createFallbackDoctorSchedule({
      doctorId: 1,
      mode: 'SINGLE',
      workDate: testWorkDate,
      startTime: '08:00',
      endTime: '12:00',
      slotDurationMinutes: 30,
      maxPatientsPerSlot: 1,
    });
    expect(created.totalGeneratedSlots).toBe(8);
    expect(created.schedules[0].slots[0].startTime).toBe('08:00');
    expect(created.schedules[0].slots[7].endTime).toBe('12:00');

    expect(() =>
      createFallbackDoctorSchedule({
        doctorId: 1,
        mode: 'SINGLE',
        workDate: testWorkDate,
        startTime: '11:00',
        endTime: '14:00',
        slotDurationMinutes: 30,
        maxPatientsPerSlot: 1,
      }),
    ).toThrow(/giao nhau/i);

    // 4. Bác sĩ nghỉ đột xuất 09:00–11:00 ngày testWorkDate -> tự động APPROVED và chuyển đúng 4 slot trong khung giờ đó sang BLOCKED (TC-06, BR-13)
    const emergencyLeave = createFallbackAdminLeave({
      doctorId: 1,
      leaveType: 'EMERGENCY',
      startDateTime: `${testWorkDate}T09:00`,
      endDateTime: `${testWorkDate}T11:00`,
      reason: 'Hội chẩn cấp cứu liên viện đột xuất',
    });
    expect(emergencyLeave.status).toBe('APPROVED');
    expect(emergencyLeave.blockedSlotCount).toBe(4);
  });
});
