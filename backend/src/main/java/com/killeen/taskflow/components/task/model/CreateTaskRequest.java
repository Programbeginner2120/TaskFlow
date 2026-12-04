package com.killeen.taskflow.components.task.model;

import java.time.LocalDate;

import org.jspecify.annotations.Nullable;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class CreateTaskRequest {

    @NotBlank
    @Size(max = 1000)
    private String    title;

    // @Nullable marks optional fields; MCP tool input schemas treat unannotated fields as required
    private @Nullable String    notes;
    private @Nullable LocalDate dueDate;
    private @Nullable Long      listId;
}
