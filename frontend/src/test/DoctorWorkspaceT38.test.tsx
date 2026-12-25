import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import axios from 'axios';
import { MemoryRouter } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { aiApi } from '../api/aiApi';
import { doctorApi } from '../api/doctorApi';
import { notificationApi } from '../api/notificationApi';
import { AuthProvider } from '../context/AuthContext';
import { AppRouter } from '../routes/AppRouter';
import type { MedicalRecordSummaryResponse } from '../types/ai';
import type {
  DoctorAppointmentItem,
  DoctorLeaveItem,
  DoctorMedicalRecord,
} from '../types/doctor';
import type { NotificationListResponse } from '../types/patient';
import { getClinicDateISO } from '../utils/dateTime';
import { saveSessionFromAuthResponse } from '../utils/storage';

vi.mock('../api/doctorApi', () => ({
  doctorApi: {
    getAppointments: vi.fn(),
    getAppointmentDetail: vi.fn(),
    getMedicalRecordByAppointment: vi.fn(),
    saveMedicalRecord: vi.fn(),
    appendAddendum: vi.fn(),
    completeAppointment: vi.fn(),
    getPatientMedicalHistory: vi.fn(),
    getMyLeaves: vi.fn(),
    requestLeave: vi.fn(),
  },
}));

vi.mock('../api/aiApi', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../api/aiApi')>();
  return {
    ...actual,
    aiApi: {
      ...actual.aiApi,
      summarizeMedicalRecord: vi.fn(),
    },
  };
});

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

function makeDoctorAppointments(): DoctorAppointmentItem[] {
  return [
    {
      id: 4001,
      appointmentCode: 'APT-20261215-0001',
      status: 'CHECKED_IN',
      queueNumber: 1,
      slotDate: '2026-12-15',
      startTime: '08:00',
      endTime: '08:30',
      roomNumber: 'P.101',
      doctorId: 1,
      doctorName: 'BS.CKII Nguyễn Văn An',
      specialtyName: 'Nội Tổng quát',
      symptoms: 'Đau đầu buổi sáng, hồi hộp nhẹ, cần tái khám huyết áp',
      checkedInAt: '2026-12-15T07:50:00+07:00',
      completedAt: null,
      hasMedicalRecord: false,
      isLockedAfter24h: false,
      patient: {
        id: 1,
        patientCode: 'PAT-20261201-0001',
        fullName: 'Nguyễn Minh Khôi',
        phone: '0913000001',
        dateOfBirth: '1988-05-14',
        age: 38,
        gender: 'MALE',
        bloodType: 'O+',
        allergies: 'Dị ứng Penicillin (phát ban da), dị ứng hải sản vỏ cứng',
        chronicConditions: 'Tăng huyết áp độ 1 (đang theo dõi định kỳ)',
      },
    },
    {
      id: 4002,
      appointmentCode: 'APT-20261215-0002',
      status: 'CONFIRMED',
      queueNumber: null,
      slotDate: '2026-12-15',
      startTime: '08:30',
      endTime: '09:00',
      roomNumber: 'P.101',
      doctorId: 1,
      doctorName: 'BS.CKII Nguyễn Văn An',
      specialtyName: 'Nội Tổng quát',
      symptoms: 'Ho khan, đau rát họng 3 ngày',
      checkedInAt: null,
      completedAt: null,
      hasMedicalRecord: false,
      isLockedAfter24h: false,
      patient: {
        id: 2,
        patientCode: 'PAT-20261201-0002',
        fullName: 'Trần Ngọc Linh',
        phone: '0913000002',
        dateOfBirth: '1996-11-22',
        age: 30,
        gender: 'FEMALE',
        bloodType: 'A+',
        allergies: '',
        chronicConditions: 'Viêm mũi dị ứng theo mùa',
      },
    },
    {
      id: 4003,
      appointmentCode: 'APT-20261210-0009',
      status: 'COMPLETED',
      queueNumber: 2,
      slotDate: '2026-12-10',
      startTime: '09:00',
      endTime: '09:30',
      roomNumber: 'P.101',
      doctorId: 1,
      doctorName: 'BS.CKII Nguyễn Văn An',
      specialtyName: 'Nội Tổng quát',
      symptoms: 'Tái khám tăng huyết áp định kỳ',
      checkedInAt: '2026-12-10T08:50:00+07:00',
      completedAt: '2026-12-10T09:25:00+07:00',
      hasMedicalRecord: true,
      isLockedAfter24h: true,
      patient: {
        id: 1,
        patientCode: 'PAT-20261201-0001',
        fullName: 'Nguyễn Minh Khôi',
        phone: '0913000001',
        dateOfBirth: '1988-05-14',
        age: 38,
        gender: 'MALE',
        bloodType: 'O+',
        allergies: 'Dị ứng Penicillin (phát ban da)',
        chronicConditions: 'Tăng huyết áp độ 1',
      },
    },
  ];
}

const MOCK_HISTORY_RECORDS: DoctorMedicalRecord[] = [
  {
    id: 501,
    appointmentId: 4003,
    appointmentCode: 'APT-20261210-0009',
    patientId: 1,
    doctorId: 1,
    doctorName: 'BS.CKII Nguyễn Văn An',
    specialtyName: 'Nội Tổng quát',
    visitDate: '2026-12-10',
    chiefComplaint: 'Đau đầu nhẹ buổi sáng, đo HA tại nhà 145/90 mmHg',
    vitalSigns: 'HA: 142/88 mmHg | Mạch: 78 lần/phút | Nhiệt độ: 36.6°C | SpO2: 98%',
    diagnosis: 'Tăng huyết áp vô căn độ 1',
    icd10Code: 'I10',
    labResults: 'Điện tâm đồ nhịp xoang đều; đường huyết đói 5.4 mmol/L',
    doctorNotes: 'Theo dõi HA sáng/tối, giảm muối dưới 5g/ngày',
    addendumNotes: null,
    followUpDate: '2027-01-10',
    isLockedAfter24h: true,
    createdAt: '2026-12-10T09:20:00+07:00',
    updatedAt: '2026-12-10T09:20:00+07:00',
    prescriptions: [
      {
        id: 701,
        medicineName: 'Amlodipine 5mg',
        dosage: '1 viên (5mg)',
        frequency: '1 lần/ngày (buổi sáng)',
        durationDays: 30,
        instructions: 'Uống sau ăn sáng',
      },
    ],
  },
];

const MOCK_AI_SUMMARY_CACHE: MedicalRecordSummaryResponse = {
  summaryId: 'sum-cache-001',
  generatedAt: '2026-12-15T07:55:00+07:00',
  fromCache: true,
  sourceRecordCount: 1,
  patientOverview:
    'Bệnh nhân nam 38 tuổi, nhóm máu O+, đang theo dõi tăng huyết áp độ 1, có tiền sử dị ứng kháng sinh nhóm Penicillin.',
  allergies: ['Dị ứng Penicillin (phát ban da)', 'Dị ứng hải sản vỏ cứng'],
  chronicConditions: ['Tăng huyết áp độ 1 (I10)'],
  recentMedications: [
    {
      medicineName: 'Amlodipine 5mg',
      dosage: '1 viên (5mg) - 1 lần/ngày (buổi sáng)',
      prescribedDate: '2026-12-10',
    },
  ],
  recentDiagnoses: [
    {
      visitDate: '2026-12-10',
      specialty: 'Nội Tổng quát',
      diagnosis: 'Tăng huyết áp vô căn độ 1 (I10)',
    },
  ],
  clinicalNotes: [
    'Cần tránh kê kháng sinh nhóm Beta-lactam / Penicillin do tiền sử phát ban.',
    'Huyết áp lần khám gần nhất 142/88 mmHg, đang duy trì Amlodipine 5mg.',
  ],
  disclaimer:
    'Bản tóm tắt được AI tổng hợp tự động từ lịch sử khám nhằm hỗ trợ tham khảo nhanh. Bác sĩ cần đối chiếu trực tiếp với hồ sơ bệnh án gốc trước khi ra quyết định lâm sàng.',
};

const MOCK_LEAVES: DoctorLeaveItem[] = [];

function seedDoctorSession() {
  saveSessionFromAuthResponse({
    accessToken: 'dr-access-token',
    refreshToken: 'dr-refresh-token',
    tokenType: 'Bearer',
    expiresIn: 1800,
    user: {
      id: 3,
      fullName: 'BS.CKII Nguyễn Văn An',
      email: 'bs.nguyenvanan@clinic.local',
      role: 'DOCTOR',
    },
  });
}

function renderApp(initialEntry: string) {
  return render(
    <MemoryRouter initialEntries={[initialEntry]}>
      <AuthProvider>
        <AppRouter />
      </AuthProvider>
    </MemoryRouter>,
  );
}

describe('Task T38 — Màn hình Bác sĩ SCR-08 (Lịch khám ngày & Lịch nghỉ) và SCR-09 (Tóm tắt AI, EMR & Đơn thuốc)', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    window.localStorage.clear();
    seedDoctorSession();

    const appointments = makeDoctorAppointments();
    vi.mocked(doctorApi.getAppointments).mockResolvedValue({
      data: appointments,
      isFallback: false,
    });
    vi.mocked(doctorApi.getAppointmentDetail).mockImplementation(async (id: number) => {
      const found = appointments.find((item) => item.id === id) ?? appointments[0];
      return { data: found, isFallback: false };
    });
    vi.mocked(doctorApi.getMedicalRecordByAppointment).mockImplementation(async (id: number) => {
      if (id === 4003) {
        return { data: MOCK_HISTORY_RECORDS[0], isFallback: false };
      }
      return { data: null, isFallback: false };
    });
    vi.mocked(doctorApi.getPatientMedicalHistory).mockResolvedValue({
      data: MOCK_HISTORY_RECORDS,
      isFallback: false,
    });
    vi.mocked(doctorApi.getMyLeaves).mockResolvedValue({
      data: MOCK_LEAVES,
      isFallback: false,
    });
    vi.mocked(aiApi.summarizeMedicalRecord).mockResolvedValue({
      data: MOCK_AI_SUMMARY_CACHE,
      isFallback: false,
    });
    vi.mocked(notificationApi.getNotifications).mockResolvedValue({
      data: MOCK_NOTIFICATIONS,
      isFallback: false,
    });
  });

  it('SCR-08 hiển thị danh sách ca khám làm nổi bật CHECKED_IN + STT + cảnh báo dị ứng, đăng ký lịch nghỉ (FR-SCH-02) và chuyển sang SCR-09 khi nhấn Vào khám', async () => {
    const user = userEvent.setup({ delay: null });

    vi.mocked(doctorApi.requestLeave).mockResolvedValueOnce({
      data: {
        id: 901,
        leaveType: 'PLANNED',
        startDateTime: '2026-12-20T08:00:00+07:00',
        endDateTime: '2026-12-20T17:00:00+07:00',
        reason: 'Tham dự hội thảo Tim mạch - Nội khoa toàn quốc',
        status: 'PENDING',
        affectedAppointmentCount: 0,
        createdAt: '2026-12-15T08:10:00+07:00',
      },
      isFallback: false,
    });

    renderApp('/doctor/schedule');

    const rowCheckedIn = await screen.findByTestId('dr-appointment-row-4001');
    expect(within(rowCheckedIn).getByText(/STT #1/i)).toBeInTheDocument();
    expect(within(rowCheckedIn).getByText('Đã check-in')).toBeInTheDocument();
    expect(within(rowCheckedIn).getByText(/Có tiền sử dị ứng/i)).toBeInTheDocument();

    // Lọc nhanh theo tên bệnh nhân Trần Ngọc Linh
    const searchInput = screen.getByPlaceholderText(/Tìm mã hẹn APT-.*, tên BN, mã PAT-.* hoặc SĐT/i);
    await user.type(searchInput, 'Trần Ngọc Linh');
    expect(screen.queryByTestId('dr-appointment-row-4001')).not.toBeInTheDocument();
    expect(screen.getByTestId('dr-appointment-row-4002')).toBeInTheDocument();

    await user.clear(searchInput);
    expect(await screen.findByTestId('dr-appointment-row-4001')).toBeInTheDocument();

    // Mở modal Đăng ký lịch nghỉ (FR-SCH-02)
    await user.click(screen.getByRole('button', { name: /Đăng ký lịch nghỉ/i }));
    const leaveDialog = await screen.findByRole('dialog', { name: /Đăng ký lịch nghỉ Bác sĩ/i });

    // Thử submit lý do quá ngắn -> báo lỗi inline
    const startInput = within(leaveDialog).getByLabelText(/Thời gian bắt đầu nghỉ/i);
    const endInput = within(leaveDialog).getByLabelText(/Thời gian kết thúc nghỉ/i);
    const reasonInput = within(leaveDialog).getByLabelText(/Lý do xin nghỉ/i);

    const futureLeaveDay = getClinicDateISO(5);

    await user.clear(startInput);
    await user.type(startInput, `${futureLeaveDay}T08:00`);
    await user.clear(endInput);
    await user.type(endInput, `${futureLeaveDay}T17:00`);
    await user.type(reasonInput, 'Bận');
    await user.click(within(leaveDialog).getByRole('button', { name: /Gửi đăng ký nghỉ/i }));

    expect(await within(leaveDialog).findByText(/5 đến 500 ký tự/i)).toBeInTheDocument();
    expect(doctorApi.requestLeave).not.toHaveBeenCalled();

    await user.clear(reasonInput);
    await user.type(reasonInput, 'Tham dự hội thảo Tim mạch - Nội khoa toàn quốc');
    await user.click(within(leaveDialog).getByRole('button', { name: /Gửi đăng ký nghỉ/i }));

    await waitFor(() => {
      expect(doctorApi.requestLeave).toHaveBeenCalledWith({
        leaveType: 'PLANNED',
        startDateTime: `${futureLeaveDay}T08:00`,
        endDateTime: `${futureLeaveDay}T17:00`,
        reason: 'Tham dự hội thảo Tim mạch - Nội khoa toàn quốc',
      });
    });

    // Nhấn "Vào khám" trên ca CHECKED_IN 4001 -> chuyển sang SCR-09
    await user.click(
      within(screen.getByTestId('dr-appointment-row-4001')).getByRole('button', {
        name: /Vào khám/i,
      }),
    );

    expect(
      await screen.findByRole('heading', { name: /Khám lâm sàng & Hồ sơ Bệnh án điện tử/i }),
    ).toBeInTheDocument();
    expect(screen.getByText('APT-20261215-0001')).toBeInTheDocument();
  });

  it('SCR-09 hiển thị Thẻ Tóm tắt AI nổi bật cảnh báo Dị ứng đỏ + disclaimer cố định, hỗ trợ Tạo lại tóm tắt (forceRefresh) và fallback mở Hồ sơ gốc khi AI lỗi (FR-AI2-01, TC-20)', async () => {
    const user = userEvent.setup({ delay: null });

    const refreshedSummary: MedicalRecordSummaryResponse = {
      ...MOCK_AI_SUMMARY_CACHE,
      summaryId: 'sum-fresh-002',
      fromCache: false,
      clinicalNotes: ['Đã cập nhật tóm tắt mới nhất từ LLM theo yêu cầu bác sĩ.'],
    };

    const aiTimeoutError = new axios.AxiosError(
      'Service Unavailable',
      'ERR_BAD_RESPONSE',
      undefined,
      undefined,
      {
        status: 503,
        statusText: 'Service Unavailable',
        headers: {},
        config: { headers: new axios.AxiosHeaders() },
        data: {
          timestamp: '2026-12-15T08:05:00+07:00',
          status: 503,
          errorCode: 'AI_SERVICE_UNAVAILABLE',
          message: 'Dịch vụ AI tạm thời quá tải hoặc quá thời gian phản hồi (20s).',
          path: '/api/v1/ai/appointments/4001/record-summary',
          fieldErrors: [],
        },
      },
    );

    vi.mocked(aiApi.summarizeMedicalRecord)
      .mockResolvedValueOnce({ data: MOCK_AI_SUMMARY_CACHE, isFallback: false })
      .mockResolvedValueOnce({ data: refreshedSummary, isFallback: false })
      .mockRejectedValueOnce(aiTimeoutError);

    renderApp('/doctor/emr/4001');

    // Tự động nạp bản tóm tắt AI (cache) ở cột trái
    const allergyAlert = await screen.findByTestId('ai-allergy-alert-box');
    expect(within(allergyAlert).getByText(/Dị ứng Penicillin \(phát ban da\)/i)).toBeInTheDocument();
    expect(screen.getAllByText(/Amlodipine 5mg/i).length).toBeGreaterThan(0);
    expect(screen.getByText(/Từ bộ nhớ đệm \(Cache\)/i)).toBeInTheDocument();

    // Khung disclaimer tham khảo bắt buộc không có nút đóng/ẩn
    const disclaimerBox = screen.getByTestId('ai2-mandatory-disclaimer');
    expect(disclaimerBox).toHaveTextContent(/đối chiếu trực tiếp với hồ sơ bệnh án gốc/i);
    expect(within(disclaimerBox).queryByRole('button')).not.toBeInTheDocument();

    // Nhấn "Tạo lại tóm tắt" -> gọi API với forceRefresh = true
    await user.click(screen.getByRole('button', { name: /Tạo lại tóm tắt/i }));
    await waitFor(() => {
      expect(aiApi.summarizeMedicalRecord).toHaveBeenCalledWith(4001, true);
    });
    expect(
      await screen.findByText(/Đã cập nhật tóm tắt mới nhất từ LLM theo yêu cầu bác sĩ/i),
    ).toBeInTheDocument();

    // Lần bấm Tạo lại tiếp theo gặp lỗi 503/timeout -> không crash trắng trang, hiển thị fallback & mở đối chiếu Lịch sử bệnh án gốc
    await user.click(screen.getByRole('button', { name: /Tạo lại tóm tắt/i }));
    expect(
      await screen.findByText(/Không thể tạo tóm tắt AI lúc này/i),
    ).toBeInTheDocument();
    expect(await screen.findByText(/APT-20261210-0009/i)).toBeInTheDocument();
    expect(screen.getByText(/Tăng huyết áp vô căn độ 1/i)).toBeInTheDocument();
  });

  it('SCR-09 kiểm tra validation EMR & Đơn thuốc, cảnh báo kê thuốc trùng dị ứng, Lưu bệnh án + 2 thuốc, Hoàn thành buổi khám và In đơn thuốc (FR-EMR-01, FR-APT-03, TC-11, TC-13)', async () => {
    const user = userEvent.setup({ delay: null });
    const appointments = makeDoctorAppointments();

    const savedRecord: DoctorMedicalRecord = {
      id: 610,
      appointmentId: 4001,
      appointmentCode: 'APT-20261215-0001',
      patientId: 1,
      doctorId: 1,
      doctorName: 'BS.CKII Nguyễn Văn An',
      specialtyName: 'Nội Tổng quát',
      visitDate: '2026-12-15',
      chiefComplaint: 'Đau đầu buổi sáng, hồi hộp nhẹ, cần tái khám huyết áp',
      vitalSigns: 'HA: 138/86 mmHg | Mạch: 76 lần/phút | Nhiệt độ: 36.7°C',
      diagnosis: 'Tăng huyết áp độ 1 đáp ứng điều trị',
      icd10Code: 'I10',
      labResults: 'Điện tâm đồ bình thường, Creatinin máu 82 umol/L',
      doctorNotes: 'Duy trì thuốc huyết áp đều đặn mỗi sáng, hạn chế ăn mặn.',
      addendumNotes: null,
      followUpDate: '2027-01-15',
      isLockedAfter24h: false,
      createdAt: '2026-12-15T08:15:00+07:00',
      updatedAt: '2026-12-15T08:15:00+07:00',
      prescriptions: [
        {
          id: 801,
          medicineName: 'Amlodipine 5mg',
          dosage: '1 viên (5mg)',
          frequency: '1 lần/ngày (sáng)',
          durationDays: 30,
          instructions: 'Uống sau ăn sáng',
        },
        {
          id: 802,
          medicineName: 'Magne-B6',
          dosage: '1 viên',
          frequency: '2 lần/ngày',
          durationDays: 14,
          instructions: 'Uống sau ăn trưa và tối',
        },
      ],
    };

    vi.mocked(doctorApi.saveMedicalRecord).mockResolvedValueOnce({
      data: savedRecord,
      isFallback: false,
    });

    vi.mocked(doctorApi.completeAppointment).mockResolvedValueOnce({
      data: {
        ...appointments[0],
        status: 'COMPLETED',
        completedAt: '2026-12-15T08:20:00+07:00',
        hasMedicalRecord: true,
      },
      isFallback: false,
    });

    renderApp('/doctor/emr/4001');

    await screen.findByRole('heading', { name: /Khám lâm sàng & Hồ sơ Bệnh án điện tử/i });

    // Thử Lưu khi chưa nhập Chẩn đoán -> báo lỗi validation inline
    await user.click(screen.getByRole('button', { name: /^Lưu hồ sơ bệnh án$/i }));
    expect(await screen.findByText(/Chẩn đoán phải có từ 3 đến 1000 ký tự/i)).toBeInTheDocument();
    expect(doctorApi.saveMedicalRecord).not.toHaveBeenCalled();

    // Điền sinh hiệu, chẩn đoán, ICD-10, cận lâm sàng, lời dặn, ngày tái khám
    await user.type(screen.getByLabelText(/Huyết áp \(mmHg\)/i), '138/86');
    await user.type(screen.getByLabelText(/Nhịp tim \(lần\/phút\)/i), '76');
    await user.type(screen.getByLabelText(/Nhiệt độ \(°C\)/i), '36.7');
    await user.type(
      screen.getByLabelText(/Chẩn đoán xác định/i),
      'Tăng huyết áp độ 1 đáp ứng điều trị',
    );
    await user.type(screen.getByLabelText(/Mã ICD-10/i), 'I10');
    await user.type(
      screen.getByLabelText(/Kết quả xét nghiệm \/ Cận lâm sàng/i),
      'Điện tâm đồ bình thường, Creatinin máu 82 umol/L',
    );

    // Thêm dòng thuốc 1 -> thử gõ Penicillin để kiểm tra cảnh báo dị ứng thuốc trên UI
    await user.click(screen.getByRole('button', { name: /Thêm dòng thuốc/i }));
    const medName0 = screen.getByLabelText(/Tên thuốc dòng 1/i);
    await user.type(medName0, 'Penicillin V 500mg');
    expect(
      await screen.findByText(/Cảnh báo: Tên thuốc có thể trùng với tiền sử dị ứng/i),
    ).toBeInTheDocument();

    // Đổi sang thuốc an toàn Amlodipine 5mg
    await user.clear(medName0);
    await user.type(medName0, 'Amlodipine 5mg');
    await user.type(screen.getByLabelText(/Liều lượng dòng 1/i), '1 viên (5mg)');
    await user.type(screen.getByLabelText(/Tần suất dòng 1/i), '1 lần/ngày (sáng)');
    const duration0 = screen.getByLabelText(/Số ngày dòng 1/i);
    await user.clear(duration0);
    await user.type(duration0, '30');
    await user.type(screen.getByLabelText(/Hướng dẫn dòng 1/i), 'Uống sau ăn sáng');

    // Thêm dòng thuốc 2
    await user.click(screen.getByRole('button', { name: /Thêm dòng thuốc/i }));
    await user.type(screen.getByLabelText(/Tên thuốc dòng 2/i), 'Magne-B6');
    await user.type(screen.getByLabelText(/Liều lượng dòng 2/i), '1 viên');
    await user.type(screen.getByLabelText(/Tần suất dòng 2/i), '2 lần/ngày');
    const duration1 = screen.getByLabelText(/Số ngày dòng 2/i);
    await user.clear(duration1);
    await user.type(duration1, '14');
    await user.type(screen.getByLabelText(/Hướng dẫn dòng 2/i), 'Uống sau ăn trưa và tối');

    await user.type(
      screen.getByLabelText(/Lời dặn bác sĩ \/ Ghi chú điều trị/i),
      'Duy trì thuốc huyết áp đều đặn mỗi sáng, hạn chế ăn mặn.',
    );
    await user.type(screen.getByLabelText(/Ngày hẹn tái khám/i), '2027-01-15');

    // Lưu hồ sơ bệnh án
    await user.click(screen.getByRole('button', { name: /^Lưu hồ sơ bệnh án$/i }));

    await waitFor(() => {
      expect(doctorApi.saveMedicalRecord).toHaveBeenCalledTimes(1);
    });
    expect(vi.mocked(doctorApi.saveMedicalRecord).mock.calls[0][0]).toBe(4001);
    expect(vi.mocked(doctorApi.saveMedicalRecord).mock.calls[0][1].prescriptions).toHaveLength(2);

    expect(await screen.findByText(/Đã lưu hồ sơ bệnh án và đơn thuốc/i)).toBeInTheDocument();

    // Hoàn thành buổi khám (CHECKED_IN -> COMPLETED)
    await user.click(screen.getByRole('button', { name: /Hoàn thành buổi khám/i }));
    await waitFor(() => {
      expect(doctorApi.completeAppointment).toHaveBeenCalledWith(4001);
    });
    expect(await screen.findByText(/Buổi khám đã chuyển sang trạng thái Hoàn thành/i)).toBeInTheDocument();

    // Mở bản Xem & In đơn thuốc (@media print)
    await user.click(screen.getByRole('button', { name: /Xem & In Đơn thuốc/i }));
    const printDialog = await screen.findByRole('dialog', {
      name: /Phiếu khám bệnh & Đơn thuốc/i,
    });
    expect(within(printDialog).getByText(/Tăng huyết áp độ 1 đáp ứng điều trị/i)).toBeInTheDocument();
    expect(within(printDialog).getByText(/Magne-B6/i)).toBeInTheDocument();
  });

  it('SCR-09 khóa chỉnh sửa trực tiếp bệnh án sau 24 giờ kể từ lúc COMPLETED và chỉ cho phép thêm Ghi chú bổ sung Addendum (BR-17, TC-14)', async () => {
    const user = userEvent.setup({ delay: null });

    vi.mocked(doctorApi.appendAddendum).mockResolvedValueOnce({
      data: {
        ...MOCK_HISTORY_RECORDS[0],
        addendumNotes:
          '[15/12/2026 09:00] Bổ sung kết quả xét nghiệm HbA1c 5.6% trong giới hạn bình thường.',
      },
      isFallback: false,
    });

    renderApp('/doctor/emr/4003');

    expect(
      await screen.findByText(/Hồ sơ bệnh án đã khóa chỉnh sửa trực tiếp sau 24 giờ/i),
    ).toBeInTheDocument();

    // Ô Chẩn đoán bị khóa (disabled)
    const diagnosisInput = screen.getByLabelText(/Chẩn đoán xác định/i);
    expect(diagnosisInput).toBeDisabled();
    expect(screen.queryByRole('button', { name: /Thêm dòng thuốc/i })).not.toBeInTheDocument();

    // Cho phép nhập và lưu Ghi chú bổ sung (Addendum)
    const addendumInput = screen.getByLabelText(/Ghi chú bổ sung \(Addendum\)/i);
    await user.type(
      addendumInput,
      'Bổ sung kết quả xét nghiệm HbA1c 5.6% trong giới hạn bình thường.',
    );
    await user.click(screen.getByRole('button', { name: /Lưu ghi chú bổ sung/i }));

    await waitFor(() => {
      expect(doctorApi.appendAddendum).toHaveBeenCalledWith(4003, {
        addendumNotes: 'Bổ sung kết quả xét nghiệm HbA1c 5.6% trong giới hạn bình thường.',
      });
    });

    expect(await screen.findByText(/HbA1c 5.6%/i)).toBeInTheDocument();
  });
});
