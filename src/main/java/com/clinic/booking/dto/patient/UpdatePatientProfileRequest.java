package com.clinic.booking.dto.patient;

import com.clinic.booking.entity.Gender;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

public record UpdatePatientProfileRequest(
        @NotBlank(message = "Họ tên không được để trống.")
        @Size(min = 2, max = 100, message = "Họ tên phải có độ dài từ 2 đến 100 ký tự.")
        String fullName,

        @NotBlank(message = "Số điện thoại không được để trống.")
        @Pattern(
                regexp = "^(0|\\+84)[35789][0-9]{8}$",
                message = "Số điện thoại phải đúng định dạng Việt Nam (bắt đầu bằng 0 hoặc +84)."
        )
        String phone,

        LocalDate dateOfBirth,

        Gender gender,

        @Size(max = 255, message = "Địa chỉ không được vượt quá 255 ký tự.")
        String address,

        @Pattern(
                regexp = "^$|^(A\\+|A-|B\\+|B-|AB\\+|AB-|O\\+|O-|UNKNOWN)$",
                message = "Nhóm máu không hợp lệ (chấp nhận A+, A-, B+, B-, AB+, AB-, O+, O-, UNKNOWN)."
        )
        String bloodType,

        @Size(max = 1000, message = "Thông tin dị ứng không được vượt quá 1000 ký tự.")
        String allergies,

        @Size(max = 1000, message = "Thông tin bệnh lý nền không được vượt quá 1000 ký tự.")
        String chronicConditions,

        @Size(max = 100, message = "Tên người liên hệ khẩn cấp không được vượt quá 100 ký tự.")
        String emergencyContactName,

        @Pattern(
                regexp = "^$|^(0|\\+84)[35789][0-9]{8}$",
                message = "Số điện thoại liên hệ khẩn cấp phải đúng định dạng Việt Nam (bắt đầu bằng 0 hoặc +84)."
        )
        String emergencyContactPhone
) {
}
