package com.piracytracker.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record AdjustCountRequest(
        @NotBlank(message = "Action is required.")
        @Pattern(regexp = "(?i)increase|decrease", message = "Action must be 'increase' or 'decrease'.")
        String action,

        @Min(value = 1, message = "Amount must be positive.")
        int amount) {
}
