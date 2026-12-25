import {
  Activity,
  AlertCircle,
  AlertTriangle,
  BarChart3,
  Bot,
  CalendarDays,
  CheckCircle2,
  Clock,
  Code2,
  Download,
  FileSpreadsheet,
  Filter,
  RefreshCw,
  Search,
  ShieldAlert,
  ShieldCheck,
  Sparkles,
  Users,
  X,
} from 'lucide-react';
import { useCallback, useEffect, useMemo, useState } from 'react';
import { reportApi } from '../../api/reportApi';
import { useAuth } from '../../hooks/useAuth';
import {
  AI_AUDIT_FEATURE_LABELS,
  AI_AUDIT_STATUS_LABELS,
  type AiAuditFeatureType,
  type AiAuditLogItem,
  type AiAuditStatus,
  type ReportCsvType,
  type ReportDatePreset,
  type ReportFilter,
  type ReportFilterOptions,
  type ReportOverviewResponse,
  type SystemAuditLogItem,
} from '../../types/report';
import { triggerCsvDownload } from '../../utils/csvExport';
import { formatDateTimeVN, formatDayMonthVN, getClinicDateISO } from '../../utils/dateTime';
import { normalizeApiError } from '../../utils/errorHandler';
import { validateReportFilter } from '../../utils/validation';

type DashboardTab = 'overview' | 'audit';
type AuditSubTab = 'ai' | 'system';

function buildPresetRange(preset: Exclude<ReportDatePreset, 'CUSTOM'>): { fromDate: string; toDate: string } {
  const today = getClinicDateISO(0);
  switch (preset) {
    case 'TODAY':
      return { fromDate: today, toDate: today };
    case 'LAST_7_DAYS':
      return { fromDate: getClinicDateISO(-6), toDate: today };
    case 'THIS_MONTH':
      return { fromDate: `${today.slice(0, 7)}-01`, toDate: today };
    case 'LAST_30_DAYS':
      return { fromDate: getClinicDateISO(-29), toDate: today };
  }
}

function getAiStatusBadgeClass(status: AiAuditStatus): string {
  switch (status) {
    case 'SUCCESS':
      return 'rpt-ai-badge rpt-ai-badge-success';
    case 'FALLBACK':
      return 'rpt-ai-badge rpt-ai-badge-warning';
    default:
      return 'rpt-ai-badge rpt-ai-badge-danger';
  }
}

export function AdminDashboardPage() {
  const { user } = useAuth();
  const isAdmin = user?.role === 'ADMIN';

  const defaultRange = useMemo(() => buildPresetRange('LAST_30_DAYS'), []);

  const [activeTab, setActiveTab] = useState<DashboardTab>('overview');
  const [auditSubTab, setAuditSubTab] = useState<AuditSubTab>('ai');

  // Bộ lọc báo cáo
  const [activePreset, setActivePreset] = useState<ReportDatePreset>('LAST_30_DAYS');
  const [fromDateInput, setFromDateInput] = useState(defaultRange.fromDate);
  const [toDateInput, setToDateInput] = useState(defaultRange.toDate);
  const [specialtyIdInput, setSpecialtyIdInput] = useState<string>('');
  const [doctorIdInput, setDoctorIdInput] = useState<string>('');
  const [filterErrors, setFilterErrors] = useState<Record<string, string>>({});

  const [appliedFilter, setAppliedFilter] = useState<ReportFilter>({
    fromDate: defaultRange.fromDate,
    toDate: defaultRange.toDate,
    specialtyId: null,
    doctorId: null,
  });

  // Danh mục lọc
  const [filterOptions, setFilterOptions] = useState<ReportFilterOptions>({
    specialties: [],
    doctors: [],
  });

  // Dữ liệu Dashboard báo cáo
  const [overview, setOverview] = useState<ReportOverviewResponse | null>(null);
  const [overviewLoading, setOverviewLoading] = useState(true);
  const [overviewError, setOverviewError] = useState<string | null>(null);
  const [overviewFallback, setOverviewFallback] = useState(false);

  // Xuất CSV
  const [csvReportType, setCsvReportType] = useState<ReportCsvType>('APPOINTMENTS');
  const [exportingCsv, setExportingCsv] = useState(false);
  const [exportFeedback, setExportFeedback] = useState<{ type: 'success' | 'error'; message: string } | null>(
    null,
  );

  // AI Audit Logs & System Audit Logs
  const [aiFeatureFilter, setAiFeatureFilter] = useState<AiAuditFeatureType | 'ALL'>('ALL');
  const [aiStatusFilter, setAiStatusFilter] = useState<AiAuditStatus | 'ALL'>('ALL');
  const [aiEmergencyOnly, setAiEmergencyOnly] = useState(false);
  const [aiKeyword, setAiKeyword] = useState('');
  const [debouncedAiKeyword, setDebouncedAiKeyword] = useState('');
  const [aiLogs, setAiLogs] = useState<AiAuditLogItem[]>([]);
  const [aiLogsLoading, setAiLogsLoading] = useState(false);
  const [aiLogsError, setAiLogsError] = useState<string | null>(null);
  const [aiLogsFallback, setAiLogsFallback] = useState(false);
  const [selectedAiLog, setSelectedAiLog] = useState<AiAuditLogItem | null>(null);

  const [systemKeyword, setSystemKeyword] = useState('');
  const [debouncedSystemKeyword, setDebouncedSystemKeyword] = useState('');
  const [systemLogs, setSystemLogs] = useState<SystemAuditLogItem[]>([]);
  const [systemLogsLoading, setSystemLogsLoading] = useState(false);
  const [systemLogsError, setSystemLogsError] = useState<string | null>(null);

  const filteredDoctors = useMemo(() => {
    if (!specialtyIdInput) return filterOptions.doctors;
    const specId = Number(specialtyIdInput);
    return filterOptions.doctors.filter((doc) => !doc.specialtyId || doc.specialtyId === specId);
  }, [filterOptions.doctors, specialtyIdInput]);

  useEffect(() => {
    let active = true;
    reportApi
      .getFilterOptions()
      .then((result) => {
        if (active) {
          setFilterOptions(result.data);
        }
      })
      .catch(() => {
        // Không chặn Dashboard nếu tải danh mục lọc phụ trợ gặp lỗi tạm thời
      });
    return () => {
      active = false;
    };
  }, []);

  useEffect(() => {
    if (aiKeyword === debouncedAiKeyword) return;
    const timer = window.setTimeout(() => {
      setDebouncedAiKeyword(aiKeyword);
    }, 250);
    return () => window.clearTimeout(timer);
  }, [aiKeyword, debouncedAiKeyword]);

  useEffect(() => {
    if (systemKeyword === debouncedSystemKeyword) return;
    const timer = window.setTimeout(() => {
      setDebouncedSystemKeyword(systemKeyword);
    }, 250);
    return () => window.clearTimeout(timer);
  }, [systemKeyword, debouncedSystemKeyword]);

  const loadOverview = useCallback(async (filter: ReportFilter) => {
    setOverviewLoading(true);
    setOverviewError(null);
    try {
      const result = await reportApi.getOverview(filter);
      setOverview(result.data);
      setOverviewFallback(result.isFallback);
    } catch (error) {
      setOverviewError(normalizeApiError(error).message || 'Không thể tải dữ liệu báo cáo thống kê.');
    } finally {
      setOverviewLoading(false);
    }
  }, []);

  useEffect(() => {
    void loadOverview(appliedFilter);
  }, [appliedFilter, loadOverview]);

  const loadAiAuditLogs = useCallback(async () => {
    if (!isAdmin) return;
    setAiLogsLoading(true);
    setAiLogsError(null);
    try {
      const result = await reportApi.getAiAuditLogs({
        featureType: aiFeatureFilter,
        status: aiStatusFilter,
        emergencyOnly: aiEmergencyOnly,
        keyword: debouncedAiKeyword,
      });
      setAiLogs(result.data);
      setAiLogsFallback(result.isFallback);
    } catch (error) {
      setAiLogsError(normalizeApiError(error).message || 'Không thể tải nhật ký kiểm toán AI.');
    } finally {
      setAiLogsLoading(false);
    }
  }, [aiEmergencyOnly, aiFeatureFilter, aiStatusFilter, debouncedAiKeyword, isAdmin]);

  const loadSystemAuditLogs = useCallback(async () => {
    if (!isAdmin) return;
    setSystemLogsLoading(true);
    setSystemLogsError(null);
    try {
      const result = await reportApi.getSystemAuditLogs(debouncedSystemKeyword);
      setSystemLogs(result.data);
    } catch (error) {
      setSystemLogsError(normalizeApiError(error).message || 'Không thể tải nhật ký hệ thống.');
    } finally {
      setSystemLogsLoading(false);
    }
  }, [debouncedSystemKeyword, isAdmin]);

  useEffect(() => {
    if (activeTab === 'audit' && isAdmin) {
      if (auditSubTab === 'ai') {
        void loadAiAuditLogs();
      } else {
        void loadSystemAuditLogs();
      }
    }
  }, [activeTab, auditSubTab, isAdmin, loadAiAuditLogs, loadSystemAuditLogs]);

  function handleSelectPreset(preset: Exclude<ReportDatePreset, 'CUSTOM'>) {
    const range = buildPresetRange(preset);
    setActivePreset(preset);
    setFromDateInput(range.fromDate);
    setToDateInput(range.toDate);
    setFilterErrors({});
    setExportFeedback(null);
    setAppliedFilter((prev) => ({
      ...prev,
      fromDate: range.fromDate,
      toDate: range.toDate,
    }));
  }

  function handleApplyFilter(event: React.FormEvent) {
    event.preventDefault();
    setExportFeedback(null);
    const errors = validateReportFilter(fromDateInput, toDateInput);
    setFilterErrors(errors);
    if (Object.keys(errors).length > 0) {
      return;
    }

    setAppliedFilter({
      fromDate: fromDateInput,
      toDate: toDateInput,
      specialtyId: specialtyIdInput ? Number(specialtyIdInput) : null,
      doctorId: doctorIdInput ? Number(doctorIdInput) : null,
    });
  }

  async function handleExportCsv() {
    setExportFeedback(null);
    const errors = validateReportFilter(fromDateInput, toDateInput);
    setFilterErrors(errors);
    if (Object.keys(errors).length > 0) {
      setExportFeedback({
        type: 'error',
        message: Object.values(errors)[0] ?? 'Khoảng thời gian lọc không hợp lệ.',
      });
      return;
    }

    setExportingCsv(true);
    try {
      const targetFilter: ReportFilter = {
        fromDate: fromDateInput,
        toDate: toDateInput,
        specialtyId: specialtyIdInput ? Number(specialtyIdInput) : null,
        doctorId: doctorIdInput ? Number(doctorIdInput) : null,
      };
      const result = await reportApi.exportCsv(targetFilter, csvReportType);
      triggerCsvDownload(result.data.content, result.data.fileName);
      setExportFeedback({
        type: 'success',
        message: `Đã xuất tệp ${result.data.fileName} (${result.data.rowCount} dòng • UTF-8 BOM • Không chứa chẩn đoán/đơn thuốc theo BR-25).`,
      });
    } catch (error) {
      setExportFeedback({
        type: 'error',
        message: normalizeApiError(error).message || 'Không thể xuất báo cáo CSV. Vui lòng thử lại.',
      });
    } finally {
      setExportingCsv(false);
    }
  }

  const maxDailyTotal = useMemo(() => {
    if (!overview || overview.byDate.length === 0) return 1;
    return Math.max(...overview.byDate.map((item) => item.total), 1);
  }, [overview]);

  const maxSpecialtyTotal = useMemo(() => {
    if (!overview || overview.bySpecialty.length === 0) return 1;
    return Math.max(...overview.bySpecialty.map((item) => item.total), 1);
  }, [overview]);

  const statusBreakdown = useMemo(() => {
    if (!overview) return [];
    const total = overview.kpi.totalAppointments;
    const knownCount =
      overview.kpi.completedCount +
      overview.kpi.confirmedCount +
      overview.kpi.checkedInCount +
      overview.kpi.pendingCount +
      overview.kpi.cancelledCount +
      overview.kpi.noShowCount;
    const rejectedCount = Math.max(0, total - knownCount);
    const rows = [
      { key: 'COMPLETED', label: 'Hoàn thành', count: overview.kpi.completedCount, colorClass: 'rpt-bar-completed' },
      { key: 'CONFIRMED', label: 'Đã xác nhận', count: overview.kpi.confirmedCount, colorClass: 'rpt-bar-confirmed' },
      { key: 'CHECKED_IN', label: 'Đã check-in', count: overview.kpi.checkedInCount, colorClass: 'rpt-bar-checkedin' },
      { key: 'PENDING', label: 'Chờ xác nhận', count: overview.kpi.pendingCount, colorClass: 'rpt-bar-pending' },
      { key: 'CANCELLED', label: 'Đã hủy', count: overview.kpi.cancelledCount, colorClass: 'rpt-bar-cancelled' },
      { key: 'REJECTED', label: 'Từ chối', count: rejectedCount, colorClass: 'rpt-bar-cancelled' },
      { key: 'NO_SHOW', label: 'Vắng mặt (No-show)', count: overview.kpi.noShowCount, colorClass: 'rpt-bar-noshow' },
    ];
    return rows.map((row) => ({
      ...row,
      percent: total > 0 ? Number(((row.count / total) * 100).toFixed(2)) : 0,
    }));
  }, [overview]);

  return (
    <div className="rpt-page">
      <div className="page-header-row">
        <div>
          <div className="screen-code-badge">SCR-11 • Báo cáo & Kiểm toán AI</div>
          <h1 className="page-title">Dashboard thống kê & Audit AI</h1>
          <p className="page-subtitle">
            Theo dõi hiệu suất lịch khám, xuất báo cáo CSV an toàn (UTF-8 BOM, tuân thủ BR-25) và giám sát nhật ký an toàn Spring AI.
          </p>
        </div>
        <div className="rpt-header-actions">
          <button
            type="button"
            className="btn btn-secondary"
            onClick={() => {
              if (activeTab === 'overview') {
                void loadOverview(appliedFilter);
              } else if (auditSubTab === 'ai') {
                void loadAiAuditLogs();
              } else {
                void loadSystemAuditLogs();
              }
            }}
            disabled={overviewLoading || aiLogsLoading || systemLogsLoading}
          >
            <RefreshCw size={16} aria-hidden="true" />
            <span>Làm mới dữ liệu</span>
          </button>
        </div>
      </div>

      {/* Thanh chuyển tab chính */}
      <div className="admin-tabs-bar" role="tablist" aria-label="Phân mục Dashboard SCR-11">
        <button
          type="button"
          role="tab"
          aria-selected={activeTab === 'overview'}
          className={`admin-tab-btn ${activeTab === 'overview' ? 'is-active' : ''}`}
          onClick={() => setActiveTab('overview')}
        >
          <BarChart3 size={17} aria-hidden="true" />
          <span>Báo cáo & Thống kê</span>
        </button>
        {isAdmin && (
          <button
            type="button"
            role="tab"
            aria-selected={activeTab === 'audit'}
            className={`admin-tab-btn ${activeTab === 'audit' ? 'is-active' : ''}`}
            onClick={() => setActiveTab('audit')}
          >
            <ShieldCheck size={17} aria-hidden="true" />
            <span>Nhật ký Audit AI & Hệ thống</span>
          </button>
        )}
      </div>

      {activeTab === 'overview' && (
        <div className="rpt-section-stack">
          {overviewFallback && (
            <div className="alert-banner alert-info" role="status">
              <AlertCircle size={18} aria-hidden="true" />
              <span>
                Đang hiển thị dữ liệu thống kê mô phỏng cục bộ (chưa kết nối endpoint <code>/api/v1/reports/overview</code>). Mọi phép tính KPI, lọc thời gian và xuất CSV đều vận hành đúng quy tắc nghiệp vụ SRS.
              </span>
            </div>
          )}

          {/* Bộ lọc thời gian, chuyên khoa, bác sĩ & Xuất CSV */}
          <section className="card rpt-filter-card" aria-label="Bộ lọc báo cáo và xuất CSV">
            <div className="rpt-presets-row">
              <span className="rpt-presets-label">
                <CalendarDays size={15} aria-hidden="true" />
                Chọn nhanh:
              </span>
              {(
                [
                  { id: 'TODAY', label: 'Hôm nay' },
                  { id: 'LAST_7_DAYS', label: '7 ngày' },
                  { id: 'THIS_MONTH', label: 'Tháng này' },
                  { id: 'LAST_30_DAYS', label: '30 ngày' },
                ] as const
              ).map((preset) => (
                <button
                  key={preset.id}
                  type="button"
                  className={`chip-btn ${activePreset === preset.id ? 'is-active' : ''}`}
                  onClick={() => handleSelectPreset(preset.id)}
                >
                  {preset.label}
                </button>
              ))}
            </div>

            <form className="rpt-filter-form" onSubmit={handleApplyFilter} noValidate>
              <div className="form-group">
                <label htmlFor="rpt-from-date" className="form-label">
                  Từ ngày
                </label>
                <input
                  id="rpt-from-date"
                  type="date"
                  className={`form-input ${filterErrors.fromDate ? 'input-error' : ''}`}
                  value={fromDateInput}
                  onChange={(e) => {
                    setFromDateInput(e.target.value);
                    setActivePreset('CUSTOM');
                  }}
                />
                {filterErrors.fromDate && <p className="field-error">{filterErrors.fromDate}</p>}
              </div>

              <div className="form-group">
                <label htmlFor="rpt-to-date" className="form-label">
                  Đến ngày
                </label>
                <input
                  id="rpt-to-date"
                  type="date"
                  className={`form-input ${filterErrors.toDate ? 'input-error' : ''}`}
                  value={toDateInput}
                  onChange={(e) => {
                    setToDateInput(e.target.value);
                    setActivePreset('CUSTOM');
                  }}
                />
                {filterErrors.toDate && <p className="field-error">{filterErrors.toDate}</p>}
              </div>

              <div className="form-group">
                <label htmlFor="rpt-specialty" className="form-label">
                  Chuyên khoa
                </label>
                <select
                  id="rpt-specialty"
                  className="form-input"
                  value={specialtyIdInput}
                  onChange={(e) => {
                    setSpecialtyIdInput(e.target.value);
                    setDoctorIdInput('');
                  }}
                >
                  <option value="">Tất cả chuyên khoa</option>
                  {filterOptions.specialties.map((spec) => (
                    <option key={spec.id} value={spec.id}>
                      {spec.label}
                    </option>
                  ))}
                </select>
              </div>

              <div className="form-group">
                <label htmlFor="rpt-doctor" className="form-label">
                  Bác sĩ
                </label>
                <select
                  id="rpt-doctor"
                  className="form-input"
                  value={doctorIdInput}
                  onChange={(e) => setDoctorIdInput(e.target.value)}
                >
                  <option value="">Tất cả bác sĩ</option>
                  {filteredDoctors.map((doc) => (
                    <option key={doc.id} value={doc.id}>
                      {doc.label}
                    </option>
                  ))}
                </select>
              </div>

              <div className="rpt-filter-submit-wrap">
                <button type="submit" className="btn btn-primary" disabled={overviewLoading}>
                  <Filter size={16} aria-hidden="true" />
                  <span>Áp dụng bộ lọc</span>
                </button>
              </div>
            </form>

            <div className="rpt-export-bar">
              <div className="rpt-export-controls">
                <FileSpreadsheet size={18} aria-hidden="true" className="rpt-export-icon" />
                <label htmlFor="rpt-csv-type" className="form-label rpt-inline-label">
                  Loại báo cáo CSV:
                </label>
                <select
                  id="rpt-csv-type"
                  className="form-input rpt-csv-select"
                  value={csvReportType}
                  onChange={(e) => setCsvReportType(e.target.value as ReportCsvType)}
                >
                  <option value="APPOINTMENTS">Danh sách lịch khám (BR-25)</option>
                  <option value="DOCTOR_SUMMARY">Tổng hợp hiệu suất bác sĩ</option>
                </select>
                <button
                  type="button"
                  className="btn btn-secondary"
                  onClick={handleExportCsv}
                  disabled={exportingCsv}
                >
                  <Download size={16} aria-hidden="true" />
                  <span>{exportingCsv ? 'Đang xuất CSV...' : 'Xuất CSV'}</span>
                </button>
              </div>
              <span className="rpt-export-note">
                Chuẩn UTF-8 BOM • Chống CSV Injection • Không xuất chẩn đoán/đơn thuốc (BR-25)
              </span>
            </div>

            {exportFeedback && (
              <div
                className={`alert-banner ${exportFeedback.type === 'success' ? 'alert-success' : 'alert-error'}`}
                role={exportFeedback.type === 'error' ? 'alert' : 'status'}
              >
                {exportFeedback.type === 'success' ? (
                  <CheckCircle2 size={18} aria-hidden="true" />
                ) : (
                  <AlertCircle size={18} aria-hidden="true" />
                )}
                <span>{exportFeedback.message}</span>
              </div>
            )}
          </section>

          {/* Trạng thái Loading / Error / Success */}
          {overviewLoading ? (
            <div className="card rpt-loading-state" role="status" aria-live="polite">
              <div className="skeleton-line" />
              <div className="skeleton-line" />
              <div className="skeleton-line" />
              <p className="muted-text">Đang tổng hợp số liệu báo cáo phòng khám...</p>
            </div>
          ) : overviewError ? (
            <div className="card rpt-error-state" role="alert">
              <AlertCircle size={24} aria-hidden="true" />
              <p>{overviewError}</p>
              <button type="button" className="btn btn-primary" onClick={() => void loadOverview(appliedFilter)}>
                Thử tải lại
              </button>
            </div>
          ) : overview ? (
            <>
              {/* 4 Thẻ KPI tổng quan (FR-RPT-01) */}
              <section className="rpt-kpi-grid" aria-label="Chỉ số KPI tổng quan">
                <article className="card rpt-kpi-card">
                  <div className="rpt-kpi-head">
                    <span className="rpt-kpi-label">Tổng lịch hẹn</span>
                    <span className="rpt-kpi-icon rpt-kpi-icon-primary" aria-hidden="true">
                      <CalendarDays size={18} />
                    </span>
                  </div>
                  <strong className="rpt-kpi-value" data-testid="kpi-total-appointments">
                    {overview.kpi.totalAppointments}
                  </strong>
                  <p className="rpt-kpi-sub">
                    <Users size={14} aria-hidden="true" />
                    <span>Bệnh nhân mới: {overview.kpi.newPatientsCount}</span>
                  </p>
                </article>

                <article className="card rpt-kpi-card">
                  <div className="rpt-kpi-head">
                    <span className="rpt-kpi-label">Tỷ lệ hoàn thành</span>
                    <span className="rpt-kpi-icon rpt-kpi-icon-success" aria-hidden="true">
                      <CheckCircle2 size={18} />
                    </span>
                  </div>
                  <strong className="rpt-kpi-value rpt-text-success" data-testid="kpi-completion-rate">
                    {overview.kpi.completionRate.toFixed(2)}%
                  </strong>
                  <p className="rpt-kpi-sub">{overview.kpi.completedCount} lượt khám đã hoàn thành</p>
                </article>

                <article className="card rpt-kpi-card">
                  <div className="rpt-kpi-head">
                    <span className="rpt-kpi-label">Tỷ lệ hủy lịch</span>
                    <span className="rpt-kpi-icon rpt-kpi-icon-danger" aria-hidden="true">
                      <AlertCircle size={18} />
                    </span>
                  </div>
                  <strong className="rpt-kpi-value rpt-text-danger" data-testid="kpi-cancellation-rate">
                    {overview.kpi.cancellationRate.toFixed(2)}%
                  </strong>
                  <p className="rpt-kpi-sub">{overview.kpi.cancelledCount} lịch đã hủy</p>
                </article>

                <article className="card rpt-kpi-card">
                  <div className="rpt-kpi-head">
                    <span className="rpt-kpi-label">Tỷ lệ No-show</span>
                    <span className="rpt-kpi-icon rpt-kpi-icon-muted" aria-hidden="true">
                      <Clock size={18} />
                    </span>
                  </div>
                  <strong className="rpt-kpi-value" data-testid="kpi-noshow-rate">
                    {overview.kpi.noShowRate.toFixed(2)}%
                  </strong>
                  <p className="rpt-kpi-sub">{overview.kpi.noShowCount} lượt vắng mặt không báo trước</p>
                </article>
              </section>

              {/* Trạng thái rỗng (FR-RPT-01 A1) */}
              {overview.kpi.totalAppointments === 0 ? (
                <section className="card rpt-empty-state" aria-label="Không có dữ liệu lịch hẹn">
                  <BarChart3 size={34} aria-hidden="true" />
                  <h2>Không có lịch hẹn nào trong khoảng thời gian đã chọn</h2>
                  <p>
                    Các chỉ số KPI đang hiển thị bằng 0. Hãy mở rộng khoảng thời gian hoặc đặt lại bộ lọc chuyên khoa/bác sĩ.
                  </p>
                </section>
              ) : (
                <>
                  {/* Hàng biểu đồ: Xu hướng theo ngày & Phân bổ trạng thái */}
                  <div className="rpt-charts-grid">
                    <section className="card rpt-chart-card" aria-label="Biểu đồ xu hướng lượt khám theo ngày">
                      <div className="rpt-card-header">
                        <h2>Xu hướng lượt khám theo ngày</h2>
                        <span className="muted-text">{overview.byDate.length} ngày có lịch</span>
                      </div>
                      <div className="rpt-daily-chart" role="img" aria-label="Biểu đồ cột số lượt khám theo ngày">
                        {overview.byDate.map((day) => {
                          const totalHeightPct = Math.max(8, Math.round((day.total / maxDailyTotal) * 100));
                          const completedHeightPct =
                            day.total > 0 ? Math.round((day.completed / day.total) * 100) : 0;
                          return (
                            <div key={day.date} className="rpt-daily-col">
                              <span className="rpt-daily-count">{day.total}</span>
                              <div
                                className="rpt-daily-bar-track"
                                title={`${formatDayMonthVN(day.date)}: ${day.total} lịch (${day.completed} hoàn thành, ${day.cancelled} hủy, ${day.noShow} no-show)`}
                              >
                                <div className="rpt-daily-bar" style={{ height: `${totalHeightPct}%` }}>
                                  <div
                                    className="rpt-daily-bar-completed"
                                    style={{ height: `${completedHeightPct}%` }}
                                  />
                                </div>
                              </div>
                              <span className="rpt-daily-label">{formatDayMonthVN(day.date)}</span>
                            </div>
                          );
                        })}
                      </div>
                      <div className="rpt-chart-legend">
                        <span>
                          <i className="rpt-legend-dot rpt-bar-completed" /> Hoàn thành
                        </span>
                        <span>
                          <i className="rpt-legend-dot rpt-bar-confirmed" /> Trạng thái khác
                        </span>
                      </div>
                    </section>

                    <section className="card rpt-chart-card" aria-label="Biểu đồ tỷ lệ trạng thái lịch hẹn">
                      <div className="rpt-card-header">
                        <h2>Phân bổ trạng thái lịch hẹn</h2>
                        <span className="muted-text">{overview.kpi.totalAppointments} lượt</span>
                      </div>
                      <div className="rpt-stacked-bar" aria-hidden="true">
                        {statusBreakdown
                          .filter((item) => item.count > 0)
                          .map((item) => (
                            <div
                              key={item.key}
                              className={`rpt-stacked-segment ${item.colorClass}`}
                              style={{ width: `${item.percent}%` }}
                              title={`${item.label}: ${item.count} (${item.percent}%)`}
                            />
                          ))}
                      </div>
                      <ul className="rpt-status-list">
                        {statusBreakdown.map((item) => (
                          <li key={item.key} className="rpt-status-row">
                            <span className="rpt-status-name">
                              <i className={`rpt-legend-dot ${item.colorClass}`} />
                              {item.label}
                            </span>
                            <span className="rpt-status-metric">
                              <strong>{item.count}</strong> ({item.percent.toFixed(2)}%)
                            </span>
                          </li>
                        ))}
                      </ul>
                    </section>
                  </div>

                  {/* Phân bổ theo Chuyên khoa & Bảng hiệu suất Bác sĩ */}
                  <div className="rpt-charts-grid">
                    <section className="card rpt-chart-card" aria-label="Phân bổ lượt khám theo Chuyên khoa">
                      <div className="rpt-card-header">
                        <h2>Lượt khám theo Chuyên khoa</h2>
                        <span className="muted-text">{overview.bySpecialty.length} chuyên khoa</span>
                      </div>
                      <div className="rpt-horizontal-bars">
                        {overview.bySpecialty.map((spec) => {
                          const widthPct = Math.max(6, Math.round((spec.total / maxSpecialtyTotal) * 100));
                          return (
                            <div key={spec.specialtyId} className="rpt-hbar-item">
                              <div className="rpt-hbar-meta">
                                <strong>{spec.specialtyName}</strong>
                                <span>
                                  {spec.total} lượt ({spec.completed} hoàn thành)
                                </span>
                              </div>
                              <div className="rpt-hbar-track">
                                <div className="rpt-hbar-fill" style={{ width: `${widthPct}%` }} />
                              </div>
                            </div>
                          );
                        })}
                      </div>
                    </section>

                    <section className="card rpt-chart-card" aria-label="Bảng hiệu suất theo Bác sĩ">
                      <div className="rpt-card-header">
                        <h2>Hiệu suất theo Bác sĩ</h2>
                        <span className="muted-text">{overview.byDoctor.length} bác sĩ</span>
                      </div>
                      <div className="table-wrap">
                        <table className="rc-dispatch-table rpt-compact-table">
                          <thead>
                            <tr>
                              <th>Bác sĩ</th>
                              <th>Tổng lịch</th>
                              <th>Hoàn thành</th>
                              <th>Hủy</th>
                              <th>No-show</th>
                              <th>Tỷ lệ HT</th>
                            </tr>
                          </thead>
                          <tbody>
                            {overview.byDoctor.map((doc) => (
                              <tr key={doc.doctorId}>
                                <td>
                                  <div className="rpt-doctor-name-cell">
                                    <strong>{doc.doctorName}</strong>
                                    <span className="muted-text">{doc.specialtyName}</span>
                                  </div>
                                </td>
                                <td>
                                  <strong>{doc.total}</strong>
                                </td>
                                <td className="rpt-text-success">{doc.completed}</td>
                                <td className="rpt-text-danger">{doc.cancelled}</td>
                                <td>{doc.noShow}</td>
                                <td>
                                  <strong>{doc.completionRate.toFixed(2)}%</strong>
                                </td>
                              </tr>
                            ))}
                          </tbody>
                        </table>
                      </div>
                    </section>
                  </div>
                </>
              )}

              {/* Thống kê sử dụng AI — chỉ hiển thị cho ADMIN (FR-RPT-01) */}
              {isAdmin && (
                <section className="card rpt-ai-metrics-card" aria-label="Thống kê sử dụng AI">
                  <div className="rpt-card-header">
                    <div className="rpt-card-title-group">
                      <Sparkles size={19} aria-hidden="true" className="rpt-ai-accent" />
                      <h2>Thống kê sử dụng Spring AI (Chỉ Quản trị viên)</h2>
                    </div>
                    <button
                      type="button"
                      className="btn btn-secondary btn-sm"
                      onClick={() => {
                        setActiveTab('audit');
                        setAuditSubTab('ai');
                      }}
                    >
                      Mở bảng AI Audit Log
                    </button>
                  </div>

                  <div className="rpt-ai-kpi-grid">
                    <div className="rpt-ai-stat">
                      <span className="rpt-ai-stat-label">Tổng lượt gọi AI</span>
                      <strong className="rpt-ai-stat-value" data-testid="ai-total-calls">
                        {overview.aiMetrics.totalCalls}
                      </strong>
                      <span className="rpt-ai-stat-sub">
                        AI 1: {overview.aiMetrics.ai1Calls} • AI 2: {overview.aiMetrics.ai2Calls}
                      </span>
                    </div>

                    <div className="rpt-ai-stat">
                      <span className="rpt-ai-stat-label">Tỷ lệ thành công JSON</span>
                      <strong className="rpt-ai-stat-value rpt-text-success">
                        {overview.aiMetrics.jsonSuccessRate.toFixed(2)}%
                      </strong>
                      <span className="rpt-ai-stat-sub">
                        Fallback: {overview.aiMetrics.fallbackCount} • Lỗi: {overview.aiMetrics.failedCount}
                      </span>
                    </div>

                    <div className="rpt-ai-stat">
                      <span className="rpt-ai-stat-label">Ca cảnh báo khẩn cấp (Red-flag)</span>
                      <strong className="rpt-ai-stat-value rpt-text-danger" data-testid="ai-emergency-count">
                        {overview.aiMetrics.emergencyTriggeredCount}
                      </strong>
                      <span className="rpt-ai-stat-sub">Kích hoạt khuyến nghị gọi 115 (BR-20)</span>
                    </div>

                    <div className="rpt-ai-stat">
                      <span className="rpt-ai-stat-label">Độ trễ trung bình</span>
                      <strong className="rpt-ai-stat-value">
                        {overview.aiMetrics.avgLatencyMs.toLocaleString('vi-VN')} ms
                      </strong>
                      <span className="rpt-ai-stat-sub">Mục tiêu NFR: AI 1 &lt; 8s, AI 2 &lt; 10s</span>
                    </div>
                  </div>
                </section>
              )}
            </>
          ) : null}
        </div>
      )}

      {/* TAB 2: NHẬT KÝ AUDIT AI & HỆ THỐNG (CHỈ ADMIN) */}
      {activeTab === 'audit' && isAdmin && (
        <div className="rpt-section-stack">
          <div className="rpt-subtab-row" role="tablist" aria-label="Loại nhật ký kiểm toán">
            <button
              type="button"
              role="tab"
              aria-selected={auditSubTab === 'ai'}
              className={`chip-btn ${auditSubTab === 'ai' ? 'is-active' : ''}`}
              onClick={() => setAuditSubTab('ai')}
            >
              AI Audit Logs (ai_audit_logs)
            </button>
            <button
              type="button"
              role="tab"
              aria-selected={auditSubTab === 'system'}
              className={`chip-btn ${auditSubTab === 'system' ? 'is-active' : ''}`}
              onClick={() => setAuditSubTab('system')}
            >
              System Audit Logs (system_audit_logs)
            </button>
          </div>

          {auditSubTab === 'ai' ? (
            <>
              {aiLogsFallback && (
                <div className="alert-banner alert-info" role="status">
                  <Bot size={18} aria-hidden="true" />
                  <span>
                    Đang hiển thị dữ liệu mẫu <code>ai_audit_logs</code> tuân thủ BR-21 & BR-24 (đã ẩn danh PII với <code>[REDACTED_PHONE]</code>, ghi nhận Red-flag, retry và fallback).
                  </span>
                </div>
              )}

              <section className="card rpt-audit-filter-card" aria-label="Bộ lọc AI Audit Log">
                <div className="rpt-audit-filters">
                  <div className="form-group">
                    <label htmlFor="audit-ai-feature" className="form-label">
                      Tính năng AI
                    </label>
                    <select
                      id="audit-ai-feature"
                      className="form-input"
                      value={aiFeatureFilter}
                      onChange={(e) => setAiFeatureFilter(e.target.value as AiAuditFeatureType | 'ALL')}
                    >
                      <option value="ALL">Tất cả tính năng AI</option>
                      <option value="SPECIALTY_SUGGESTION">AI 1 — Gợi ý chuyên khoa</option>
                      <option value="RECORD_SUMMARY">AI 2 — Tóm tắt bệnh án</option>
                    </select>
                  </div>

                  <div className="form-group">
                    <label htmlFor="audit-ai-status" className="form-label">
                      Trạng thái gọi LLM
                    </label>
                    <select
                      id="audit-ai-status"
                      className="form-input"
                      value={aiStatusFilter}
                      onChange={(e) => setAiStatusFilter(e.target.value as AiAuditStatus | 'ALL')}
                    >
                      <option value="ALL">Tất cả trạng thái</option>
                      <option value="SUCCESS">Thành công</option>
                      <option value="FALLBACK">Fallback an toàn</option>
                      <option value="FAILED_TIMEOUT">Quá thời gian (Timeout)</option>
                      <option value="FAILED_VALIDATION">Sai định dạng JSON</option>
                      <option value="FAILED_API">Lỗi dịch vụ LLM</option>
                    </select>
                  </div>

                  <div className="form-group">
                    <label htmlFor="audit-ai-keyword" className="form-label">
                      Tìm kiếm log AI
                    </label>
                    <div className="rpt-search-box">
                      <Search size={16} aria-hidden="true" />
                      <input
                        id="audit-ai-keyword"
                        type="search"
                        className="form-input"
                        placeholder="Tìm người dùng, model, nội dung đã ẩn danh..."
                        value={aiKeyword}
                        onChange={(e) => setAiKeyword(e.target.value)}
                      />
                    </div>
                  </div>

                  <div className="rpt-checkbox-wrap">
                    <label className="rpt-checkbox-label">
                      <input
                        type="checkbox"
                        checked={aiEmergencyOnly}
                        onChange={(e) => setAiEmergencyOnly(e.target.checked)}
                      />
                      <span>Chỉ ca khẩn cấp (Red-flag)</span>
                    </label>
                  </div>
                </div>
              </section>

              <section className="card rc-table-card" aria-label="Bảng tra cứu AI Audit Logs">
                {aiLogsLoading ? (
                  <div className="rc-loading-box" role="status">
                    <div className="skeleton-line" />
                    <div className="skeleton-line" />
                  </div>
                ) : aiLogsError ? (
                  <div className="rpt-error-state" role="alert">
                    <AlertCircle size={22} aria-hidden="true" />
                    <p>{aiLogsError}</p>
                    <button type="button" className="btn btn-primary" onClick={() => void loadAiAuditLogs()}>
                      Thử lại
                    </button>
                  </div>
                ) : aiLogs.length === 0 ? (
                  <div className="rpt-empty-state">
                    <ShieldCheck size={30} aria-hidden="true" />
                    <p>Không tìm thấy bản ghi AI Audit Log nào khớp bộ lọc.</p>
                  </div>
                ) : (
                  <div className="table-wrap">
                    <table className="rc-dispatch-table">
                      <thead>
                        <tr>
                          <th>Thời gian</th>
                          <th>Tính năng & Model</th>
                          <th>Người gọi</th>
                          <th>Đầu vào đã ẩn danh PII (BR-21)</th>
                          <th>Trạng thái & Red-flag</th>
                          <th>Hiệu năng</th>
                          <th>Chi tiết</th>
                        </tr>
                      </thead>
                      <tbody>
                        {aiLogs.map((log) => (
                          <tr key={log.id} className={log.isEmergencyTriggered ? 'rpt-row-emergency' : ''}>
                            <td>
                              <strong>{formatDateTimeVN(log.createdAt)}</strong>
                              <div className="muted-text rpt-mono-small">{log.id}</div>
                            </td>
                            <td>
                              <strong>{AI_AUDIT_FEATURE_LABELS[log.featureType]}</strong>
                              <div className="muted-text">{log.modelName}</div>
                            </td>
                            <td>
                              <div>{log.userName}</div>
                              {log.appointmentId && (
                                <span className="muted-text">Lịch hẹn #{log.appointmentId}</span>
                              )}
                            </td>
                            <td>
                              <p className="rpt-preview-text">
                                {log.sanitizedInputPreview ?? '— (không lưu preview)'}
                              </p>
                            </td>
                            <td>
                              <div className="rpt-status-stack">
                                <span className={getAiStatusBadgeClass(log.status)}>
                                  {AI_AUDIT_STATUS_LABELS[log.status]}
                                </span>
                                {log.isEmergencyTriggered && (
                                  <span className="rpt-emergency-pill">
                                    <ShieldAlert size={13} aria-hidden="true" />
                                    Red-flag 115
                                  </span>
                                )}
                              </div>
                            </td>
                            <td>
                              <div>
                                <strong>{log.latencyMs.toLocaleString('vi-VN')} ms</strong>
                              </div>
                              <div className="muted-text">
                                Retry: {log.retryCount} • Tokens:{' '}
                                {log.promptTokens !== null
                                  ? `${log.promptTokens}/${log.completionTokens ?? 0}`
                                  : '—'}
                              </div>
                            </td>
                            <td>
                              <button
                                type="button"
                                className="btn btn-secondary btn-sm"
                                onClick={() => setSelectedAiLog(log)}
                              >
                                <Code2 size={14} aria-hidden="true" />
                                <span>Xem JSON</span>
                              </button>
                            </td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </div>
                )}
              </section>
            </>
          ) : (
            <>
              <section className="card rpt-audit-filter-card" aria-label="Bộ lọc System Audit Log">
                <div className="form-group">
                  <label htmlFor="audit-sys-keyword" className="form-label">
                    Tìm kiếm nhật ký hệ thống
                  </label>
                  <div className="rpt-search-box">
                    <Search size={16} aria-hidden="true" />
                    <input
                      id="audit-sys-keyword"
                      type="search"
                      className="form-input"
                      placeholder="Tìm người thao tác, hành động, đối tượng, địa chỉ IP..."
                      value={systemKeyword}
                      onChange={(e) => setSystemKeyword(e.target.value)}
                    />
                  </div>
                </div>
              </section>

              <section className="card rc-table-card" aria-label="Bảng tra cứu System Audit Logs">
                {systemLogsLoading ? (
                  <div className="rc-loading-box" role="status">
                    <div className="skeleton-line" />
                    <div className="skeleton-line" />
                  </div>
                ) : systemLogsError ? (
                  <div className="rpt-error-state" role="alert">
                    <AlertCircle size={22} aria-hidden="true" />
                    <p>{systemLogsError}</p>
                    <button type="button" className="btn btn-primary" onClick={() => void loadSystemAuditLogs()}>
                      Thử lại
                    </button>
                  </div>
                ) : systemLogs.length === 0 ? (
                  <div className="rpt-empty-state">
                    <Activity size={30} aria-hidden="true" />
                    <p>Không có bản ghi nhật ký hệ thống nào phù hợp.</p>
                  </div>
                ) : (
                  <div className="table-wrap">
                    <table className="rc-dispatch-table">
                      <thead>
                        <tr>
                          <th>Thời gian</th>
                          <th>Người thao tác</th>
                          <th>Hành động</th>
                          <th>Đối tượng</th>
                          <th>IP</th>
                          <th>Chi tiết</th>
                        </tr>
                      </thead>
                      <tbody>
                        {systemLogs.map((log) => (
                          <tr key={log.id}>
                            <td>{formatDateTimeVN(log.createdAt)}</td>
                            <td>
                              <strong>{log.actorName}</strong>
                            </td>
                            <td>
                              <code>{log.action}</code>
                            </td>
                            <td>
                              {log.targetEntity}
                              {log.targetId ? ` #${log.targetId}` : ''}
                            </td>
                            <td>
                              <code>{log.ipAddress ?? '—'}</code>
                            </td>
                            <td>{log.details ?? '—'}</td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </div>
                )}
              </section>
            </>
          )}
        </div>
      )}

      {/* Modal xem chi tiết JSON đầu ra của AI Audit Log */}
      {selectedAiLog && (
        <div
          className="modal-backdrop"
          role="dialog"
          aria-modal="true"
          aria-labelledby="ai-log-modal-title"
        >
          <div className="modal-card rpt-json-modal">
            <div className="modal-header">
              <div>
                <h2 id="ai-log-modal-title">Chi tiết AI Audit Log — {selectedAiLog.id}</h2>
                <p className="muted-text">
                  {AI_AUDIT_FEATURE_LABELS[selectedAiLog.featureType]} • {selectedAiLog.modelName} •{' '}
                  {formatDateTimeVN(selectedAiLog.createdAt)}
                </p>
              </div>
              <button
                type="button"
                className="icon-btn"
                aria-label="Đóng chi tiết AI Audit Log"
                onClick={() => setSelectedAiLog(null)}
              >
                <X size={18} />
              </button>
            </div>

            <div className="modal-body rpt-json-body">
              {selectedAiLog.isEmergencyTriggered && (
                <div className="alert-banner alert-error" role="alert">
                  <AlertTriangle size={18} aria-hidden="true" />
                  <span>
                    Bản ghi này đã kích hoạt cảnh báo khẩn cấp (Red-flag 115) theo quy tắc an toàn BR-20.
                  </span>
                </div>
              )}

              <div className="rpt-json-meta">
                <div>
                  <span className="muted-text">Input Hash (SHA-256):</span>{' '}
                  <code>{selectedAiLog.inputHash}</code>
                </div>
                <div>
                  <span className="muted-text">Đầu vào đã ẩn danh:</span>{' '}
                  <span>{selectedAiLog.sanitizedInputPreview ?? '—'}</span>
                </div>
              </div>

              <div>
                <p className="form-label">Structured Output JSON</p>
                <pre className="rpt-json-pre">
                  {selectedAiLog.outputJson ?? '// Không có JSON đầu ra (yêu cầu timeout hoặc lỗi dịch vụ LLM).'}
                </pre>
              </div>
            </div>

            <div className="modal-footer">
              <button type="button" className="btn btn-primary" onClick={() => setSelectedAiLog(null)}>
                Đóng
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
