package com.piracytracker.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record CreateRecordRequest(
        @NotBlank(message = "Movie title is required.")
        @Size(max = 100, message = "Movie title can be at most 100 characters.")
        @Pattern(regexp = "[^,]*", message = "Movie title cannot contain commas.")
        String movie,

        @NotBlank(message = "State is required.")
        String state,

        @Min(value = 1, message = "Count must be greater than zero.")
        int count) {
}
