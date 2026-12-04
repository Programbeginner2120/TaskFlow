package com.killeen.taskflow.components.tasklisttemplate.model;

import java.util.List;

import org.jspecify.annotations.Nullable;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class CreateTaskListTemplateRequest {

    @NotBlank
    @Size(max = 255)
    private String name;

    @Pattern(regexp = "^#[0-9A-Fa-f]{6}$", message = "color must be a valid hex color (e.g. #6366f1)")
    private @Nullable String color;

    @NotBlank
    private String rrule;

    @NotNull
    @Size(min = 1, max = 64)
    private String timezone;

    @Size(max = 500)
    private @Nullable String generationTitle;

    @Valid
    private @Nullable List<CreateTaskTemplateRequest> taskTemplates;
}
