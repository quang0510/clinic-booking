import type {
  CreateAdminDoctorLeavePayload,
  CreateDoctorSchedulePayload,
  CreateStaffUserPayload,
  SaveDoctorProfilePayload,
  SaveSpecialtyPayload,
} from '../types/admin';
import type { SpecialtySuggestionRequest } from '../types/ai';
import type { LoginRequest, RegisterRequest } from '../types/auth';
import type {
  CreateDoctorLeaveRequest,
  SaveMedicalRecordRequest,
} from '../types/doctor';
import type { ChangePasswordPayload, UpdatePatientProfileRequest } from '../types/patient';
import type {
  CreateWalkInPatientRequest,
  UpdateAdminPatientRequest,
} from '../types/receptionist';
import { getClinicDateISO } from './dateTime';

export const EMAIL_REGEX = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;
export const VN_PHONE_REGEX = /^(0|\+84)[35789][0-9]{8}$/;
export const STRONG_PASSWORD_REGEX =
  /^(?=.*[a-z])(?=.*[A-Z])(?=.*\d)(?=.*[^A-Za-z0-9\s]).{8,64}$/;
export const SPECIALTY_CODE_REGEX = /^[A-Z0-9_]+$/;

export interface PasswordRuleStatus {
  minLength: boolean;
  hasUppercase: boolean;
  hasLowercase: boolean;
  hasDigit: boolean;
  hasSpecialChar: boolean;
}

export function evaluatePasswordRules(password: string): PasswordRuleStatus {
  return {
    minLength: password.length >= 8 && password.length <= 64,
    hasUppercase: /[A-Z]/.test(password),
    hasLowercase: /[a-z]/.test(password),
    hasDigit: /\d/.test(password),
    hasSpecialChar: /[^A-Za-z0-9\s]/.test(password),
  };
}

export function validateLoginForm(values: LoginRequest): Record<string, string> {
  const errors: Record<string, string> = {};
  const email = values.email.trim();

  if (!email) {
    errors.email = 'Email không được để trống.';
  } else if (!EMAIL_REGEX.test(email)) {
    errors.email = 'Email không đúng định dạng.';
  }

  if (!values.password) {
    errors.password = 'Mật khẩu không được để trống.';
  }

  return errors;
}

export function validateRegisterForm(values: RegisterRequest): Record<string, string> {
  const errors: Record<string, string> = {};
  const fullName = values.fullName.trim();
  const email = values.email.trim();
  const phone = values.phone.trim();

  if (!fullName) {
    errors.fullName = 'Họ tên không được để trống.';
  } else if (fullName.length < 2 || fullName.length > 100) {
    errors.fullName = 'Họ tên phải có độ dài từ 2 đến 100 ký tự.';
  }

  if (!email) {
    errors.email = 'Email không được để trống.';
  } else if (!EMAIL_REGEX.test(email)) {
    errors.email = 'Email không đúng định dạng.';
  } else if (email.length > 150) {
    errors.email = 'Email không được vượt quá 150 ký tự.';
  }

  if (!phone) {
    errors.phone = 'Số điện thoại không được để trống.';
  } else if (!VN_PHONE_REGEX.test(phone)) {
    errors.phone = 'Số điện thoại phải đúng định dạng Việt Nam (bắt đầu bằng 0 hoặc +84).';
  }

  if (!values.password) {
    errors.password = 'Mật khẩu không được để trống.';
  } else if (!STRONG_PASSWORD_REGEX.test(values.password)) {
    errors.password =
      'Mật khẩu dài 8–64 ký tự, gồm ít nhất 1 chữ hoa, 1 chữ thường, 1 chữ số và 1 ký tự đặc biệt.';
  }

  if (!values.confirmPassword) {
    errors.confirmPassword = 'Xác nhận mật khẩu không được để trống.';
  } else if (values.confirmPassword !== values.password) {
    errors.confirmPassword = 'Mật khẩu xác nhận không khớp.';
  }

  if (!values.acceptTerms) {
    errors.acceptTerms = 'Bạn phải đồng ý với chính sách bảo mật dữ liệu y tế.';
  }

  return errors;
}

export function validateSymptomSuggestionForm(
  values: SpecialtySuggestionRequest,
): Record<string, string> {
  const errors: Record<string, string> = {};
  const trimmedSymptoms = values.symptoms.trim();
  const hasMeaningfulLetters = /[\p{L}\p{N}]/u.test(trimmedSymptoms);

  if (!trimmedSymptoms) {
    errors.symptoms = 'Vui lòng nhập mô tả triệu chứng của bạn.';
  } else if (!hasMeaningfulLetters) {
    errors.symptoms = 'Mô tả triệu chứng không được chỉ chứa ký tự đặc biệt.';
  } else if (trimmedSymptoms.length < 10) {
    errors.symptoms = 'Mô tả triệu chứng cần ít nhất 10 ký tự để AI phân tích chính xác hơn.';
  } else if (trimmedSymptoms.length > 1000) {
    errors.symptoms = 'Mô tả triệu chứng không được vượt quá 1000 ký tự.';
  }

  const trimmedDuration = values.duration?.trim() ?? '';
  if (trimmedDuration.length > 100) {
    errors.duration = 'Thời gian khởi phát không được vượt quá 100 ký tự.';
  }

  return errors;
}

export function validateCancelReason(reason: string): string | null {
  const trimmed = reason.trim();
  if (!trimmed) {
    return 'Vui lòng nhập lý do hủy lịch khám.';
  }
  if (trimmed.length < 5) {
    return 'Lý do hủy lịch cần tối thiểu 5 ký tự.';
  }
  if (trimmed.length > 500) {
    return 'Lý do hủy lịch không được vượt quá 500 ký tự.';
  }
  return null;
}

export function validatePatientProfileForm(
  values: UpdatePatientProfileRequest,
  todayISO = getClinicDateISO(0),
): Record<string, string> {
  const errors: Record<string, string> = {};
  const fullName = values.fullName.trim();
  const phone = values.phone.trim();
  const dob = values.dateOfBirth.trim();
  const emergencyPhone = values.emergencyContactPhone.trim();

  if (!fullName) {
    errors.fullName = 'Họ tên không được để trống.';
  } else if (fullName.length < 2 || fullName.length > 100) {
    errors.fullName = 'Họ tên phải có độ dài từ 2 đến 100 ký tự.';
  }

  if (!phone) {
    errors.phone = 'Số điện thoại không được để trống.';
  } else if (!VN_PHONE_REGEX.test(phone)) {
    errors.phone = 'Số điện thoại phải đúng định dạng Việt Nam (bắt đầu bằng 0 hoặc +84).';
  }

  if (dob) {
    const yearNum = Number(dob.slice(0, 4));
    if (dob >= todayISO) {
      errors.dateOfBirth = 'Ngày sinh phải nhỏ hơn ngày hiện tại.';
    } else if (!Number.isFinite(yearNum) || yearNum < 1900) {
      errors.dateOfBirth = 'Năm sinh không hợp lệ (phải từ năm 1900 trở đi).';
    }
  }

  if (values.address.trim().length > 255) {
    errors.address = 'Địa chỉ không được vượt quá 255 ký tự.';
  }

  if (values.allergies.trim().length > 1000) {
    errors.allergies = 'Tiền sử dị ứng không được vượt quá 1000 ký tự.';
  }

  if (values.chronicConditions.trim().length > 1000) {
    errors.chronicConditions = 'Bệnh lý nền không được vượt quá 1000 ký tự.';
  }

  if (values.emergencyContactName.trim().length > 100) {
    errors.emergencyContactName = 'Tên người liên hệ khẩn cấp không được vượt quá 100 ký tự.';
  }

  if (emergencyPhone && !VN_PHONE_REGEX.test(emergencyPhone)) {
    errors.emergencyContactPhone =
      'Số điện thoại liên hệ khẩn cấp phải đúng định dạng Việt Nam.';
  }

  return errors;
}

export function validateChangePasswordForm(
  values: ChangePasswordPayload,
): Record<string, string> {
  const errors: Record<string, string> = {};

  if (!values.currentPassword) {
    errors.currentPassword = 'Mật khẩu hiện tại không được để trống.';
  }

  if (!values.newPassword) {
    errors.newPassword = 'Mật khẩu mới không được để trống.';
  } else if (!STRONG_PASSWORD_REGEX.test(values.newPassword)) {
    errors.newPassword =
      'Mật khẩu mới dài 8–64 ký tự, gồm ít nhất 1 chữ hoa, 1 chữ thường, 1 chữ số và 1 ký tự đặc biệt.';
  } else if (values.currentPassword && values.newPassword === values.currentPassword) {
    errors.newPassword = 'Mật khẩu mới phải khác mật khẩu hiện tại.';
  }

  if (!values.confirmPassword) {
    errors.confirmPassword = 'Xác nhận mật khẩu mới không được để trống.';
  } else if (values.confirmPassword !== values.newPassword) {
    errors.confirmPassword = 'Mật khẩu xác nhận không khớp.';
  }

  return errors;
}

export function validateRejectReason(reason: string): string | null {
  const trimmed = reason.trim();
  if (!trimmed) {
    return 'Vui lòng nhập lý do từ chối lịch khám.';
  }
  if (trimmed.length < 5) {
    return 'Lý do từ chối cần tối thiểu 5 ký tự.';
  }
  if (trimmed.length > 500) {
    return 'Lý do từ chối không được vượt quá 500 ký tự.';
  }
  return null;
}

export function validateCheckInNote(note: string): string | null {
  const trimmed = note.trim();
  if (trimmed.length > 255) {
    return 'Ghi chú Check-in không được vượt quá 255 ký tự.';
  }
  return null;
}

export function validateWalkInPatientForm(
  values: CreateWalkInPatientRequest,
  todayISO = getClinicDateISO(0),
): Record<string, string> {
  const errors: Record<string, string> = {};
  const fullName = values.fullName.trim();
  const phone = values.phone.trim();
  const dob = values.dateOfBirth.trim();
  const email = values.email?.trim() ?? '';
  const address = values.address?.trim() ?? '';

  if (!fullName) {
    errors.fullName = 'Họ tên bệnh nhân không được để trống.';
  } else if (fullName.length < 2 || fullName.length > 100) {
    errors.fullName = 'Họ tên bệnh nhân phải có độ dài từ 2 đến 100 ký tự.';
  }

  if (!phone) {
    errors.phone = 'Số điện thoại không được để trống.';
  } else if (!VN_PHONE_REGEX.test(phone)) {
    errors.phone = 'Số điện thoại phải đúng định dạng Việt Nam (bắt đầu bằng 0 hoặc +84).';
  }

  if (!dob) {
    errors.dateOfBirth = 'Ngày sinh không được để trống.';
  } else {
    const yearNum = Number(dob.slice(0, 4));
    if (dob >= todayISO) {
      errors.dateOfBirth = 'Ngày sinh phải nhỏ hơn ngày hiện tại.';
    } else if (!Number.isFinite(yearNum) || yearNum < 1900) {
      errors.dateOfBirth = 'Năm sinh không hợp lệ (phải từ năm 1900 trở đi).';
    }
  }

  if (!values.gender) {
    errors.gender = 'Vui lòng chọn giới tính.';
  }

  if (email) {
    if (!EMAIL_REGEX.test(email)) {
      errors.email = 'Email không đúng định dạng.';
    } else if (email.length > 150) {
      errors.email = 'Email không được vượt quá 150 ký tự.';
    }
  }

  if (address.length > 255) {
    errors.address = 'Địa chỉ không được vượt quá 255 ký tự.';
  }

  return errors;
}

export function validateUpdateAdminPatientForm(
  values: UpdateAdminPatientRequest,
  todayISO = getClinicDateISO(0),
): Record<string, string> {
  const errors: Record<string, string> = {};
  const fullName = values.fullName.trim();
  const phone = values.phone.trim();
  const dob = values.dateOfBirth?.trim() ?? '';
  const address = values.address?.trim() ?? '';

  if (!fullName) {
    errors.fullName = 'Họ tên bệnh nhân không được để trống.';
  } else if (fullName.length < 2 || fullName.length > 100) {
    errors.fullName = 'Họ tên bệnh nhân phải có độ dài từ 2 đến 100 ký tự.';
  }

  if (!phone) {
    errors.phone = 'Số điện thoại không được để trống.';
  } else if (!VN_PHONE_REGEX.test(phone)) {
    errors.phone = 'Số điện thoại phải đúng định dạng Việt Nam (bắt đầu bằng 0 hoặc +84).';
  }

  if (dob) {
    const yearNum = Number(dob.slice(0, 4));
    if (dob >= todayISO) {
      errors.dateOfBirth = 'Ngày sinh phải nhỏ hơn ngày hiện tại.';
    } else if (!Number.isFinite(yearNum) || yearNum < 1900) {
      errors.dateOfBirth = 'Năm sinh không hợp lệ (phải từ năm 1900 trở đi).';
    }
  }

  if (address.length > 255) {
    errors.address = 'Địa chỉ không được vượt quá 255 ký tự.';
  }

  return errors;
}

export function validateMedicalRecordForm(
  values: SaveMedicalRecordRequest,
  visitDateISO = getClinicDateISO(0),
): Record<string, string> {
  const errors: Record<string, string> = {};
  const chiefComplaint = values.chiefComplaint.trim();
  const diagnosis = values.diagnosis.trim();
  const icd10Code = values.icd10Code?.trim() ?? '';
  const labResults = values.labResults?.trim() ?? '';
  const doctorNotes = values.doctorNotes?.trim() ?? '';
  const followUpDate = values.followUpDate?.trim() ?? '';

  if (!chiefComplaint || chiefComplaint.length < 5 || chiefComplaint.length > 2000) {
    errors.chiefComplaint = 'Triệu chứng lâm sàng phải có từ 5 đến 2000 ký tự.';
  }

  if (!diagnosis || diagnosis.length < 3 || diagnosis.length > 1000) {
    errors.diagnosis = 'Chẩn đoán phải có từ 3 đến 1000 ký tự.';
  }

  if (icd10Code.length > 20) {
    errors.icd10Code = 'Mã ICD-10 không được vượt quá 20 ký tự.';
  }

  if (labResults.length > 3000) {
    errors.labResults = 'Kết quả cận lâm sàng không được vượt quá 3000 ký tự.';
  }

  if (doctorNotes.length > 2000) {
    errors.doctorNotes = 'Lời dặn / ghi chú bác sĩ không được vượt quá 2000 ký tự.';
  }

  if (followUpDate && followUpDate <= visitDateISO) {
    errors.followUpDate = 'Ngày hẹn tái khám phải lớn hơn ngày khám.';
  }

  values.prescriptions.forEach((item, index) => {
    const medName = item.medicineName.trim();
    const dosage = item.dosage.trim();
    const frequency = item.frequency.trim();
    const duration = Number(item.durationDays);
    const instructions = item.instructions?.trim() ?? '';

    if (medName.length < 2 || medName.length > 150) {
      errors[`prescription_${index}_medicineName`] =
        'Tên thuốc phải có từ 2 đến 150 ký tự.';
    }

    if (dosage.length < 1 || dosage.length > 100) {
      errors[`prescription_${index}_dosage`] =
        'Liều lượng phải có từ 1 đến 100 ký tự.';
    }

    if (frequency.length < 1 || frequency.length > 100) {
      errors[`prescription_${index}_frequency`] =
        'Tần suất dùng phải có từ 1 đến 100 ký tự.';
    }

    if (!Number.isInteger(duration) || duration < 1 || duration > 180) {
      errors[`prescription_${index}_durationDays`] =
        'Số ngày dùng thuốc phải từ 1 đến 180 ngày.';
    }

    if (instructions.length > 300) {
      errors[`prescription_${index}_instructions`] =
        'Hướng dẫn sử dụng không được vượt quá 300 ký tự.';
    }
  });

  return errors;
}

export function validateAddendumForm(addendumNotes: string): string | null {
  const trimmed = addendumNotes.trim();
  if (!trimmed) {
    return 'Vui lòng nhập nội dung ghi chú bổ sung.';
  }
  if (trimmed.length < 5) {
    return 'Ghi chú bổ sung cần tối thiểu 5 ký tự.';
  }
  if (trimmed.length > 2000) {
    return 'Ghi chú bổ sung không được vượt quá 2000 ký tự.';
  }
  return null;
}

export function validateDoctorLeaveForm(
  values: CreateDoctorLeaveRequest,
  nowDateTimeISO = `${getClinicDateISO(0)}T00:00`,
): Record<string, string> {
  const errors: Record<string, string> = {};
  const start = values.startDateTime.trim();
  const end = values.endDateTime.trim();
  const reason = values.reason.trim();

  if (!start) {
    errors.startDateTime = 'Vui lòng chọn thời gian bắt đầu nghỉ.';
  }

  if (!end) {
    errors.endDateTime = 'Vui lòng chọn thời gian kết thúc nghỉ.';
  } else if (start && end <= start) {
    errors.endDateTime = 'Thời gian kết thúc phải lớn hơn thời gian bắt đầu.';
  } else if (end <= nowDateTimeISO) {
    errors.endDateTime = 'Thời gian nghỉ không được nằm hoàn toàn trong quá khứ.';
  }

  if (!reason || reason.length < 5 || reason.length > 500) {
    errors.reason = 'Lý do xin nghỉ phải có từ 5 đến 500 ký tự.';
  }

  return errors;
}

const GENERIC_ALLERGY_STOPWORDS = new Set([
  'không',
  'chưa',
  'ghi',
  'nhận',
  'tiền',
  'thuốc',
  'nhóm',
  'kháng',
  'sinh',
  'phát',
  'ngứa',
  'mẩn',
  'nổi',
  'theo',
  'mùa',
]);

export function detectMedicationAllergyWarning(
  medicineName: string,
  allergiesText?: string | null,
): string | null {
  const med = medicineName.trim().toLowerCase();
  const allergyRaw = allergiesText?.trim().toLowerCase() ?? '';
  if (med.length < 3 || !allergyRaw || allergyRaw.includes('không ghi nhận')) {
    return null;
  }

  if (
    allergyRaw.includes('penicillin') &&
    ['penicillin', 'amoxicillin', 'ampicillin', 'augmentin'].some((beta) => med.includes(beta))
  ) {
    return `Cảnh báo: Tên thuốc có thể trùng với tiền sử dị ứng nhóm Penicillin (${allergiesText}).`;
  }

  const tokens = allergyRaw
    .split(/[^\p{L}\p{N}]+/u)
    .filter((token) => token.length >= 4 && !GENERIC_ALLERGY_STOPWORDS.has(token));

  const matched = tokens.find((token) => med.includes(token));
  if (matched) {
    return `Cảnh báo: Tên thuốc có thể trùng với tiền sử dị ứng (${matched}) của bệnh nhân.`;
  }

  return null;
}

const VALID_STAFF_ROLES = new Set(['DOCTOR', 'RECEPTIONIST', 'ADMIN']);
const VALID_SLOT_DURATIONS = new Set([15, 20, 30, 45, 60]);

export function parseTimeMinutes(timeText: string): number | null {
  const match = /^([01]\d|2[0-3]):([0-5]\d)/.exec(timeText.trim());
  if (!match) return null;
  return Number(match[1]) * 60 + Number(match[2]);
}

export function validateStaffUserForm(values: CreateStaffUserPayload): Record<string, string> {
  const errors: Record<string, string> = {};
  const fullName = values.fullName.trim();
  const email = values.email.trim();
  const phone = values.phone.trim();
  const password = values.password?.trim() ?? '';

  if (!fullName) {
    errors.fullName = 'Họ tên không được để trống.';
  } else if (fullName.length < 2 || fullName.length > 100) {
    errors.fullName = 'Họ tên phải có độ dài từ 2 đến 100 ký tự.';
  }

  if (!email) {
    errors.email = 'Email không được để trống.';
  } else if (!EMAIL_REGEX.test(email)) {
    errors.email = 'Email không đúng định dạng.';
  } else if (email.length > 150) {
    errors.email = 'Email không được vượt quá 150 ký tự.';
  }

  if (!phone) {
    errors.phone = 'Số điện thoại không được để trống.';
  } else if (!VN_PHONE_REGEX.test(phone)) {
    errors.phone = 'Số điện thoại phải đúng định dạng Việt Nam (bắt đầu bằng 0 hoặc +84).';
  }

  if (!values.role || !VALID_STAFF_ROLES.has(values.role)) {
    errors.role = 'Vui lòng chọn vai trò nhân sự hợp lệ (Bác sĩ, Lễ tân hoặc Quản trị viên).';
  }

  if (password && !STRONG_PASSWORD_REGEX.test(password)) {
    errors.password =
      'Mật khẩu dài 8–64 ký tự, gồm ít nhất 1 chữ hoa, 1 chữ thường, 1 chữ số và 1 ký tự đặc biệt.';
  }

  return errors;
}

export function validateSpecialtyForm(values: SaveSpecialtyPayload): Record<string, string> {
  const errors: Record<string, string> = {};
  const code = values.code.trim();
  const name = values.name.trim();
  const description = values.description.trim();

  if (!code) {
    errors.code = 'Mã chuyên khoa không được để trống.';
  } else if (code.length < 2 || code.length > 50 || !SPECIALTY_CODE_REGEX.test(code)) {
    errors.code = 'Mã chuyên khoa dài 2–50 ký tự, chỉ gồm chữ in hoa, số và dấu gạch dưới (A-Z, 0-9, _).';
  }

  if (!name) {
    errors.name = 'Tên chuyên khoa không được để trống.';
  } else if (name.length < 2 || name.length > 100) {
    errors.name = 'Tên chuyên khoa phải có độ dài từ 2 đến 100 ký tự.';
  }

  if (!description) {
    errors.description = 'Mô tả phạm vi khám không được để trống.';
  } else if (description.length < 10 || description.length > 1000) {
    errors.description = 'Mô tả phạm vi khám phải có từ 10 đến 1000 ký tự.';
  }

  return errors;
}

export function validateDoctorProfileForm(
  values: SaveDoctorProfilePayload,
): Record<string, string> {
  const errors: Record<string, string> = {};
  const title = values.title.trim();
  const licenseNumber = values.licenseNumber.trim();
  const roomNumber = values.roomNumber?.trim() ?? '';
  const bio = values.bio?.trim() ?? '';
  const exp = Number(values.yearsOfExperience);
  const fee = Number(values.consultationFee);

  if (!values.userId || values.userId <= 0) {
    errors.userId = 'Vui lòng chọn tài khoản Bác sĩ cần gắn hồ sơ.';
  }

  if (!values.specialtyId || values.specialtyId <= 0) {
    errors.specialtyId = 'Vui lòng chọn chuyên khoa đang hoạt động.';
  }

  if (!title || title.length < 2 || title.length > 50) {
    errors.title = 'Học vị / chức danh phải có từ 2 đến 50 ký tự.';
  }

  if (!licenseNumber || licenseNumber.length < 5 || licenseNumber.length > 50) {
    errors.licenseNumber = 'Số chứng chỉ hành nghề phải có từ 5 đến 50 ký tự.';
  }

  if (!Number.isInteger(exp) || exp < 0 || exp > 60) {
    errors.yearsOfExperience = 'Số năm kinh nghiệm phải là số nguyên từ 0 đến 60.';
  }

  if (!Number.isFinite(fee) || fee < 0) {
    errors.consultationFee = 'Phí khám tham khảo không được âm (≥ 0 VNĐ).';
  }

  if (roomNumber.length > 20) {
    errors.roomNumber = 'Phòng khám số không được vượt quá 20 ký tự.';
  }

  if (bio.length > 2000) {
    errors.bio = 'Giới thiệu chuyên môn không được vượt quá 2000 ký tự.';
  }

  return errors;
}

export function validateDoctorScheduleForm(
  values: CreateDoctorSchedulePayload,
  todayISO = getClinicDateISO(0),
): Record<string, string> {
  const errors: Record<string, string> = {};
  const mode = values.mode ?? 'SINGLE';
  const workDate = values.workDate.trim();
  const toDate = values.toDate?.trim() ?? '';
  const startMin = parseTimeMinutes(values.startTime);
  const endMin = parseTimeMinutes(values.endTime);
  const duration = Number(values.slotDurationMinutes);
  const maxPatients = Number(values.maxPatientsPerSlot);

  if (!values.doctorId || values.doctorId <= 0) {
    errors.doctorId = 'Vui lòng chọn bác sĩ cần xếp ca làm việc.';
  }

  if (!workDate) {
    errors.workDate = 'Vui lòng chọn ngày làm việc.';
  } else if (workDate < todayISO) {
    errors.workDate = 'Không được tạo ca làm việc cho ngày trong quá khứ.';
  }

  if (mode === 'RANGE') {
    if (!toDate) {
      errors.toDate = 'Vui lòng chọn ngày kết thúc khoảng lặp.';
    } else if (workDate && toDate < workDate) {
      errors.toDate = 'Ngày kết thúc không được nhỏ hơn ngày bắt đầu.';
    } else if (workDate) {
      const startMs = Date.parse(`${workDate}T00:00:00Z`);
      const endMs = Date.parse(`${toDate}T00:00:00Z`);
      if (Number.isFinite(startMs) && Number.isFinite(endMs)) {
        const diffDays = Math.round((endMs - startMs) / (24 * 60 * 60 * 1000));
        if (diffDays > 90) {
          errors.toDate = 'Khoảng ngày tạo lịch lặp tối đa 90 ngày.';
        }
      }
    }

    if (!values.daysOfWeek || values.daysOfWeek.length === 0) {
      errors.daysOfWeek = 'Vui lòng chọn ít nhất 1 thứ trong tuần để sinh ca lặp.';
    }
  }

  if (!VALID_SLOT_DURATIONS.has(duration)) {
    errors.slotDurationMinutes = 'Thời lượng mỗi slot phải thuộc 15, 20, 30, 45 hoặc 60 phút.';
  }

  if (startMin === null) {
    errors.startTime = 'Giờ bắt đầu ca không hợp lệ.';
  }

  if (endMin === null) {
    errors.endTime = 'Giờ kết thúc ca không hợp lệ.';
  } else if (startMin !== null) {
    if (endMin <= startMin) {
      errors.endTime = 'Giờ kết thúc ca phải lớn hơn giờ bắt đầu.';
    } else if (VALID_SLOT_DURATIONS.has(duration) && endMin - startMin < duration) {
      errors.endTime = `Tổng thời lượng ca làm việc phải tối thiểu ${duration} phút.`;
    }
  }

  if (!Number.isInteger(maxPatients) || maxPatients < 1 || maxPatients > 3) {
    errors.maxPatientsPerSlot = 'Số bệnh nhân tối đa mỗi slot phải từ 1 đến 3 (BR-07).';
  }

  return errors;
}

export function validateAdminDoctorLeaveForm(
  values: CreateAdminDoctorLeavePayload,
  nowDateTimeISO = `${getClinicDateISO(0)}T00:00`,
): Record<string, string> {
  const errors = validateDoctorLeaveForm(values, nowDateTimeISO);
  if (!values.doctorId || values.doctorId <= 0) {
    errors.doctorId = 'Vui lòng chọn bác sĩ áp dụng lịch nghỉ.';
  }
  return errors;
}

const ISO_DATE_ONLY_REGEX = /^\d{4}-\d{2}-\d{2}$/;

/**
 * Kiểm tra bộ lọc khoảng thời gian báo cáo (FR-RPT-01 E1):
 * - Bắt buộc nhập fromDate, toDate dạng YYYY-MM-DD
 * - fromDate <= toDate
 * - Khoảng thời gian không vượt quá 365 ngày
 */
export function validateReportFilter(fromDate: string, toDate: string): Record<string, string> {
  const errors: Record<string, string> = {};
  const from = fromDate.trim();
  const to = toDate.trim();

  if (!from || !ISO_DATE_ONLY_REGEX.test(from)) {
    errors.fromDate = 'Vui lòng chọn ngày bắt đầu hợp lệ.';
  }

  if (!to || !ISO_DATE_ONLY_REGEX.test(to)) {
    errors.toDate = 'Vui lòng chọn ngày kết thúc hợp lệ.';
  }

  if (!errors.fromDate && !errors.toDate) {
    const startMs = Date.parse(`${from}T00:00:00Z`);
    const endMs = Date.parse(`${to}T00:00:00Z`);

    if (Number.isNaN(startMs) || Number.isNaN(endMs)) {
      errors.toDate = 'Khoảng thời gian lọc không hợp lệ.';
    } else if (startMs > endMs) {
      errors.toDate = 'Ngày kết thúc phải lớn hơn hoặc bằng ngày bắt đầu (FR-RPT-01).';
    } else {
      const diffDays = Math.round((endMs - startMs) / (24 * 60 * 60 * 1000));
      if (diffDays > 365) {
        errors.toDate = 'Khoảng thời gian báo cáo tối đa là 365 ngày (FR-RPT-01).';
      }
    }
  }

  return errors;
}
