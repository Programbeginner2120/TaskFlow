package com.killeen.taskflow.components.mcp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.mcp.McpToolUtils;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;
import org.springframework.ai.tool.execution.ToolExecutionException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import com.killeen.taskflow.components.task.exception.TaskNotFoundException;
import com.killeen.taskflow.util.AuthUtils;

import io.modelcontextprotocol.common.McpTransportContext;
import io.modelcontextprotocol.server.McpSyncServerExchange;

public class AuthenticatedToolCallbackTest {

    private final ToolCallback delegate = mock(ToolCallback.class);
    private final ToolDefinition definition = ToolDefinition.builder().name("create_task").inputSchema("{}").build();
    private final AuthenticatedToolCallback callback = new AuthenticatedToolCallback(delegate);

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private ToolContext contextFor(Long userId) {
        McpSyncServerExchange exchange = mock(McpSyncServerExchange.class);
        when(exchange.transportContext()).thenReturn(McpTransportContext.create(Map.of(
                McpServerConfig.AUTHENTICATION_KEY, new UsernamePasswordAuthenticationToken(userId, null, List.of()))));
        return new ToolContext(Map.of(McpToolUtils.TOOL_CONTEXT_MCP_EXCHANGE_KEY, exchange));
    }

    private void delegateThrows(Throwable cause) {
        when(delegate.getToolDefinition()).thenReturn(definition);
        when(delegate.call(anyString())).thenThrow(new ToolExecutionException(definition, cause));
    }

    @Test
    void call_runsAsCallerAndClearsContextAfterwards() {
        AtomicReference<Long> seenUserId = new AtomicReference<>();
        when(delegate.call(anyString())).thenAnswer(inv -> {
            seenUserId.set(AuthUtils.getAuthenticatedUserId());
            return "ok";
        });

        assertThat(callback.call("{}", contextFor(42L))).isEqualTo("ok");

        assertThat(seenUserId.get()).isEqualTo(42L);
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    @Test
    void call_failure_stillClearsContext() {
        delegateThrows(new TaskNotFoundException("Task not found"));

        assertThatThrownBy(() -> callback.call("{}", contextFor(42L)));

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    @Test
    void call_userFacingException_passesMessageThrough() {
        delegateThrows(new TaskNotFoundException("Task not found"));

        assertThatThrownBy(() -> callback.call("{}", contextFor(42L))).hasMessage("Task not found");
    }

    @Test
    void call_missingScope_explainsPermission() {
        delegateThrows(new AccessDeniedException("Access Denied"));

        assertThatThrownBy(() -> callback.call("{}", contextFor(42L))).hasMessageContaining("permission");
    }

    @Test
    void call_unexpectedException_hidesInternals() {
        delegateThrows(new IllegalStateException("ERROR: relation \"tasks\" does not exist"));

        assertThatThrownBy(() -> callback.call("{}", contextFor(42L)))
                .hasMessage("An unexpected error occurred");
    }
}
