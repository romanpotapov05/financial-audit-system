package com.audit.system.audit.dto;

import jakarta.validation.constraints.*;

import java.time.LocalDate;

public record UpdateAuditRequest(
        @NotBlank
        @Size(max = 255)
        String title,

        @Size(max = 5000)
        String description,

        @NotNull
        Long departmentId,

        @NotNull
        Long leadAuditorId,

        @NotNull
        @Min(2000)
        @Max(2100)
        Integer fiscalYear,

        @NotNull
        LocalDate plannedStartDate,

        @NotNull
        LocalDate plannedEndDate,

        @NotNull
        Long version
) {
}
