package com.killeen.taskflow.components.mcp;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;

import com.killeen.taskflow.components.task.converter.SubtaskConverter;
import com.killeen.taskflow.components.task.converter.TaskConverter;
import com.killeen.taskflow.components.task.exception.SubtaskNotFoundException;
import com.killeen.taskflow.components.task.model.CreateSubtaskRequest;
import com.killeen.taskflow.components.task.model.CreateTaskRequest;
import com.killeen.taskflow.components.task.model.Subtask;
import com.killeen.taskflow.components.task.model.SubtaskResponse;
import com.killeen.taskflow.components.task.model.Task;
import com.killeen.taskflow.components.task.model.TaskResponse;
import com.killeen.taskflow.components.task.model.UpdateSubtaskRequest;
import com.killeen.taskflow.components.task.model.UpdateTaskRequest;
import com.killeen.taskflow.components.task.service.TaskService;
import com.killeen.taskflow.util.AuthUtils;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Valid;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import org.springframework.core.env.Environment;

@Component
@Validated
@RequiredArgsConstructor
public class TaskMcpTools {

    private final TaskService      taskService;
    private final TaskConverter    taskConverter;
    private final SubtaskConverter subtaskConverter;
    private final Validator        validator;
    private final Environment      env;

    // -------------------------------------------------------------------------
    // Tasks
    // -------------------------------------------------------------------------

    @Tool(name = "list_tasks", description = "List all of the user's tasks, including subtasks. listId is null for "
            + "tasks outside any list; dueDate is yyyy-MM-dd.")
    @PreAuthorize(McpServerConfig.READ)
    public List<TaskResponse> listTasks() {
        Long userId = AuthUtils.getAuthenticatedUserId();
        return taskService.getAllTasks(userId).stream()
                .map(taskConverter::toResponse)
                .toList();
    }

    @Tool(name = "create_task", description = "Create a task. Call list_task_lists first to get a valid listId; "
            + "omit listId for a task outside any list. dueDate is yyyy-MM-dd.")
    @PreAuthorize(McpServerConfig.WRITE)
    public TaskResponse createTask(@Valid CreateTaskRequest task) {
        Long userId = AuthUtils.getAuthenticatedUserId();
        return taskConverter.toResponse(taskService.createTask(userId, task));
    }

    @Tool(name = "update_task", description = "Change a task. Only the fields you pass change; omitted fields keep "
            + "their current value. completed=true marks it done, false reopens it. Passing a different listId moves "
            + "the task to the end of that list.")
    @PreAuthorize(McpServerConfig.WRITE)
    public TaskResponse updateTask(
            @ToolParam(description = "Id of the task to change") Long taskId,
            @ToolParam(required = false) String title,
            @ToolParam(required = false) String notes,
            @ToolParam(required = false, description = "yyyy-MM-dd") LocalDate dueDate,
            @ToolParam(required = false) Long listId,
            @ToolParam(required = false) Boolean completed) {
        Long userId = AuthUtils.getAuthenticatedUserId();
        // UpdateTaskRequest replaces every field; merge so an agent that only marks a task done keeps its notes etc.
        // shortcut: null means "keep", so fields can't be cleared through MCP; add explicit clear flags if needed
        Task existing = taskService.getTask(userId, taskId);
        UpdateTaskRequest request = new UpdateTaskRequest();
        request.setTitle(title != null ? title : existing.getTitle());
        request.setNotes(notes != null ? notes : existing.getNotes());
        request.setDueDate(dueDate != null ? dueDate : existing.getDueDate());
        request.setListId(listId != null ? listId : existing.getListId());
        request.setCompleted(completed != null ? completed : existing.getCompletedAt() != null);
        validate(request);
        return taskConverter.toResponse(taskService.updateTask(userId, taskId, request));
    }

    @Tool(name = "delete_task", description = "Permanently delete a task and its subtasks. Destructive: confirm "
            + "with the user first.")
    @PreAuthorize(McpServerConfig.WRITE)
    public String deleteTask(@ToolParam(description = "Id of the task to delete") Long taskId) {
        Long userId = AuthUtils.getAuthenticatedUserId();
        taskService.deleteTask(userId, taskId);
        return "Deleted task " + taskId;
    }

    // -------------------------------------------------------------------------
    // Subtasks
    // -------------------------------------------------------------------------

    @Tool(name = "create_subtask", description = "Add a subtask (checklist item) to a task.")
    @PreAuthorize(McpServerConfig.WRITE)
    public SubtaskResponse createSubtask(@ToolParam(description = "Id of the parent task") Long taskId,
                                         @Valid CreateSubtaskRequest subtask) {
        Long userId = AuthUtils.getAuthenticatedUserId();
        return subtaskConverter.toResponse(taskService.createSubtask(userId, taskId, subtask));
    }

    @Tool(name = "update_subtask", description = "Rename a subtask or mark it done/not done. Only the fields you "
            + "pass change.")
    @PreAuthorize(McpServerConfig.WRITE)
    public SubtaskResponse updateSubtask(@ToolParam(description = "Id of the parent task") Long taskId,
                                         @ToolParam(description = "Id of the subtask") Long subtaskId,
                                         @ToolParam(required = false) String title,
                                         @ToolParam(required = false) Boolean completed) {
        Long userId = AuthUtils.getAuthenticatedUserId();
        Subtask existing = taskService.getTask(userId, taskId).getSubtasks().stream()
                .filter(s -> s.getId().equals(subtaskId))
                .findFirst()
                .orElseThrow(() -> new SubtaskNotFoundException(env.getProperty("subtask.not.found")));
        UpdateSubtaskRequest request = new UpdateSubtaskRequest();
        request.setTitle(title != null ? title : existing.getTitle());
        request.setCompleted(completed != null ? completed : existing.isCompleted());
        validate(request);
        return subtaskConverter.toResponse(taskService.updateSubtask(userId, taskId, subtaskId, request));
    }

    @Tool(name = "delete_subtask", description = "Permanently delete a subtask.")
    @PreAuthorize(McpServerConfig.WRITE)
    public String deleteSubtask(@ToolParam(description = "Id of the parent task") Long taskId,
                                @ToolParam(description = "Id of the subtask") Long subtaskId) {
        Long userId = AuthUtils.getAuthenticatedUserId();
        taskService.deleteSubtask(userId, taskId, subtaskId);
        return "Deleted subtask " + subtaskId;
    }

    // Merged update requests are built here, so @Valid on a parameter can't cover them
    private void validate(Object request) {
        Set<ConstraintViolation<Object>> violations = validator.validate(request);
        if (!violations.isEmpty()) {
            throw new ConstraintViolationException(violations);
        }
    }
}
