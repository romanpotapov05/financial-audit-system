package com.audit.system.procedure.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

public record VerifyProcedureRequest(
        @DecimalMin(value = "0.00", inclusive = true)
        @Digits(integer = 17, fraction = 2)
        BigDecimal verifiedAmount,

        @NotNull
        Long version
) {
}
