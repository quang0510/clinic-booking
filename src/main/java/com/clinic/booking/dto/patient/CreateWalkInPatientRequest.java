package com.clinic.booking.dto.patient;

import com.clinic.booking.entity.Gender;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

/**
 * DTO tạo mới hồ sơ bệnh nhân walk-in / đặt qua điện thoại (FR-PAT-02).
 */
public record CreateWalkInPatientRequest(
        @NotBlank(message = "Họ và tên không được để trống.")
        @Size(min = 2, max = 100, message = "Họ và tên phải từ 2 đến 100 ký tự.")
        String fullName,

        @NotBlank(message = "Số điện thoại không được để trống.")
        @Pattern(
                regexp = "^(0|\\+84)[35789][0-9]{8}$",
                message = "Số điện thoại không đúng định dạng Việt Nam (VD: 0912345678 hoặc +84912345678)."
        )
        String phone,

        @NotNull(message = "Ngày sinh không được để trống.")
        LocalDate dateOfBirth,

        @NotNull(message = "Giới tính không được để trống.")
        Gender gender,

        @Email(message = "Địa chỉ email không đúng định dạng.")
        @Size(max = 150, message = "Email tối đa 150 ký tự.")
        String email,

        @Size(max = 255, message = "Địa chỉ tối đa 255 ký tự.")
        String address,

        @Size(max = 100, message = "Tên người liên hệ khẩn cấp tối đa 100 ký tự.")
        String emergencyContactName,

        @Pattern(
                regexp = "^$|^(0|\\+84)[35789][0-9]{8}$",
                message = "Số điện thoại liên hệ khẩn cấp không đúng định dạng Việt Nam."
        )
        String emergencyContactPhone
) {
}
