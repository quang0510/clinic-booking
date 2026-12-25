package com.clinic.booking.dto.auth;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record RegisterRequest(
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

        @NotBlank(message = "Mật khẩu không được để trống.")
        @Size(min = 8, max = 64, message = "Mật khẩu phải có độ dài từ 8 đến 64 ký tự.")
        @Pattern(
                regexp = "^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d)(?=.*[^A-Za-z0-9\\s]).{8,64}$",
                message = "Mật khẩu phải chứa ít nhất 1 chữ hoa, 1 chữ thường, 1 chữ số và 1 ký tự đặc biệt."
        )
        String password,

        @NotBlank(message = "Xác nhận mật khẩu không được để trống.")
        String confirmPassword,

        @NotNull(message = "Bạn phải đồng ý với chính sách bảo mật dữ liệu y tế.")
        @AssertTrue(message = "Bạn phải đồng ý với chính sách bảo mật dữ liệu y tế.")
        Boolean acceptTerms
) {
}
