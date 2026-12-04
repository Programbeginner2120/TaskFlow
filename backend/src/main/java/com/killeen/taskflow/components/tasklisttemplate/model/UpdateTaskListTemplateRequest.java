package com.killeen.taskflow.components.tasklisttemplate.model;

import java.util.List;

import org.jspecify.annotations.Nullable;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class UpdateTaskListTemplateRequest {

    // Every field is optional: null keeps the current value
    @Size(max = 255)
    private @Nullable String name;

    @Pattern(regexp = "^#[0-9A-Fa-f]{6}$", message = "color must be a valid hex color (e.g. #6366f1)")
    private @Nullable String color;

    private @Nullable String rrule;

    @Size(min = 1, max = 64)
    private @Nullable String timezone;

    @Valid
    private @Nullable List<CreateTaskTemplateRequest> taskTemplates;

    @Size(max = 500)
    private @Nullable String generationTitle;
}
