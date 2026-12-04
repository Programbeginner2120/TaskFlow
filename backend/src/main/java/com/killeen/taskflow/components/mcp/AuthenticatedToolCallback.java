package com.killeen.taskflow.components.mcp;

import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.mcp.McpToolUtils;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;
import org.springframework.ai.tool.execution.ToolExecutionException;
import org.springframework.ai.tool.metadata.ToolMetadata;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.context.SecurityContextImpl;

import com.killeen.taskflow.components.task.exception.SubtaskNotFoundException;
import com.killeen.taskflow.components.task.exception.TaskNotFoundException;
import com.killeen.taskflow.components.tasklist.exception.TaskListNotFoundException;
import com.killeen.taskflow.components.tasklisttemplate.exception.InvalidRruleException;
import com.killeen.taskflow.components.tasklisttemplate.exception.TaskListTemplateNotFoundException;

import jakarta.validation.ConstraintViolationException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Runs a tool as the MCP caller (so AuthUtils and @PreAuthorize work as they do in controllers) and turns
 * failures into messages safe to show the AI client, the way GlobalExceptionHandler does for REST.
 */
@Slf4j
@RequiredArgsConstructor
class AuthenticatedToolCallback implements ToolCallback {

    // Exceptions whose messages are written for users (exception.properties), same set GlobalExceptionHandler exposes
    private static final Set<Class<? extends Exception>> USER_FACING = Set.of(
            TaskNotFoundException.class, SubtaskNotFoundException.class, TaskListNotFoundException.class,
            TaskListTemplateNotFoundException.class, InvalidRruleException.class);

    private final ToolCallback delegate;

    @Override
    public ToolDefinition getToolDefinition() {
        return delegate.getToolDefinition();
    }

    @Override
    public ToolMetadata getToolMetadata() {
        return delegate.getToolMetadata();
    }

    @Override
    public String call(String toolInput) {
        return call(toolInput, null);
    }

    @Override
    public String call(String toolInput, ToolContext toolContext) {
        Authentication caller = McpToolUtils.getMcpExchange(toolContext)
                .map(exchange -> (Authentication) exchange.transportContext().get(McpServerConfig.AUTHENTICATION_KEY))
                .orElse(null);
        SecurityContextHolder.setContext(new SecurityContextImpl(caller));
        try {
            return delegate.call(toolInput);
        } catch (ToolExecutionException e) {
            throw new IllegalStateException(userFacingMessage(e.getCause()));
        } finally {
            // Worker threads are pooled: never leave one user's identity behind for the next tool call
            SecurityContextHolder.clearContext();
        }
    }

    private String userFacingMessage(Throwable cause) {
        if (cause instanceof AccessDeniedException) {
            return "This connection was not granted permission for this action. Reconnect TaskFlow and allow "
                    + "write access to make changes.";
        }
        if (cause instanceof ConstraintViolationException violations) {
            return "Invalid input: " + violations.getConstraintViolations().stream()
                    .map(v -> lastSegment(v.getPropertyPath().toString()) + " " + v.getMessage())
                    .sorted()
                    .collect(Collectors.joining("; "));
        }
        if (cause != null && USER_FACING.contains(cause.getClass())) {
            return cause.getMessage();
        }
        log.error("MCP tool {} failed", getToolDefinition().name(), cause);
        return "An unexpected error occurred";
    }

    private static String lastSegment(String propertyPath) {
        return propertyPath.substring(propertyPath.lastIndexOf('.') + 1);
    }
}
