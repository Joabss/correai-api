package com.correai.api.adapter.out.ai;

import com.correai.api.domain.model.coach.CoachMessage;
import com.correai.api.domain.model.coach.CoachUnavailableException;
import com.correai.api.domain.model.goal.GoalPeriod;
import com.correai.api.domain.model.goal.GoalType;
import com.correai.api.domain.port.out.coach.CoachToolbox;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.MessageType;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.support.ToolCallbacks;
import org.springframework.ai.tool.ToolCallback;

import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SpringAiCoachModelAdapterTest {

    private final CoachToolbox toolbox = mock(CoachToolbox.class);

    private static SpringAiCoachModelAdapter adapterReturning(String content, AtomicReference<Prompt> captured) {
        ChatModel model = prompt -> {
            captured.set(prompt);
            return new ChatResponse(List.of(new Generation(new AssistantMessage(content))));
        };
        return new SpringAiCoachModelAdapter(ChatClient.builder(model));
    }

    @Test
    void chat_shouldSendSystemAndUserMessagesAndReturnAnswer() {
        AtomicReference<Prompt> captured = new AtomicReference<>();

        String answer = adapterReturning("  Continue assim!  ", captured)
                .chat("regras", List.of(), "Como estou?", toolbox);

        assertThat(answer).isEqualTo("Continue assim!");
        assertThat(captured.get().getSystemMessage().getText()).isEqualTo("regras");
        assertThat(captured.get().getUserMessage().getText()).isEqualTo("Como estou?");
    }

    @Test
    void chat_shouldSendHistoryInOrderBetweenSystemAndQuestion() {
        AtomicReference<Prompt> captured = new AtomicReference<>();
        List<CoachMessage> history = List.of(
                new CoachMessage(CoachMessage.Role.USER, "Quanto corri?"),
                new CoachMessage(CoachMessage.Role.ASSISTANT, "12 km."));

        adapterReturning("ok", captured).chat("regras", history, "E no mês?", toolbox);

        assertThat(captured.get().getInstructions())
                .extracting(Message::getMessageType, Message::getText)
                .containsExactly(
                        tuple(MessageType.SYSTEM, "regras"),
                        tuple(MessageType.USER, "Quanto corri?"),
                        tuple(MessageType.ASSISTANT, "12 km."),
                        tuple(MessageType.USER, "E no mês?"));
    }

    @Test
    void chat_withEmptyAnswer_shouldThrowUnavailable() {
        SpringAiCoachModelAdapter adapter = adapterReturning(" ", new AtomicReference<>());

        assertThatThrownBy(() -> adapter.chat("regras", List.of(), "Oi", toolbox))
                .isInstanceOf(CoachUnavailableException.class);
    }

    @Test
    void chat_whenModelFails_shouldThrowUnavailable() {
        ChatModel failing = prompt -> {
            throw new IllegalStateException("connection refused");
        };
        SpringAiCoachModelAdapter adapter = new SpringAiCoachModelAdapter(ChatClient.builder(failing));

        assertThatThrownBy(() -> adapter.chat("regras", List.of(), "Oi", toolbox))
                .isInstanceOf(CoachUnavailableException.class);
    }

    @Test
    void tools_shouldExposeToolboxOperations() {
        ToolCallback[] callbacks = ToolCallbacks.from(new SpringAiCoachModelAdapter.CoachTools(toolbox));

        assertThat(Arrays.stream(callbacks).map(c -> c.getToolDefinition().name()))
                .containsExactlyInAnyOrder("getStatsSummary", "getRecentActivities", "getActiveGoals", "proposeGoal");
    }

    @Test
    void proposeGoalTool_shouldDelegateParsedArgumentsToToolbox() {
        when(toolbox.proposeGoal(GoalType.AVG_PACE, GoalPeriod.MONTHLY, 330.0)).thenReturn("recorded");
        ToolCallback proposeGoal = Arrays.stream(ToolCallbacks.from(new SpringAiCoachModelAdapter.CoachTools(toolbox)))
                .filter(c -> c.getToolDefinition().name().equals("proposeGoal"))
                .findFirst().orElseThrow();

        String result = proposeGoal.call("{\"type\":\"AVG_PACE\",\"period\":\"MONTHLY\",\"target\":330}");

        assertThat(result).contains("recorded");
        verify(toolbox).proposeGoal(GoalType.AVG_PACE, GoalPeriod.MONTHLY, 330.0);
    }
}
