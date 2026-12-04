package com.killeen.taskflow.components.mcp;

import java.util.List;

import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;

import com.killeen.taskflow.components.tasklist.converter.TaskListConverter;
import com.killeen.taskflow.components.tasklist.model.CreateTaskListRequest;
import com.killeen.taskflow.components.tasklist.model.TaskListResponse;
import com.killeen.taskflow.components.tasklist.model.UpdateTaskListRequest;
import com.killeen.taskflow.components.tasklist.service.TaskListService;
import com.killeen.taskflow.util.AuthUtils;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@Component
@Validated
@RequiredArgsConstructor
public class TaskListMcpTools {

    private final TaskListService   taskListService;
    private final TaskListConverter taskListConverter;

    @Tool(name = "list_task_lists", description = "List the user's task lists (id, name, color). Use the id as "
            + "listId when creating or moving tasks.")
    @PreAuthorize(McpServerConfig.READ)
    public List<TaskListResponse> listTaskLists() {
        Long userId = AuthUtils.getAuthenticatedUserId();
        return taskListService.getAllTaskLists(userId).stream()
                .map(taskListConverter::toResponse)
                .toList();
    }

    @Tool(name = "create_task_list", description = "Create a task list. color is an optional hex color like "
            + "#6366f1.")
    @PreAuthorize(McpServerConfig.WRITE)
    public TaskListResponse createTaskList(@Valid CreateTaskListRequest taskList) {
        Long userId = AuthUtils.getAuthenticatedUserId();
        return taskListConverter.toResponse(taskListService.createTaskList(userId, taskList));
    }

    @Tool(name = "update_task_list", description = "Rename a task list and optionally change its color (hex like "
            + "#6366f1). name is required; omit color to keep it.")
    @PreAuthorize(McpServerConfig.WRITE)
    public TaskListResponse updateTaskList(@ToolParam(description = "Id of the task list") Long taskListId,
                                           @Valid UpdateTaskListRequest taskList) {
        Long userId = AuthUtils.getAuthenticatedUserId();
        return taskListConverter.toResponse(taskListService.updateTaskList(userId, taskListId, taskList));
    }

    @Tool(name = "delete_task_list", description = "Permanently delete a task list AND every task in it. "
            + "Destructive: confirm with the user first.")
    @PreAuthorize(McpServerConfig.WRITE)
    public String deleteTaskList(@ToolParam(description = "Id of the task list") Long taskListId) {
        Long userId = AuthUtils.getAuthenticatedUserId();
        taskListService.deleteTaskList(userId, taskListId);
        return "Deleted task list " + taskListId;
    }
}
