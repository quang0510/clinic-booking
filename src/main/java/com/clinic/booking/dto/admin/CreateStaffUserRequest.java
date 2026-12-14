package com.clinic.booking.dto.admin;

import com.clinic.booking.entity.Role;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record CreateStaffUserRequest(
        @NotBlank(message = "Họ tên không được để trống.")
        @Size(min = 2, max = 100, message = "Họ tên phải có độ dài từ 2 đến 100 ký tự.")
        String fullName,

        @NotBlank(message = "Email không được để trống.")
        @Email(message = "Email không đúng định dạng.")
        @Size(max = 150, message = "Email không được vượt quá 150 ký tự.")
        String email,

        @NotBlank(message = "Số điện thoại không được để trống.")
        @Pattern(
                regexp = "^(0|\\+84)[35789][0-9]{8}$",
                message = "Số điện thoại phải đúng định dạng Việt Nam (bắt đầu bằng 0 hoặc +84)."
        )
        String phone,

        @NotNull(message = "Vai trò không được để trống.")
        Role role,

        // Tùy chọn: nếu để trống, hệ thống tự sinh mật khẩu tạm thỏa BR-02 và gửi qua email
        String password
) {
}
