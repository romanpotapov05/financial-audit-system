package com.audit.system.finding.dto;

import com.audit.system.finding.entity.FindingStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record UpdateFindingStatusRequest(
        @NotNull
        FindingStatus status,

        @Size(max = 5000)
        String remediationPlan,

        @NotNull
        Long version
) {
}
