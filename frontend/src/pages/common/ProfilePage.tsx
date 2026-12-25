import {
  CheckCircle2,
  Eye,
  EyeOff,
  HeartPulse,
  KeyRound,
  RotateCcw,
  Save,
  ShieldCheck,
  UserCircle,
} from 'lucide-react';
import { useEffect, useState, type FormEvent } from 'react';
import { useNavigate } from 'react-router-dom';
import { authApi } from '../../api/authApi';
import { patientApi } from '../../api/patientApi';
import { AlertBanner } from '../../components/AlertBanner';
import { useAuth } from '../../hooks/useAuth';
import { ROLE_LABELS } from '../../types/auth';
import type {
  BloodType,
  Gender,
  PatientProfile,
  UpdatePatientProfileRequest,
} from '../../types/patient';
import { normalizeApiError } from '../../utils/errorHandler';
import {
  evaluatePasswordRules,
  validateChangePasswordForm,
  validatePatientProfileForm,
} from '../../utils/validation';

const BLOOD_TYPES: Array<{ value: BloodType; label: string }> = [
  { value: 'UNKNOWN', label: 'Chưa rõ (UNKNOWN)' },
  { value: 'O+', label: 'Nhóm máu O+' },
  { value: 'O-', label: 'Nhóm máu O-' },
  { value: 'A+', label: 'Nhóm máu A+' },
  { value: 'A-', label: 'Nhóm máu A-' },
  { value: 'B+', label: 'Nhóm máu B+' },
  { value: 'B-', label: 'Nhóm máu B-' },
  { value: 'AB+', label: 'Nhóm máu AB+' },
  { value: 'AB-', label: 'Nhóm máu AB-' },
];

const GENDER_OPTIONS: Array<{ value: Gender; label: string }> = [
  { value: 'MALE', label: 'Nam' },
  { value: 'FEMALE', label: 'Nữ' },
  { value: 'OTHER', label: 'Khác' },
];

function profileToFormValues(profile: PatientProfile): UpdatePatientProfileRequest {
  return {
    fullName: profile.fullName ?? '',
    phone: profile.phone ?? '',
    dateOfBirth: profile.dateOfBirth ?? '',
    gender: profile.gender ?? 'MALE',
    address: profile.address ?? '',
    bloodType: profile.bloodType ?? 'UNKNOWN',
    allergies: profile.allergies ?? '',
    chronicConditions: profile.chronicConditions ?? '',
    emergencyContactName: profile.emergencyContactName ?? '',
    emergencyContactPhone: profile.emergencyContactPhone ?? '',
  };
}

export function ProfilePage() {
  const { user, updateUserFullName, logout } = useAuth();
  const navigate = useNavigate();
  const isPatient = user?.role === 'PATIENT';

  const [initialProfile, setInitialProfile] = useState<PatientProfile | null>(null);
  const [formValues, setFormValues] = useState<UpdatePatientProfileRequest>({
    fullName: user?.fullName ?? '',
    phone: '',
    dateOfBirth: '',
    gender: 'MALE',
    address: '',
    bloodType: 'UNKNOWN',
    allergies: '',
    chronicConditions: '',
    emergencyContactName: '',
    emergencyContactPhone: '',
  });

  const [loadingProfile, setLoadingProfile] = useState<boolean>(isPatient);
  const [savingProfile, setSavingProfile] = useState<boolean>(false);
  const [profileErrors, setProfileErrors] = useState<Record<string, string>>({});
  const [profileApiError, setProfileApiError] = useState<string | null>(null);
  const [profileSuccess, setProfileSuccess] = useState<string | null>(null);
  const [isFallbackMode, setIsFallbackMode] = useState<boolean>(false);

  // Form Đổi mật khẩu (FR-AUTH-05)
  const [currentPassword, setCurrentPassword] = useState<string>('');
  const [newPassword, setNewPassword] = useState<string>('');
  const [confirmPassword, setConfirmPassword] = useState<string>('');
  const [showPasswords, setShowPasswords] = useState<boolean>(false);
  const [pwdErrors, setPwdErrors] = useState<Record<string, string>>({});
  const [pwdApiError, setPwdApiError] = useState<string | null>(null);
  const [pwdSuccess, setPwdSuccess] = useState<string | null>(null);
  const [changingPwd, setChangingPwd] = useState<boolean>(false);

  useEffect(() => {
    if (!isPatient) {
      setLoadingProfile(false);
      return;
    }

    let active = true;
    setLoadingProfile(true);
    setProfileApiError(null);

    patientApi
      .getMyProfile()
      .then((res) => {
        if (!active) return;
        setInitialProfile(res.data);
        setFormValues(profileToFormValues(res.data));
        if (res.isFallback) setIsFallbackMode(true);
      })
      .catch((error) => {
        if (!active) return;
        setProfileApiError(normalizeApiError(error).message);
      })
      .finally(() => {
        if (active) setLoadingProfile(false);
      });

    return () => {
      active = false;
    };
  }, [isPatient]);

  function updateField<K extends keyof UpdatePatientProfileRequest>(
    field: K,
    value: UpdatePatientProfileRequest[K],
  ) {
    setFormValues((prev) => ({ ...prev, [field]: value }));
    if (profileErrors[field]) {
      setProfileErrors((prev) => ({ ...prev, [field]: '' }));
    }
    if (profileSuccess) setProfileSuccess(null);
  }

  function handleRestoreProfile() {
    if (!initialProfile) return;
    setFormValues(profileToFormValues(initialProfile));
    setProfileErrors({});
    setProfileApiError(null);
    setProfileSuccess(null);
  }

  async function handleSaveProfile(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (savingProfile) return;

    const errors = validatePatientProfileForm(formValues);
    if (Object.keys(errors).length > 0) {
      setProfileErrors(errors);
      return;
    }

    setProfileErrors({});
    setProfileApiError(null);
    setProfileSuccess(null);
    setSavingProfile(true);

    try {
      const res = await patientApi.updateMyProfile(formValues);
      setInitialProfile(res.data);
      setFormValues(profileToFormValues(res.data));
      if (res.data.fullName) {
        updateUserFullName(res.data.fullName);
      }
      if (res.isFallback) setIsFallbackMode(true);
      setProfileSuccess(
        'Cập nhật hồ sơ sức khỏe thành công. Thông tin dị ứng và bệnh nền sẽ hỗ trợ bác sĩ trong các buổi khám.',
      );
    } catch (error) {
      const normalized = normalizeApiError(error);
      if (Object.keys(normalized.fieldErrors).length > 0) {
        setProfileErrors(normalized.fieldErrors);
      }
      setProfileApiError(normalized.message);
    } finally {
      setSavingProfile(false);
    }
  }

  async function handleChangePassword(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (changingPwd) return;

    const payload = { currentPassword, newPassword, confirmPassword };
    const errors = validateChangePasswordForm(payload);
    if (Object.keys(errors).length > 0) {
      setPwdErrors(errors);
      return;
    }

    setPwdErrors({});
    setPwdApiError(null);
    setPwdSuccess(null);
    setChangingPwd(true);

    try {
      const res = await authApi.changePassword(payload);
      setPwdSuccess(
        `${res.message || 'Đổi mật khẩu thành công.'} Vì lý do bảo mật, các phiên đăng nhập khác đã được thu hồi — hãy đăng nhập lại bằng mật khẩu mới nếu cần.`,
      );
      setCurrentPassword('');
      setNewPassword('');
      setConfirmPassword('');
    } catch (error) {
      const normalized = normalizeApiError(error);
      if (Object.keys(normalized.fieldErrors).length > 0) {
        setPwdErrors(normalized.fieldErrors);
      }
      setPwdApiError(normalized.message);
    } finally {
      setChangingPwd(false);
    }
  }

  const passwordRules = evaluatePasswordRules(newPassword);

  return (
    <div className="profile-stack">
      <section className="card">
        <div className="wizard-top-row">
          <div>
            <span className="badge badge-primary">SCR-06 • Hồ sơ cá nhân & Bảo mật tài khoản</span>
            <h1 className="section-title">
              {isPatient ? 'Hồ sơ sức khỏe cá nhân & Bảo mật' : 'Thông tin tài khoản & Bảo mật'}
            </h1>
            <p className="section-subtitle">
              Quản lý thông tin liên hệ, tiền sử y tế nền (nhóm máu, dị ứng, bệnh mạn tính) và đổi
              mật khẩu bảo mật định kỳ.
            </p>
          </div>
          {isFallbackMode && <span className="badge badge-primary">Dữ liệu mẫu đồng bộ DB</span>}
        </div>

        {user && (
          <div className="profile-account-summary">
            <div className="profile-summary-item">
              <UserCircle size={18} aria-hidden="true" />
              <div>
                <span className="field-hint">Tài khoản đăng nhập</span>
                <strong>{user.email}</strong>
              </div>
            </div>
            <div className="profile-summary-item">
              <ShieldCheck size={18} aria-hidden="true" />
              <div>
                <span className="field-hint">Vai trò hệ thống</span>
                <strong>{ROLE_LABELS[user.role]}</strong>
              </div>
            </div>
            {initialProfile?.patientCode && (
              <div className="profile-summary-item">
                <HeartPulse size={18} aria-hidden="true" />
                <div>
                  <span className="field-hint">Mã hồ sơ bệnh nhân</span>
                  <strong>{initialProfile.patientCode}</strong>
                </div>
              </div>
            )}
          </div>
        )}
      </section>

      <div className="profile-grid">
        {/* Cột trái: Form cập nhật Hồ sơ sức khỏe bệnh nhân (FR-PAT-01) */}
        {isPatient && (
          <section className="card" aria-labelledby="patient-profile-heading">
            <h2 id="patient-profile-heading" className="section-title">
              Hồ sơ hành chính & Y tế nền
            </h2>
            <p className="section-subtitle">
              Thông tin dị ứng thuốc/thức ăn và bệnh lý nền sẽ được làm nổi bật trên hồ sơ khám để
              bác sĩ kê đơn an toàn.
            </p>

            {profileSuccess && (
              <AlertBanner variant="success" title="Đã lưu thay đổi">
                {profileSuccess}
              </AlertBanner>
            )}

            {profileApiError && (
              <AlertBanner variant="error" title="Không thể cập nhật hồ sơ">
                {profileApiError}
              </AlertBanner>
            )}

            {loadingProfile ? (
              <p className="field-hint" aria-busy="true">
                Đang tải thông tin hồ sơ bệnh nhân...
              </p>
            ) : (
              <form className="form-stack" onSubmit={handleSaveProfile} noValidate>
                <div className="profile-two-cols">
                  <div className="form-field">
                    <label htmlFor="profile-fullname" className="form-label">
                      Họ và tên <span className="form-required">*</span>
                    </label>
                    <input
                      id="profile-fullname"
                      type="text"
                      className={`form-input ${profileErrors.fullName ? 'is-invalid' : ''}`}
                      value={formValues.fullName}
                      onChange={(e) => updateField('fullName', e.target.value)}
                      disabled={savingProfile}
                    />
                    {profileErrors.fullName && (
                      <p className="field-error" role="alert">
                        {profileErrors.fullName}
                      </p>
                    )}
                  </div>

                  <div className="form-field">
                    <label htmlFor="profile-phone" className="form-label">
                      Số điện thoại <span className="form-required">*</span>
                    </label>
                    <input
                      id="profile-phone"
                      type="tel"
                      className={`form-input ${profileErrors.phone ? 'is-invalid' : ''}`}
                      value={formValues.phone}
                      onChange={(e) => updateField('phone', e.target.value)}
                      disabled={savingProfile}
                    />
                    {profileErrors.phone && (
                      <p className="field-error" role="alert">
                        {profileErrors.phone}
                      </p>
                    )}
                  </div>
                </div>

                <div className="profile-three-cols">
                  <div className="form-field">
                    <label htmlFor="profile-dob" className="form-label">
                      Ngày sinh
                    </label>
                    <input
                      id="profile-dob"
                      type="date"
                      className={`form-input ${profileErrors.dateOfBirth ? 'is-invalid' : ''}`}
                      value={formValues.dateOfBirth}
                      onChange={(e) => updateField('dateOfBirth', e.target.value)}
                      disabled={savingProfile}
                    />
                    {profileErrors.dateOfBirth && (
                      <p className="field-error" role="alert">
                        {profileErrors.dateOfBirth}
                      </p>
                    )}
                  </div>

                  <div className="form-field">
                    <label htmlFor="profile-gender" className="form-label">
                      Giới tính
                    </label>
                    <select
                      id="profile-gender"
                      className="form-input"
                      value={formValues.gender}
                      onChange={(e) => updateField('gender', e.target.value as Gender)}
                      disabled={savingProfile}
                    >
                      {GENDER_OPTIONS.map((opt) => (
                        <option key={opt.value} value={opt.value}>
                          {opt.label}
                        </option>
                      ))}
                    </select>
                  </div>

                  <div className="form-field">
                    <label htmlFor="profile-bloodtype" className="form-label">
                      Nhóm máu
                    </label>
                    <select
                      id="profile-bloodtype"
                      className="form-input"
                      value={formValues.bloodType}
                      onChange={(e) => updateField('bloodType', e.target.value as BloodType)}
                      disabled={savingProfile}
                    >
                      {BLOOD_TYPES.map((opt) => (
                        <option key={opt.value} value={opt.value}>
                          {opt.label}
                        </option>
                      ))}
                    </select>
                  </div>
                </div>

                <div className="form-field">
                  <label htmlFor="profile-address" className="form-label">
                    Địa chỉ liên hệ
                  </label>
                  <input
                    id="profile-address"
                    type="text"
                    maxLength={255}
                    className={`form-input ${profileErrors.address ? 'is-invalid' : ''}`}
                    placeholder="Số nhà, đường, phường/xã, quận/huyện, tỉnh/thành phố"
                    value={formValues.address}
                    onChange={(e) => updateField('address', e.target.value)}
                    disabled={savingProfile}
                  />
                  {profileErrors.address && (
                    <p className="field-error" role="alert">
                      {profileErrors.address}
                    </p>
                  )}
                </div>

                <div className="form-field">
                  <label htmlFor="profile-allergies" className="form-label">
                    Tiền sử dị ứng (Thuốc, thức ăn, hóa chất...)
                  </label>
                  <textarea
                    id="profile-allergies"
                    rows={3}
                    maxLength={1000}
                    className={`form-input ${profileErrors.allergies ? 'is-invalid' : ''}`}
                    placeholder="Ví dụ: Dị ứng Penicillin (nổi mề đay), dị ứng hải sản..."
                    value={formValues.allergies}
                    onChange={(e) => updateField('allergies', e.target.value)}
                    disabled={savingProfile}
                  />
                  {profileErrors.allergies && (
                    <p className="field-error" role="alert">
                      {profileErrors.allergies}
                    </p>
                  )}
                </div>

                <div className="form-field">
                  <label htmlFor="profile-chronic" className="form-label">
                    Bệnh lý nền / Tiền sử mạn tính
                  </label>
                  <textarea
                    id="profile-chronic"
                    rows={3}
                    maxLength={1000}
                    className={`form-input ${profileErrors.chronicConditions ? 'is-invalid' : ''}`}
                    placeholder="Ví dụ: Tăng huyết áp độ 1, Đái tháo đường type 2, Hen phế quản..."
                    value={formValues.chronicConditions}
                    onChange={(e) => updateField('chronicConditions', e.target.value)}
                    disabled={savingProfile}
                  />
                  {profileErrors.chronicConditions && (
                    <p className="field-error" role="alert">
                      {profileErrors.chronicConditions}
                    </p>
                  )}
                </div>

                <div className="profile-two-cols">
                  <div className="form-field">
                    <label htmlFor="profile-emergency-name" className="form-label">
                      Người liên hệ khẩn cấp
                    </label>
                    <input
                      id="profile-emergency-name"
                      type="text"
                      maxLength={100}
                      className={`form-input ${profileErrors.emergencyContactName ? 'is-invalid' : ''}`}
                      placeholder="Họ tên người thân"
                      value={formValues.emergencyContactName}
                      onChange={(e) => updateField('emergencyContactName', e.target.value)}
                      disabled={savingProfile}
                    />
                    {profileErrors.emergencyContactName && (
                      <p className="field-error" role="alert">
                        {profileErrors.emergencyContactName}
                      </p>
                    )}
                  </div>

                  <div className="form-field">
                    <label htmlFor="profile-emergency-phone" className="form-label">
                      SĐT liên hệ khẩn cấp
                    </label>
                    <input
                      id="profile-emergency-phone"
                      type="tel"
                      className={`form-input ${profileErrors.emergencyContactPhone ? 'is-invalid' : ''}`}
                      placeholder="09xxxxxxxx"
                      value={formValues.emergencyContactPhone}
                      onChange={(e) => updateField('emergencyContactPhone', e.target.value)}
                      disabled={savingProfile}
                    />
                    {profileErrors.emergencyContactPhone && (
                      <p className="field-error" role="alert">
                        {profileErrors.emergencyContactPhone}
                      </p>
                    )}
                  </div>
                </div>

                <div className="ai-form-actions">
                  <button type="submit" className="btn btn-primary" disabled={savingProfile}>
                    <Save size={16} aria-hidden="true" />
                    <span>{savingProfile ? 'Đang lưu hồ sơ...' : 'Lưu thay đổi hồ sơ'}</span>
                  </button>
                  <button
                    type="button"
                    className="btn btn-secondary"
                    onClick={handleRestoreProfile}
                    disabled={savingProfile || !initialProfile}
                  >
                    <RotateCcw size={15} aria-hidden="true" />
                    <span>Khôi phục ban đầu</span>
                  </button>
                </div>
              </form>
            )}
          </section>
        )}

        {/* Cột phải: Đổi mật khẩu tài khoản (FR-AUTH-05 A1 — áp dụng cho cả 4 vai trò) */}
        <section className="card" aria-labelledby="change-password-heading">
          <h2 id="change-password-heading" className="section-title">
            <KeyRound size={18} aria-hidden="true" /> Đổi mật khẩu bảo mật
          </h2>
          <p className="section-subtitle">
            Tuân thủ quy chuẩn mật khẩu mạnh BR-02 (8–64 ký tự, gồm chữ hoa, chữ thường, chữ số và ký
            tự đặc biệt).
          </p>

          {pwdSuccess && (
            <AlertBanner variant="success" title="Cập nhật mật khẩu thành công">
              <div style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
                <span>{pwdSuccess}</span>
                <div>
                  <button
                    type="button"
                    className="btn btn-secondary btn-sm"
                    onClick={async () => {
                      await logout();
                      navigate('/auth/login', { replace: true });
                    }}
                  >
                    Đăng nhập lại ngay
                  </button>
                </div>
              </div>
            </AlertBanner>
          )}

          {pwdApiError && (
            <AlertBanner variant="error" title="Không thể đổi mật khẩu">
              {pwdApiError}
            </AlertBanner>
          )}

          <form className="form-stack" onSubmit={handleChangePassword} noValidate>
            <div className="form-field">
              <label htmlFor="pwd-current" className="form-label">
                Mật khẩu hiện tại <span className="form-required">*</span>
              </label>
              <div className="input-wrapper">
                <input
                  id="pwd-current"
                  type={showPasswords ? 'text' : 'password'}
                  className={`form-input has-trailing ${pwdErrors.currentPassword ? 'is-invalid' : ''}`}
                  value={currentPassword}
                  onChange={(e) => {
                    setCurrentPassword(e.target.value);
                    if (pwdErrors.currentPassword) {
                      setPwdErrors((prev) => ({ ...prev, currentPassword: '' }));
                    }
                  }}
                  disabled={changingPwd}
                />
                <button
                  type="button"
                  className="input-trailing-btn"
                  aria-label={showPasswords ? 'Ẩn mật khẩu' : 'Hiện mật khẩu'}
                  onClick={() => setShowPasswords((prev) => !prev)}
                >
                  {showPasswords ? <EyeOff size={17} /> : <Eye size={17} />}
                </button>
              </div>
              {pwdErrors.currentPassword && (
                <p className="field-error" role="alert">
                  {pwdErrors.currentPassword}
                </p>
              )}
            </div>

            <div className="form-field">
              <label htmlFor="pwd-new" className="form-label">
                Mật khẩu mới <span className="form-required">*</span>
              </label>
              <input
                id="pwd-new"
                type={showPasswords ? 'text' : 'password'}
                className={`form-input ${pwdErrors.newPassword ? 'is-invalid' : ''}`}
                value={newPassword}
                onChange={(e) => {
                  setNewPassword(e.target.value);
                  if (pwdErrors.newPassword) {
                    setPwdErrors((prev) => ({ ...prev, newPassword: '' }));
                  }
                }}
                disabled={changingPwd}
              />
              {pwdErrors.newPassword && (
                <p className="field-error" role="alert">
                  {pwdErrors.newPassword}
                </p>
              )}

              <div className="password-rules" aria-label="Tiêu chuẩn mật khẩu mạnh">
                <span className={`password-rule-item ${passwordRules.minLength ? 'is-valid' : ''}`}>
                  <CheckCircle2 size={13} /> 8–64 ký tự
                </span>
                <span
                  className={`password-rule-item ${passwordRules.hasUppercase ? 'is-valid' : ''}`}
                >
                  <CheckCircle2 size={13} /> Có chữ in hoa (A–Z)
                </span>
                <span
                  className={`password-rule-item ${passwordRules.hasLowercase ? 'is-valid' : ''}`}
                >
                  <CheckCircle2 size={13} /> Có chữ thường (a–z)
                </span>
                <span className={`password-rule-item ${passwordRules.hasDigit ? 'is-valid' : ''}`}>
                  <CheckCircle2 size={13} /> Có chữ số (0–9)
                </span>
                <span
                  className={`password-rule-item ${passwordRules.hasSpecialChar ? 'is-valid' : ''}`}
                >
                  <CheckCircle2 size={13} /> Có ký tự đặc biệt
                </span>
              </div>
            </div>

            <div className="form-field">
              <label htmlFor="pwd-confirm" className="form-label">
                Xác nhận mật khẩu mới <span className="form-required">*</span>
              </label>
              <input
                id="pwd-confirm"
                type={showPasswords ? 'text' : 'password'}
                className={`form-input ${pwdErrors.confirmPassword ? 'is-invalid' : ''}`}
                value={confirmPassword}
                onChange={(e) => {
                  setConfirmPassword(e.target.value);
                  if (pwdErrors.confirmPassword) {
                    setPwdErrors((prev) => ({ ...prev, confirmPassword: '' }));
                  }
                }}
                disabled={changingPwd}
              />
              {pwdErrors.confirmPassword && (
                <p className="field-error" role="alert">
                  {pwdErrors.confirmPassword}
                </p>
              )}
            </div>

            <div>
              <button type="submit" className="btn btn-primary" disabled={changingPwd}>
                <KeyRound size={16} aria-hidden="true" />
                <span>{changingPwd ? 'Đang cập nhật...' : 'Cập nhật mật khẩu'}</span>
              </button>
            </div>
          </form>
        </section>
      </div>
    </div>
  );
}
