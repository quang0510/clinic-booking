package com.clinic.booking.dto.doctor;

import com.clinic.booking.entity.DoctorStatus;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record SaveDoctorProfileRequest(
        @NotNull(message = "Tài khoản bác sĩ (userId) là bắt buộc.")
        Long userId,

        @NotNull(message = "Chuyên khoa (specialtyId) là bắt buộc.")
        Long specialtyId,

        @NotBlank(message = "Học vị / chức danh không được để trống.")
        @Size(min = 2, max = 50, message = "Học vị / chức danh phải từ 2 đến 50 ký tự.")
        String title,

        @NotBlank(message = "Số chứng chỉ hành nghề không được để trống.")
        @Size(min = 5, max = 50, message = "Số chứng chỉ hành nghề phải từ 5 đến 50 ký tự.")
        String licenseNumber,

        @NotNull(message = "Số năm kinh nghiệm là bắt buộc.")
        @Min(value = 0, message = "Số năm kinh nghiệm phải từ 0 đến 60.")
        @Max(value = 60, message = "Số năm kinh nghiệm phải từ 0 đến 60.")
        Integer yearsOfExperience,

        @NotNull(message = "Phí khám tham khảo là bắt buộc.")
        @DecimalMin(value = "0.00", message = "Phí khám tham khảo không được nhỏ hơn 0.")
        BigDecimal consultationFee,

        @Size(max = 20, message = "Số phòng khám không được vượt quá 20 ký tự.")
        String roomNumber,

        @Size(max = 2000, message = "Giới thiệu chuyên môn không được vượt quá 2000 ký tự.")
        String bio,

        @Size(max = 500, message = "Đường dẫn ảnh đại diện không được vượt quá 500 ký tự.")
        String avatarUrl,

        DoctorStatus status
) {
}
