package com.killeen.taskflow.components.mcp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.core.env.Environment;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import com.killeen.taskflow.components.task.converter.SubtaskConverter;
import com.killeen.taskflow.components.task.converter.TaskConverter;
import com.killeen.taskflow.components.task.model.Task;
import com.killeen.taskflow.components.task.model.UpdateTaskRequest;
import com.killeen.taskflow.components.task.service.TaskService;

import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Validation;

public class TaskMcpToolsTest {

    private final TaskService taskService = mock(TaskService.class);
    private TaskMcpTools tools;

    @BeforeEach
    void setUp() {
        tools = new TaskMcpTools(taskService, mock(TaskConverter.class), mock(SubtaskConverter.class),
                Validation.buildDefaultValidatorFactory().getValidator(), mock(Environment.class));
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(7L, null, List.of()));
        when(taskService.getTask(7L, 1L)).thenReturn(Task.builder()
                .id(1L).title("Renew passport").notes("bring photo").dueDate(LocalDate.of(2026, 12, 11)).listId(3L)
                .completedAt(null).subtasks(List.of()).build());
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void updateTask_onlyCompleted_keepsOtherFields() {
        tools.updateTask(1L, null, null, null, null, true);

        ArgumentCaptor<UpdateTaskRequest> request = ArgumentCaptor.forClass(UpdateTaskRequest.class);
        verify(taskService).updateTask(eq(7L), eq(1L), request.capture());
        assertThat(request.getValue().getTitle()).isEqualTo("Renew passport");
        assertThat(request.getValue().getNotes()).isEqualTo("bring photo");
        assertThat(request.getValue().getDueDate()).isEqualTo(LocalDate.of(2026, 12, 11));
        assertThat(request.getValue().getListId()).isEqualTo(3L);
        assertThat(request.getValue().isCompleted()).isTrue();
        assertThat(request.getValue().getPosition()).isNull();
    }

    @Test
    void updateTask_completedOmitted_keepsCompletionState() {
        when(taskService.getTask(7L, 1L)).thenReturn(Task.builder()
                .id(1L).title("Done already").completedAt(OffsetDateTime.now()).subtasks(List.of()).build());

        tools.updateTask(1L, "Renamed", null, null, null, null);

        ArgumentCaptor<UpdateTaskRequest> request = ArgumentCaptor.forClass(UpdateTaskRequest.class);
        verify(taskService).updateTask(eq(7L), eq(1L), request.capture());
        assertThat(request.getValue().getTitle()).isEqualTo("Renamed");
        assertThat(request.getValue().isCompleted()).isTrue();
    }

    @Test
    void updateTask_blankTitle_rejectedBeforeSaving() {
        assertThatThrownBy(() -> tools.updateTask(1L, "  ", null, null, null, null))
                .isInstanceOf(ConstraintViolationException.class);

        verify(taskService, never()).updateTask(any(), any(), any());
    }
}
