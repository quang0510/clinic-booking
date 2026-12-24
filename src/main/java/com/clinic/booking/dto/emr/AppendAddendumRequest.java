package com.clinic.booking.dto.emr;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record AppendAddendumRequest(
        @NotBlank(message = "Nội dung ghi chú bổ sung (Addendum) không được để trống.")
        @Size(min = 5, max = 2000, message = "Ghi chú bổ sung phải từ 5 đến 2000 ký tự.")
        String addendumNotes
) {
}
