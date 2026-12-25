import {
  Award,
  Building2,
  Calendar,
  CalendarCheck,
  RotateCcw,
  Search,
  Sparkles,
  Stethoscope,
} from 'lucide-react';
import { useEffect, useState, type FormEvent } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { clinicApi } from '../../api/clinicApi';
import { AlertBanner } from '../../components/AlertBanner';
import { useAuth } from '../../hooks/useAuth';
import { ROLE_DEFAULT_ROUTES, ROLE_LABELS } from '../../types/auth';
import type { DoctorSummary, Specialty } from '../../types/clinic';
import { formatCurrencyVND, getClinicDateISO } from '../../utils/dateTime';
import { normalizeApiError } from '../../utils/errorHandler';

function getDoctorInitials(fullName: string): string {
  const parts = fullName.trim().split(/\s+/).filter(Boolean);
  if (parts.length === 0) return 'BS';
  if (parts.length === 1) return parts[0].slice(0, 2).toUpperCase();
  return `${parts[0][0]}${parts[parts.length - 1][0]}`.toUpperCase();
}

export function HomePage() {
  const { isAuthenticated, user } = useAuth();
  const [searchParams, setSearchParams] = useSearchParams();

  const initialSpecialtyId = searchParams.get('specialtyId')
    ? Number(searchParams.get('specialtyId'))
    : undefined;
  const initialKeyword = searchParams.get('keyword') ?? '';
  const initialDate = searchParams.get('date') ?? '';

  const [specialties, setSpecialties] = useState<Specialty[]>([]);
  const [doctors, setDoctors] = useState<DoctorSummary[]>([]);
  const [selectedSpecialtyId, setSelectedSpecialtyId] = useState<number | undefined>(
    Number.isFinite(initialSpecialtyId) ? initialSpecialtyId : undefined,
  );
  const [keywordInput, setKeywordInput] = useState(initialKeyword);
  const [appliedKeyword, setAppliedKeyword] = useState(initialKeyword);
  const [selectedDate, setSelectedDate] = useState(initialDate);

  const [loadingSpecialties, setLoadingSpecialties] = useState(true);
  const [loadingDoctors, setLoadingDoctors] = useState(true);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const [isFallbackMode, setIsFallbackMode] = useState(false);

  const minDate = getClinicDateISO(0);
  const maxDate = getClinicDateISO(30);

  useEffect(() => {
    const rawSpecialtyId = searchParams.get('specialtyId');
    const parsedSpecialtyId = rawSpecialtyId ? Number(rawSpecialtyId) : undefined;
    const nextSpecialtyId =
      parsedSpecialtyId !== undefined && Number.isFinite(parsedSpecialtyId)
        ? parsedSpecialtyId
        : undefined;
    const nextKeyword = searchParams.get('keyword') ?? '';
    const nextDate = searchParams.get('date') ?? '';

    setSelectedSpecialtyId((prev) => (prev === nextSpecialtyId ? prev : nextSpecialtyId));
    setKeywordInput((prev) => (prev === nextKeyword ? prev : nextKeyword));
    setAppliedKeyword((prev) => (prev === nextKeyword ? prev : nextKeyword));
    setSelectedDate((prev) => (prev === nextDate ? prev : nextDate));
  }, [searchParams]);

  useEffect(() => {
    let active = true;
    setLoadingSpecialties(true);

    clinicApi
      .getSpecialties()
      .then((res) => {
        if (!active) return;
        setSpecialties(res.data.filter((item) => item.isActive));
        if (res.isFallback) setIsFallbackMode(true);
      })
      .catch((error) => {
        if (!active) return;
        setErrorMessage(normalizeApiError(error).message);
      })
      .finally(() => {
        if (active) setLoadingSpecialties(false);
      });

    return () => {
      active = false;
    };
  }, []);

  useEffect(() => {
    let active = true;
    setLoadingDoctors(true);
    setErrorMessage(null);

    clinicApi
      .searchDoctors({
        specialtyId: selectedSpecialtyId,
        keyword: appliedKeyword || undefined,
        date: selectedDate || undefined,
      })
      .then((res) => {
        if (!active) return;
        setDoctors(res.data);
        setIsFallbackMode((prev) => prev || res.isFallback);
      })
      .catch((error) => {
        if (!active) return;
        setErrorMessage(normalizeApiError(error).message);
        setDoctors([]);
      })
      .finally(() => {
        if (active) setLoadingDoctors(false);
      });

    return () => {
      active = false;
    };
  }, [selectedSpecialtyId, appliedKeyword, selectedDate]);

  function syncUrlParams(next: { specialtyId?: number; keyword?: string; date?: string }) {
    const params = new URLSearchParams();
    if (next.specialtyId) params.set('specialtyId', String(next.specialtyId));
    if (next.keyword?.trim()) params.set('keyword', next.keyword.trim());
    if (next.date) params.set('date', next.date);
    setSearchParams(params, { replace: true });
  }

  function handleSearchSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const trimmed = keywordInput.trim();
    setAppliedKeyword(trimmed);
    syncUrlParams({
      specialtyId: selectedSpecialtyId,
      keyword: trimmed,
      date: selectedDate,
    });
  }

  function handleSelectSpecialty(specialtyId?: number) {
    setSelectedSpecialtyId(specialtyId);
    syncUrlParams({
      specialtyId,
      keyword: appliedKeyword,
      date: selectedDate,
    });
  }

  function handleDateChange(nextDate: string) {
    setSelectedDate(nextDate);
    syncUrlParams({
      specialtyId: selectedSpecialtyId,
      keyword: appliedKeyword,
      date: nextDate,
    });
  }

  function handleResetFilters() {
    setSelectedSpecialtyId(undefined);
    setKeywordInput('');
    setAppliedKeyword('');
    setSelectedDate('');
    setSearchParams({}, { replace: true });
  }

  const hasActiveFilters = Boolean(selectedSpecialtyId || appliedKeyword || selectedDate);

  return (
    <div className="home-stack">
      {/* Banner giới thiệu & CTA AI (SCR-01) */}
      <section className="hero-banner">
        <div className="hero-top-row">
          <span className="auth-showcase-badge">
            <Stethoscope size={15} aria-hidden="true" />
            Phòng khám Đa khoa CABS • Chăm sóc tận tâm
          </span>
        </div>
        <h1>Đặt lịch khám trực tuyến nhanh chóng, chọn đúng bác sĩ chuyên khoa</h1>
        <p>
          Tra cứu đội ngũ bác sĩ theo chuyên khoa, xem khung giờ khám trống theo thời gian thực
          và giữ chỗ tức thì không lo trùng lịch.
        </p>
        <div className="hero-actions">
          <Link to="/patient/ai-triage" className="btn hero-btn-ai">
            <Sparkles size={17} aria-hidden="true" />
            <span>Chưa biết chọn khoa nào? Hỏi AI ngay</span>
          </Link>

          {isAuthenticated && user ? (
            <Link to={ROLE_DEFAULT_ROUTES[user.role]} className="btn hero-btn-light">
              Vào không gian {ROLE_LABELS[user.role]}
            </Link>
          ) : (
            <Link to="/auth/register" className="btn hero-btn-outline">
              Đăng ký tài khoản bệnh nhân
            </Link>
          )}
        </div>
      </section>

      {/* Thanh tìm kiếm nhanh (SCR-01) */}
      <section className="card search-panel" aria-label="Tìm kiếm bác sĩ">
        <form className="search-form-grid" onSubmit={handleSearchSubmit}>
          <div className="form-field">
            <label htmlFor="search-specialty" className="form-label">
              Chuyên khoa
            </label>
            <select
              id="search-specialty"
              className="form-input"
              value={selectedSpecialtyId ?? ''}
              onChange={(e) =>
                handleSelectSpecialty(e.target.value ? Number(e.target.value) : undefined)
              }
              disabled={loadingSpecialties}
            >
              <option value="">Tất cả chuyên khoa</option>
              {specialties.map((specialty) => (
                <option key={specialty.id} value={specialty.id}>
                  {specialty.name}
                </option>
              ))}
            </select>
          </div>

          <div className="form-field">
            <label htmlFor="search-keyword" className="form-label">
              Tên bác sĩ hoặc từ khóa
            </label>
            <input
              id="search-keyword"
              type="text"
              className="form-input"
              placeholder="VD: Nguyễn Văn An, tim mạch, viêm xoang..."
              value={keywordInput}
              onChange={(e) => setKeywordInput(e.target.value)}
            />
          </div>

          <div className="form-field">
            <label htmlFor="search-date" className="form-label">
              Ngày khám dự kiến
            </label>
            <input
              id="search-date"
              type="date"
              className="form-input"
              min={minDate}
              max={maxDate}
              value={selectedDate}
              onChange={(e) => handleDateChange(e.target.value)}
            />
          </div>

          <div className="search-form-actions">
            <button type="submit" className="btn btn-primary">
              <Search size={16} aria-hidden="true" />
              <span>Tìm bác sĩ</span>
            </button>
            {hasActiveFilters && (
              <button
                type="button"
                className="btn btn-secondary"
                onClick={handleResetFilters}
                aria-label="Xóa bộ lọc tìm kiếm"
              >
                <RotateCcw size={15} aria-hidden="true" />
                <span>Đặt lại</span>
              </button>
            )}
          </div>
        </form>
      </section>

      {/* Danh mục chuyên khoa bấm lọc nhanh */}
      <section aria-labelledby="specialties-heading">
        <div className="section-header">
          <div>
            <h2 id="specialties-heading" className="section-title">
              Chuyên khoa phòng khám
            </h2>
            <p className="section-subtitle">
              Chọn nhanh chuyên khoa để lọc danh sách bác sĩ phù hợp.
            </p>
          </div>
        </div>

        <div className="specialty-chip-list" role="group" aria-label="Lọc nhanh theo chuyên khoa">
          <button
            type="button"
            className={`specialty-chip ${selectedSpecialtyId === undefined ? 'is-active' : ''}`}
            onClick={() => handleSelectSpecialty(undefined)}
          >
            Tất cả chuyên khoa
          </button>
          {specialties.map((specialty) => (
            <button
              key={specialty.id}
              type="button"
              className={`specialty-chip ${selectedSpecialtyId === specialty.id ? 'is-active' : ''}`}
              onClick={() => handleSelectSpecialty(specialty.id)}
              title={specialty.description}
            >
              {specialty.name}
            </button>
          ))}
        </div>
      </section>

      {/* Danh sách bác sĩ */}
      <section aria-labelledby="doctors-heading">
        <div className="section-header">
          <div>
            <h2 id="doctors-heading" className="section-title">
              Đội ngũ bác sĩ {!loadingDoctors && `(${doctors.length})`}
            </h2>
            <p className="section-subtitle">
              Chọn bác sĩ để xem thông tin chi tiết và khung giờ khám trống trong 30 ngày tới.
            </p>
          </div>
          {isFallbackMode && (
            <span className="badge badge-primary" title="Tự động chuyển sang dữ liệu thật khi API /api/v1/doctors sẵn sàng">
              Dữ liệu xem trước (khớp seed DB)
            </span>
          )}
        </div>

        {errorMessage && (
          <div style={{ marginBottom: 16 }}>
            <AlertBanner variant="error" title="Không thể tải danh sách bác sĩ">
              {errorMessage}
            </AlertBanner>
          </div>
        )}

        {loadingDoctors ? (
          <div className="doctor-grid" aria-busy="true" aria-label="Đang tải danh sách bác sĩ">
            {[1, 2, 3, 4].map((skeleton) => (
              <div key={skeleton} className="doctor-card doctor-card-skeleton">
                <div className="skeleton-line skeleton-title" />
                <div className="skeleton-line skeleton-text" />
                <div className="skeleton-line skeleton-text short" />
              </div>
            ))}
          </div>
        ) : doctors.length === 0 ? (
          <div className="card empty-state">
            <Stethoscope size={36} className="empty-state-icon" aria-hidden="true" />
            <h3>Không tìm thấy bác sĩ phù hợp</h3>
            <p>
              Hãy thử đổi chuyên khoa, bỏ bớt từ khóa hoặc chọn ngày khám khác (phòng khám nghỉ Chủ
              nhật).
            </p>
            {hasActiveFilters && (
              <button type="button" className="btn btn-primary" onClick={handleResetFilters}>
                Xem tất cả bác sĩ
              </button>
            )}
          </div>
        ) : (
          <div className="doctor-grid">
            {doctors.map((doctor) => {
              const detailUrl = selectedDate
                ? `/doctors/${doctor.id}?date=${encodeURIComponent(selectedDate)}`
                : `/doctors/${doctor.id}`;

              return (
                <article key={doctor.id} className="doctor-card">
                  <div className="doctor-card-head">
                    <div className="doctor-avatar" aria-hidden="true">
                      {getDoctorInitials(doctor.fullName)}
                    </div>
                    <div className="doctor-head-info">
                      <span className="badge badge-primary">{doctor.specialtyName}</span>
                      <h3 className="doctor-name">
                        {doctor.title} {doctor.fullName}
                      </h3>
                      <div className="doctor-meta-row">
                        <span>
                          <Award size={14} aria-hidden="true" /> {doctor.yearsOfExperience} năm kinh
                          nghiệm
                        </span>
                        <span>
                          <Building2 size={14} aria-hidden="true" /> Phòng{' '}
                          {doctor.roomNumber || 'Đang cập nhật'}
                        </span>
                      </div>
                    </div>
                  </div>

                  <p className="doctor-bio">{doctor.bio}</p>

                  <div className="doctor-card-foot">
                    <div>
                      <span className="doctor-fee-label">Phí khám tham khảo</span>
                      <strong className="doctor-fee-value">
                        {formatCurrencyVND(doctor.consultationFee)}
                      </strong>
                    </div>
                    <div className="doctor-foot-right">
                      {typeof doctor.availableSlotsCount === 'number' && (
                        <span className="badge badge-available">
                          <Calendar size={12} aria-hidden="true" /> Còn {doctor.availableSlotsCount}{' '}
                          khung giờ
                        </span>
                      )}
                      <Link to={detailUrl} className="btn btn-primary">
                        <CalendarCheck size={16} aria-hidden="true" />
                        <span>Xem lịch & Đặt khám</span>
                      </Link>
                    </div>
                  </div>
                </article>
              );
            })}
          </div>
        )}
      </section>
    </div>
  );
}
