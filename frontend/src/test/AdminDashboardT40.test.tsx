import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { notificationApi } from '../api/notificationApi';
import { reportApi } from '../api/reportApi';
import { AuthProvider } from '../context/AuthContext';
import {
  computeReportOverview,
  exportFallbackReportCsv,
  resetFallbackReportStore,
  type FallbackReportAppointmentRecord,
} from '../data/fallbackReportData';
import { AppRouter } from '../routes/AppRouter';
import type { NotificationListResponse } from '../types/patient';
import type {
  AiAuditLogItem,
  ReportOverviewResponse,
  SystemAuditLogItem,
} from '../types/report';
import { UTF8_BOM } from '../utils/csvExport';
import { saveSessionFromAuthResponse } from '../utils/storage';

vi.mock('../api/reportApi', () => ({
  reportApi: {
    getFilterOptions: vi.fn(),
    getOverview: vi.fn(),
    exportCsv: vi.fn(),
    getAiAuditLogs: vi.fn(),
    getSystemAuditLogs: vi.fn(),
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

const MOCK_OVERVIEW_TC16: ReportOverviewResponse = {
  fromDate: '2026-12-01',
  toDate: '2026-12-31',
  kpi: {
    totalAppointments: 15,
    completedCount: 10,
    cancelledCount: 3,
    noShowCount: 2,
    pendingCount: 0,
    confirmedCount: 0,
    checkedInCount: 0,
    completionRate: 66.67,
    cancellationRate: 20,
    noShowRate: 13.33,
    newPatientsCount: 9,
  },
  byDate: [
    { date: '2026-12-10', total: 8, completed: 5, cancelled: 2, noShow: 1 },
    { date: '2026-12-15', total: 7, completed: 5, cancelled: 1, noShow: 1 },
  ],
  bySpecialty: [
    {
      specialtyId: 1,
      specialtyCode: 'INTERNAL_MEDICINE',
      specialtyName: 'Nội tổng quát',
      total: 9,
      completed: 6,
      cancelled: 2,
      noShow: 1,
    },
    {
      specialtyId: 2,
      specialtyCode: 'CARDIOLOGY',
      specialtyName: 'Tim mạch',
      total: 6,
      completed: 4,
      cancelled: 1,
      noShow: 1,
    },
  ],
  byDoctor: [
    {
      doctorId: 101,
      doctorName: 'BS.CKII Nguyễn Văn An',
      specialtyId: 1,
      specialtyName: 'Nội tổng quát',
      total: 9,
      completed: 6,
      cancelled: 2,
      noShow: 1,
      completionRate: 66.67,
    },
    {
      doctorId: 102,
      doctorName: 'ThS.BS Trần Minh Quân',
      specialtyId: 2,
      specialtyName: 'Tim mạch',
      total: 6,
      completed: 4,
      cancelled: 1,
      noShow: 1,
      completionRate: 66.67,
    },
  ],
  aiMetrics: {
    totalCalls: 5,
    ai1Calls: 3,
    ai2Calls: 2,
    jsonSuccessRate: 60,
    fallbackCount: 1,
    failedCount: 1,
    emergencyTriggeredCount: 1,
    avgLatencyMs: 4312,
  },
};

const MOCK_AI_LOGS: AiAuditLogItem[] = [
  {
    id: 'ai-log-1001',
    featureType: 'SPECIALTY_SUGGESTION',
    userId: 101,
    userName: 'Nguyễn Minh Khang (BN)',
    appointmentId: 9014,
    modelName: 'gpt-4o-mini',
    inputHash: 'hash-1001',
    sanitizedInputPreview: 'Tôi là [REDACTED_NAME], SĐT [REDACTED_PHONE], đau thượng vị 3 ngày.',
    outputJson: '{"suggestedSpecialties":[{"specialtyCode":"GASTROENTEROLOGY"}]}',
    status: 'SUCCESS',
    retryCount: 0,
    isEmergencyTriggered: false,
    promptTokens: 400,
    completionTokens: 150,
    latencyMs: 1100,
    createdAt: '2026-12-20T08:10:00+07:00',
  },
  {
    id: 'ai-log-1002',
    featureType: 'SPECIALTY_SUGGESTION',
    userId: 109,
    userName: 'Ngô Thị Phương Thảo (BN)',
    appointmentId: null,
    modelName: 'gpt-4o-mini',
    inputHash: 'hash-1002',
    sanitizedInputPreview: 'Đau thắt ngực trái dữ dội lan lên vai kèm khó thở.',
    outputJson: '{"isEmergency":true,"emergencyAdvice":"Gọi cấp cứu 115 ngay"}',
    status: 'SUCCESS',
    retryCount: 0,
    isEmergencyTriggered: true,
    promptTokens: 390,
    completionTokens: 180,
    latencyMs: 920,
    createdAt: '2026-12-20T07:55:00+07:00',
  },
];

const MOCK_SYSTEM_LOGS: SystemAuditLogItem[] = [
  {
    id: 5001,
    actorUserId: 99,
    actorName: 'Quản trị viên Hệ thống',
    action: 'EXPORT_REPORT_CSV',
    targetEntity: 'REPORT',
    targetId: 'APPOINTMENTS',
    ipAddress: '127.0.0.1',
    details: 'Xuất báo cáo danh sách lịch khám tuân thủ BR-25.',
    createdAt: '2026-12-20T08:20:00+07:00',
  },
];

function seedAdminSession() {
  saveSessionFromAuthResponse({
    accessToken: 'token-admin',
    refreshToken: 'refresh-admin',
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

function renderDashboard() {
  return render(
    <MemoryRouter initialEntries={['/admin/dashboard']}>
      <AuthProvider>
        <AppRouter />
      </AuthProvider>
    </MemoryRouter>,
  );
}

describe('Task T40 — Dashboard Báo cáo thống kê & AI Audit Log (SCR-11)', () => {
  beforeEach(() => {
    window.localStorage.clear();
    vi.clearAllMocks();
    resetFallbackReportStore();

    vi.mocked(notificationApi.getNotifications).mockResolvedValue({
      data: MOCK_NOTIFICATIONS,
      isFallback: false,
    });
    vi.mocked(reportApi.getFilterOptions).mockResolvedValue({
      data: {
        specialties: [
          { id: 1, label: 'Nội tổng quát' },
          { id: 2, label: 'Tim mạch' },
        ],
        doctors: [
          { id: 101, label: 'BS.CKII Nguyễn Văn An', specialtyId: 1 },
          { id: 102, label: 'ThS.BS Trần Minh Quân', specialtyId: 2 },
        ],
      },
      isFallback: false,
    });
    vi.mocked(reportApi.getOverview).mockResolvedValue({
      data: MOCK_OVERVIEW_TC16,
      isFallback: false,
    });
    vi.mocked(reportApi.getAiAuditLogs).mockResolvedValue({
      data: MOCK_AI_LOGS,
      isFallback: false,
    });
    vi.mocked(reportApi.getSystemAuditLogs).mockResolvedValue({
      data: MOCK_SYSTEM_LOGS,
      isFallback: false,
    });

    // Mock URL.createObjectURL / revokeObjectURL & anchor.click trong môi trường jsdom
    Object.defineProperty(URL, 'createObjectURL', {
      writable: true,
      value: vi.fn(() => 'blob:mock-csv-url'),
    });
    Object.defineProperty(URL, 'revokeObjectURL', {
      writable: true,
      value: vi.fn(),
    });
    vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(() => {});
  });

  it('hiển thị đúng các chỉ số KPI khớp TC-16 / FR-RPT-01 AC-1, bảng bác sĩ và thống kê AI', async () => {
    seedAdminSession();
    renderDashboard();

    expect(
      await screen.findByRole('heading', { name: /Dashboard thống kê & Audit AI/i }),
    ).toBeInTheDocument();

    expect(await screen.findByTestId('kpi-total-appointments')).toHaveTextContent('15');
    expect(screen.getByTestId('kpi-completion-rate')).toHaveTextContent('66.67%');
    expect(screen.getByTestId('kpi-cancellation-rate')).toHaveTextContent('20.00%');
    expect(screen.getByTestId('kpi-noshow-rate')).toHaveTextContent('13.33%');

    const doctorTable = screen.getByRole('table');
    expect(within(doctorTable).getByText('BS.CKII Nguyễn Văn An')).toBeInTheDocument();
    expect(within(doctorTable).getByText('ThS.BS Trần Minh Quân')).toBeInTheDocument();

    expect(screen.getByTestId('ai-total-calls')).toHaveTextContent('5');
    expect(screen.getByTestId('ai-emergency-count')).toHaveTextContent('1');
  });

  it('chặn khoảng ngày không hợp lệ (fromDate > toDate và > 365 ngày theo FR-RPT-01 E1)', async () => {
    seedAdminSession();
    const user = userEvent.setup();
    renderDashboard();

    await screen.findByTestId('kpi-total-appointments');

    const fromInput = screen.getByLabelText(/Từ ngày/i);
    const toInput = screen.getByLabelText(/Đến ngày/i);

    await user.clear(fromInput);
    await user.type(fromInput, '2026-12-20');
    await user.clear(toInput);
    await user.type(toInput, '2026-12-10');
    await user.click(screen.getByRole('button', { name: /Áp dụng bộ lọc/i }));

    expect(
      await screen.findByText(/Ngày kết thúc phải lớn hơn hoặc bằng ngày bắt đầu/i),
    ).toBeInTheDocument();

    await user.clear(fromInput);
    await user.type(fromInput, '2025-01-01');
    await user.clear(toInput);
    await user.type(toInput, '2026-12-20');
    await user.click(screen.getByRole('button', { name: /Áp dụng bộ lọc/i }));

    expect(await screen.findByText(/Khoảng thời gian báo cáo tối đa là 365 ngày/i)).toBeInTheDocument();
  });

  it('hiển thị trạng thái rỗng khi không có lịch hẹn trong khoảng lọc (FR-RPT-01 A1)', async () => {
    vi.mocked(reportApi.getOverview).mockResolvedValueOnce({
      data: {
        ...MOCK_OVERVIEW_TC16,
        kpi: {
          totalAppointments: 0,
          completedCount: 0,
          cancelledCount: 0,
          noShowCount: 0,
          pendingCount: 0,
          confirmedCount: 0,
          checkedInCount: 0,
          completionRate: 0,
          cancellationRate: 0,
          noShowRate: 0,
          newPatientsCount: 0,
        },
        byDate: [],
        bySpecialty: [],
        byDoctor: [],
      },
      isFallback: false,
    });

    seedAdminSession();
    renderDashboard();

    expect(
      await screen.findByText(/Không có lịch hẹn nào trong khoảng thời gian đã chọn/i),
    ).toBeInTheDocument();
    expect(screen.getByTestId('kpi-total-appointments')).toHaveTextContent('0');
  });

  it('xuất báo cáo CSV an toàn (FR-RPT-02, BR-25) và hiển thị xác nhận số dòng', async () => {
    vi.mocked(reportApi.exportCsv).mockResolvedValueOnce({
      data: {
        fileName: 'bao-cao-lich-kham_2026-12-01_2026-12-31.csv',
        content: `${UTF8_BOM}Mã lịch hẹn,Tên bệnh nhân\r\nCABS-01,"'=1+1"`,
        rowCount: 15,
        reportType: 'APPOINTMENTS',
      },
      isFallback: false,
    });

    seedAdminSession();
    const user = userEvent.setup();
    renderDashboard();

    await screen.findByTestId('kpi-total-appointments');

    await user.click(screen.getByRole('button', { name: /Xuất CSV/i }));

    await waitFor(() => {
      expect(reportApi.exportCsv).toHaveBeenCalledWith(
        expect.objectContaining({ fromDate: expect.any(String), toDate: expect.any(String) }),
        'APPOINTMENTS',
      );
    });

    expect(
      await screen.findByText(/Đã xuất tệp bao-cao-lich-kham_2026-12-01_2026-12-31\.csv \(15 dòng/i),
    ).toBeInTheDocument();
  });

  it('tra cứu AI Audit Logs, lọc Red-flag khẩn cấp, xem JSON chi tiết và chuyển sang System Audit Logs', async () => {
    seedAdminSession();
    const user = userEvent.setup();
    renderDashboard();

    await screen.findByTestId('kpi-total-appointments');

    await user.click(screen.getByRole('tab', { name: /Nhật ký Audit AI & Hệ thống/i }));

    expect(await screen.findByText(/\[REDACTED_PHONE\]/i)).toBeInTheDocument();
    expect(screen.getByText(/Red-flag 115/i)).toBeInTheDocument();

    // Lọc chỉ xem ca khẩn cấp Red-flag
    vi.mocked(reportApi.getAiAuditLogs).mockResolvedValueOnce({
      data: [MOCK_AI_LOGS[1]],
      isFallback: false,
    });
    await user.click(screen.getByLabelText(/Chỉ ca khẩn cấp \(Red-flag\)/i));

    await waitFor(() => {
      expect(reportApi.getAiAuditLogs).toHaveBeenLastCalledWith(
        expect.objectContaining({ emergencyOnly: true }),
      );
    });

    // Mở modal xem Structured Output JSON
    const viewButtons = screen.getAllByRole('button', { name: /Xem JSON/i });
    await user.click(viewButtons[0]);

    const dialog = await screen.findByRole('dialog');
    expect(within(dialog).getByText(/Chi tiết AI Audit Log — ai-log-1002/i)).toBeInTheDocument();
    expect(within(dialog).getByText(/Gọi cấp cứu 115 ngay/i)).toBeInTheDocument();
    await user.click(within(dialog).getByRole('button', { name: /^Đóng$/i }));

    // Chuyển sang System Audit Logs
    await user.click(screen.getByRole('tab', { name: /System Audit Logs/i }));
    expect(await screen.findByText(/EXPORT_REPORT_CSV/i)).toBeInTheDocument();
  });

  it('Fallback Domain Engine tính chính xác KPI TC-16 (15 lịch) và xuất CSV chống injection (=1+1)', () => {
    const records: FallbackReportAppointmentRecord[] = [];
    for (let i = 1; i <= 15; i += 1) {
      const status = i <= 10 ? 'COMPLETED' : i <= 13 ? 'CANCELLED' : 'NO_SHOW';
      records.push({
        id: i,
        appointmentCode: `CABS-TC16-${i}`,
        appointmentDate: '2026-12-15',
        timeSlotLabel: '08:00 - 08:30',
        patientId: i,
        patientCode: `BN-${i}`,
        patientName: i === 1 ? '=1+1' : `Bệnh nhân ${i}`,
        isNewPatient: i <= 5,
        specialtyId: 1,
        specialtyCode: 'INTERNAL_MEDICINE',
        specialtyName: 'Nội tổng quát',
        doctorId: 101,
        doctorName: 'BS.CKII Nguyễn Văn An',
        status,
        createdAt: '2026-12-15T07:00:00+07:00',
      });
    }

    resetFallbackReportStore(records);

    const overview = computeReportOverview(records, [], {
      fromDate: '2026-12-01',
      toDate: '2026-12-31',
    });
    expect(overview.kpi.totalAppointments).toBe(15);
    expect(overview.kpi.completionRate).toBe(66.67);
    expect(overview.kpi.cancellationRate).toBe(20);
    expect(overview.kpi.noShowRate).toBe(13.33);

    const csv = exportFallbackReportCsv(
      { fromDate: '2026-12-01', toDate: '2026-12-31' },
      'APPOINTMENTS',
    );
    expect(csv.rowCount).toBe(15);
    expect(csv.content.startsWith(UTF8_BOM)).toBe(true);
    expect(csv.content).toContain(`"'=1+1"`);
    expect(csv.content.toLowerCase()).not.toContain('diagnosis');
    expect(csv.content.toLowerCase()).not.toContain('chẩn đoán');
    expect(csv.content.toLowerCase()).not.toContain('đơn thuốc');
  });
});
