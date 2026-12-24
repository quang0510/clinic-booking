package com.clinic.booking.dto.emr;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record PrescriptionItemRequest(
        @NotBlank(message = "Tên thuốc không được để trống.")
        @Size(min = 2, max = 150, message = "Tên thuốc phải từ 2 đến 150 ký tự.")
        String medicineName,

        @NotBlank(message = "Liều dùng không được để trống.")
        @Size(min = 1, max = 100, message = "Liều dùng phải từ 1 đến 100 ký tự.")
        String dosage,

        @NotBlank(message = "Tần suất sử dụng không được để trống.")
        @Size(min = 1, max = 100, message = "Tần suất sử dụng phải từ 1 đến 100 ký tự.")
        String frequency,

        @NotNull(message = "Số ngày dùng thuốc không được để trống.")
        @Min(value = 1, message = "Số ngày dùng thuốc phải từ 1 đến 180 ngày.")
        @Max(value = 180, message = "Số ngày dùng thuốc phải từ 1 đến 180 ngày.")
        Integer durationDays,

        @Size(max = 300, message = "Hướng dẫn sử dụng tối đa 300 ký tự.")
        String instructions
) {
}
