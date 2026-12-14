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
  /^(?=.*[a-z])(?=.*[A-Z])(?=.*\d)(?=.*[^A-Za-z0-9]).{8,64}$/;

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
    hasSpecialChar: /[^A-Za-z0-9]/.test(password),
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
