package com.killeen.taskflow.components.mcp;

import java.util.List;

import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;

import com.killeen.taskflow.components.tasklisttemplate.converter.TaskListTemplateConverter;
import com.killeen.taskflow.components.tasklisttemplate.model.CreateTaskListTemplateRequest;
import com.killeen.taskflow.components.tasklisttemplate.model.TaskListTemplateResponse;
import com.killeen.taskflow.components.tasklisttemplate.model.UpdateTaskListTemplateRequest;
import com.killeen.taskflow.components.tasklisttemplate.service.TaskListTemplateService;
import com.killeen.taskflow.util.AuthUtils;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@Component
@Validated
@RequiredArgsConstructor
public class TemplateMcpTools {

    private static final String TEMPLATE_FORMATS = " rrule is an iCalendar recurrence rule without the 'RRULE:' "
            + "prefix, e.g. FREQ=WEEKLY;BYDAY=MO or FREQ=DAILY. timezone is an IANA zone like America/New_York. "
            + "generationTitle names each generated list and may contain YYYY, MM, DD placeholders. Each task "
            + "template's dueDateOffset is days after generation (0 = same day).";

    private final TaskListTemplateService   taskListTemplateService;
    private final TaskListTemplateConverter taskListTemplateConverter;

    @Tool(name = "list_templates", description = "List the user's recurring task list templates. Each template "
            + "generates a new task list with its task templates on its rrule schedule.")
    @PreAuthorize(McpServerConfig.READ)
    public List<TaskListTemplateResponse> listTemplates() {
        Long userId = AuthUtils.getAuthenticatedUserId();
        return taskListTemplateService.getAllTemplates(userId).stream()
                .map(taskListTemplateConverter::toResponse)
                .toList();
    }

    @Tool(name = "create_template", description = "Create a recurring task list template." + TEMPLATE_FORMATS)
    @PreAuthorize(McpServerConfig.WRITE)
    public TaskListTemplateResponse createTemplate(@Valid CreateTaskListTemplateRequest template) {
        Long userId = AuthUtils.getAuthenticatedUserId();
        return taskListTemplateConverter.toResponse(taskListTemplateService.createTemplate(userId, template));
    }

    @Tool(name = "update_template", description = "Change a template. Omitted fields keep their current value, "
            + "but taskTemplates, if passed, replaces ALL of the template's tasks." + TEMPLATE_FORMATS)
    @PreAuthorize(McpServerConfig.WRITE)
    public TaskListTemplateResponse updateTemplate(@ToolParam(description = "Id of the template") Long templateId,
                                                   @Valid UpdateTaskListTemplateRequest template) {
        Long userId = AuthUtils.getAuthenticatedUserId();
        return taskListTemplateConverter.toResponse(
                taskListTemplateService.updateTemplate(userId, templateId, template));
    }

    @Tool(name = "delete_template", description = "Permanently delete a template. Lists it already generated are "
            + "kept. Confirm with the user first.")
    @PreAuthorize(McpServerConfig.WRITE)
    public String deleteTemplate(@ToolParam(description = "Id of the template") Long templateId) {
        Long userId = AuthUtils.getAuthenticatedUserId();
        taskListTemplateService.deleteTemplate(userId, templateId);
        return "Deleted template " + templateId;
    }
}
