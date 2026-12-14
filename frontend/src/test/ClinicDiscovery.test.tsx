import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { clinicApi } from '../api/clinicApi';
import { AuthProvider } from '../context/AuthContext';
import { AppRouter } from '../routes/AppRouter';
import type { DoctorSummary, Specialty, TimeSlot } from '../types/clinic';
import { saveSessionFromAuthResponse } from '../utils/storage';

vi.mock('../api/clinicApi', () => ({
  clinicApi: {
    getSpecialties: vi.fn(),
    searchDoctors: vi.fn(),
    getDoctorById: vi.fn(),
    getDoctorSlots: vi.fn(),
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
    slotDate: '2026-12-15',
    startTime: '08:00:00',
    endTime: '08:30:00',
    maxPatients: 1,
    bookedCount: 1,
    status: 'FULL',
  },
  {
    id: 202,
    doctorId: 2,
    slotDate: '2026-12-15',
    startTime: '08:30:00',
    endTime: '09:00:00',
    maxPatients: 1,
    bookedCount: 0,
    status: 'AVAILABLE',
  },
  {
    id: 203,
    doctorId: 2,
    slotDate: '2026-12-15',
    startTime: '14:00:00',
    endTime: '14:30:00',
    maxPatients: 1,
    bookedCount: 0,
    status: 'BLOCKED',
  },
];

function renderAppAt(path: string) {
  return render(
    <MemoryRouter initialEntries={[path]}>
      <AuthProvider>
        <AppRouter />
      </AuthProvider>
    </MemoryRouter>,
  );
}

describe('SCR-01 HomePage & SCR-04 DoctorDetailPage (Task T34)', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    window.localStorage.clear();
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
  });

  it('hiển thị Trang chủ với CTA AI, danh mục chuyên khoa và lọc bác sĩ theo chuyên khoa/từ khóa', async () => {
    const user = userEvent.setup();
    renderAppAt('/');

    expect(
      screen.getByRole('link', { name: /Chưa biết chọn khoa nào\? Hỏi AI ngay/i }),
    ).toBeInTheDocument();
    expect(await screen.findByText('BS.CKII Nguyễn Văn An')).toBeInTheDocument();
    expect(screen.getByText('ThS.BS Trần Thị Bình')).toBeInTheDocument();

    vi.mocked(clinicApi.searchDoctors).mockResolvedValueOnce({
      data: [MOCK_DOCTORS[1]],
      isFallback: false,
    });

    await user.click(screen.getByRole('button', { name: 'Nội Tim mạch' }));

    await waitFor(() => {
      expect(clinicApi.searchDoctors).toHaveBeenLastCalledWith(
        expect.objectContaining({ specialtyId: 2 }),
      );
    });
    expect(screen.getByText('ThS.BS Trần Thị Bình')).toBeInTheDocument();
    expect(screen.queryByText('BS.CKII Nguyễn Văn An')).not.toBeInTheDocument();

    vi.mocked(clinicApi.searchDoctors).mockResolvedValueOnce({
      data: [],
      isFallback: false,
    });

    await user.type(screen.getByLabelText(/Tên bác sĩ hoặc từ khóa/i), 'Không tồn tại');
    await user.click(screen.getByRole('button', { name: /Tìm bác sĩ/i }));

    expect(await screen.findByText('Không tìm thấy bác sĩ phù hợp')).toBeInTheDocument();
  });

  it('hiển thị chi tiết bác sĩ, khóa slot FULL/BLOCKED và cho chọn slot AVAILABLE để đặt lịch', async () => {
    const user = userEvent.setup();
    saveSessionFromAuthResponse({
      accessToken: 'patient-token',
      refreshToken: 'patient-refresh',
      tokenType: 'Bearer',
      expiresIn: 1800,
      user: {
        id: 10,
        fullName: 'Nguyễn Minh Khôi',
        email: 'patient1@clinic.local',
        role: 'PATIENT',
      },
    });

    renderAppAt('/doctors/2?date=2026-12-15');

    expect(await screen.findByRole('heading', { name: 'ThS.BS Trần Thị Bình' })).toBeInTheDocument();
    expect(screen.getByText('CCHN-HN-00102')).toBeInTheDocument();

    const fullSlotBtn = await screen.findByRole('button', { name: /08:00 – 08:30/i });
    const availableSlotBtn = screen.getByRole('button', { name: /08:30 – 09:00/i });
    const blockedSlotBtn = screen.getByRole('button', { name: /14:00 – 14:30/i });

    expect(fullSlotBtn).toBeDisabled();
    expect(blockedSlotBtn).toBeDisabled();
    expect(availableSlotBtn).toBeEnabled();

    const continueBtn = screen.getByRole('button', { name: /Tiếp tục đặt lịch khám/i });
    expect(continueBtn).toBeDisabled();

    await user.click(availableSlotBtn);
    expect(availableSlotBtn).toHaveAttribute('aria-pressed', 'true');
    expect(continueBtn).toBeEnabled();

    await user.click(continueBtn);

    expect(
      await screen.findByRole('heading', { name: /Wizard Đặt lịch khám 3 bước/i }),
    ).toBeInTheDocument();
  });
});
