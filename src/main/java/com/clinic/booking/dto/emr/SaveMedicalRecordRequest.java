package com.clinic.booking.dto.emr;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.List;

public record SaveMedicalRecordRequest(
        @NotBlank(message = "Triệu chứng lâm sàng không được để trống.")
        @Size(min = 5, max = 2000, message = "Triệu chứng lâm sàng phải từ 5 đến 2000 ký tự.")
        String chiefComplaint,

        @Size(max = 2000, message = "Chỉ số sinh hiệu tối đa 2000 ký tự.")
        String vitalSigns,

        @NotBlank(message = "Chẩn đoán không được để trống.")
        @Size(min = 3, max = 1000, message = "Chẩn đoán phải từ 3 đến 1000 ký tự.")
        String diagnosis,

        @Size(max = 20, message = "Mã ICD-10 tối đa 20 ký tự.")
        String icd10Code,

        @Size(max = 3000, message = "Kết quả cận lâm sàng tối đa 3000 ký tự.")
        String labResults,

        @Size(max = 2000, message = "Ghi chú bác sĩ tối đa 2000 ký tự.")
        String doctorNotes,

        LocalDate followUpDate,

        List<@NotNull(message = "Mục thuốc trong đơn không được để trống.") @Valid PrescriptionItemRequest> prescriptions
) {
}
