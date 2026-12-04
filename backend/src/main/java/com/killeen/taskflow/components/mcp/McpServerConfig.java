package com.killeen.taskflow.components.mcp;

import java.util.Arrays;
import java.util.Map;

import org.springframework.ai.mcp.server.common.autoconfigure.properties.McpServerStreamableHttpProperties;
import org.springframework.ai.mcp.server.webmvc.transport.WebMvcStreamableServerTransportProvider;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.ai.tool.method.MethodToolCallbackProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import io.modelcontextprotocol.common.McpTransportContext;
import io.modelcontextprotocol.json.jackson3.JacksonMcpJsonMapper;
import tools.jackson.databind.json.JsonMapper;

/**
 * MCP server at /mcp (Spring AI, Streamable HTTP, SYNC). Tool classes mirror the REST controllers and call the
 * same services; /mcp itself is protected by the OAuth resource server chain in AuthorizationServerConfig.
 */
@Configuration
@EnableMethodSecurity
public class McpServerConfig {

    public static final String READ  = "hasAuthority('SCOPE_tasks:read')";
    public static final String WRITE = "hasAuthority('SCOPE_tasks:write')";

    static final String AUTHENTICATION_KEY = "authentication";

    /**
     * Same as Spring AI's default transport plus a context extractor that captures the caller. The MCP SDK runs
     * sync tools on a Reactor worker thread and streams tools/call responses asynchronously, so the servlet
     * thread's SecurityContext is gone by the time a tool runs; AuthenticatedToolCallback restores it.
     */
    @Bean
    public WebMvcStreamableServerTransportProvider webMvcStreamableServerTransportProvider(
            @Qualifier("mcpServerJsonMapper") JsonMapper jsonMapper, McpServerStreamableHttpProperties properties) {
        return WebMvcStreamableServerTransportProvider.builder()
                .jsonMapper(new JacksonMcpJsonMapper(jsonMapper))
                .mcpEndpoint(properties.getMcpEndpoint())
                .keepAliveInterval(properties.getKeepAliveInterval())
                .disallowDelete(properties.isDisallowDelete())
                .contextExtractor(request -> {
                    Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
                    return authentication == null
                            ? McpTransportContext.EMPTY
                            : McpTransportContext.create(Map.of(AUTHENTICATION_KEY, authentication));
                })
                .build();
    }

    @Bean
    public ToolCallbackProvider taskflowMcpTools(TaskMcpTools tasks, TaskListMcpTools taskLists,
            TemplateMcpTools templates, AnalyticsMcpTools analytics) {
        return ToolCallbackProvider.from(Arrays.stream(MethodToolCallbackProvider.builder()
                        .toolObjects(tasks, taskLists, templates, analytics)
                        .build()
                        .getToolCallbacks())
                .map(AuthenticatedToolCallback::new)
                .toList());
    }
}
