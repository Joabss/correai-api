package com.correai.api.adapter.out.ai;

import com.correai.api.domain.model.coach.CoachActivity;
import com.correai.api.domain.model.coach.CoachGoal;
import com.correai.api.domain.model.coach.CoachMessage;
import com.correai.api.domain.model.coach.CoachUnavailableException;
import com.correai.api.domain.model.goal.GoalPeriod;
import com.correai.api.domain.model.goal.GoalType;
import com.correai.api.domain.port.in.stats.StatsSummary;
import com.correai.api.domain.port.out.coach.CoachModelPort;
import com.correai.api.domain.port.out.coach.CoachToolbox;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Language model adapter backed by Spring AI. The concrete model (local Ollama by default) is chosen by
 * configuration.
 */
@Component
public class SpringAiCoachModelAdapter implements CoachModelPort {

    private static final Logger log = LoggerFactory.getLogger(SpringAiCoachModelAdapter.class);

    private final ChatClient chatClient;

    public SpringAiCoachModelAdapter(ChatClient.Builder chatClientBuilder) {
        this.chatClient = chatClientBuilder.build();
    }

    @Override
    public String chat(String systemPrompt, List<CoachMessage> history, String userMessage, CoachToolbox toolbox) {
        String answer;
        try {
            answer = chatClient.prompt()
                    .system(systemPrompt)
                    .messages(history.stream().map(SpringAiCoachModelAdapter::toMessage).toList())
                    .user(userMessage)
                    .tools(new CoachTools(toolbox))
                    .call()
                    .content();
        } catch (RuntimeException exception) {
            // The prompt may contain personal data, so only the failure type is logged.
            log.warn("Coach model call failed: {}", exception.getClass().getName());
            throw new CoachUnavailableException();
        }
        if (answer == null || answer.isBlank()) {
            log.warn("Coach model returned an empty answer");
            throw new CoachUnavailableException();
        }
        return answer.strip();
    }

    private static Message toMessage(CoachMessage message) {
        return switch (message.role()) {
            case USER -> new UserMessage(message.content());
            case ASSISTANT -> new AssistantMessage(message.content());
        };
    }

    static final class CoachTools {

        private final CoachToolbox toolbox;

        CoachTools(CoachToolbox toolbox) {
            this.toolbox = toolbox;
        }

        @Tool(description = "Returns the user's stats: km this week (Monday to today), km this month, "
                + "number of activities this week, current streak of consecutive days and longest distance in km.")
        public StatsSummary getStatsSummary() {
            return toolbox.statsSummary();
        }

        @Tool(description = "Returns the user's most recent activities, newest first. Distance in km, "
                + "duration in seconds and average pace in seconds per km.")
        public List<CoachActivity> getRecentActivities(
                @ToolParam(description = "How many activities to return, from 1 to 20") int limit) {
            return toolbox.recentActivities(limit);
        }

        @Tool(description = "Returns the user's active goals with their progress in the current period.")
        public List<CoachGoal> getActiveGoals() {
            return toolbox.activeGoals();
        }

        @Tool(description = "Proposes a new goal to the user. The goal is NOT created: the user must confirm "
                + "it in the app. Use AVG_PACE targets in seconds per km, DISTANCE_KM in km and ACTIVITIES as a count.")
        public String proposeGoal(
                @ToolParam(description = "Goal type") GoalType type,
                @ToolParam(description = "Goal period") GoalPeriod period,
                @ToolParam(description = "Target value, greater than zero") Double target) {
            return toolbox.proposeGoal(type, period, target);
        }
    }
}
