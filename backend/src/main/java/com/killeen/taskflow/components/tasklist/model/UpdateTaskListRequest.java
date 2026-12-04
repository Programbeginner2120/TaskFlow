package com.killeen.taskflow.components.tasklist.model;

import org.jspecify.annotations.Nullable;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class UpdateTaskListRequest {

    @NotBlank
    @Size(max = 255)
    private String name;

    @Pattern(regexp = "^#[0-9A-Fa-f]{6}$", message = "color must be a valid hex color (e.g. #6366f1)")
    private @Nullable String color;
}
