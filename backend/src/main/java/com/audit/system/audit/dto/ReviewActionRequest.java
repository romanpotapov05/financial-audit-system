package com.audit.system.audit.dto;

import jakarta.validation.constraints.NotNull;

public record ReviewActionRequest(@NotNull Long version) {
}
