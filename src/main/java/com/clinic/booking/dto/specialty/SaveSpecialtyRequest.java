package com.clinic.booking.dto.specialty;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record SaveSpecialtyRequest(
        @NotBlank(message = "Mã chuyên khoa không được để trống.")
        @Size(min = 2, max = 50, message = "Mã chuyên khoa phải từ 2 đến 50 ký tự.")
        @Pattern(
                regexp = "^[A-Z0-9_]+$",
                message = "Mã chuyên khoa chỉ được gồm chữ in hoa, chữ số và dấu gạch dưới (^[A-Z0-9_]+$)."
        )
        String code,

        @NotBlank(message = "Tên chuyên khoa không được để trống.")
        @Size(min = 2, max = 100, message = "Tên chuyên khoa phải từ 2 đến 100 ký tự.")
        String name,

        @NotBlank(message = "Mô tả phạm vi khám không được để trống.")
        @Size(min = 10, max = 1000, message = "Mô tả chuyên khoa phải từ 10 đến 1000 ký tự.")
        String description,

        Boolean isActive
) {
}
