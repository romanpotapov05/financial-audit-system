package com.audit.system.finding.dto;

import com.audit.system.finding.entity.FindingSeverity;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;

public record CreateFindingRequest(
        Long procedureId,

        @NotBlank
        @Size(max = 50)
        String referenceCode,

        @NotBlank
        @Size(max = 200)
        String title,

        @NotBlank
        @Size(max = 5000)
        String description,

        @NotNull
        FindingSeverity severity,

        @PositiveOrZero
        @Digits(integer = 17, fraction = 2)
        BigDecimal financialImpact,

        @Size(max = 5000)
        String remediationPlan,

        LocalDate dueDate,

        Long assignedToId
) {
}