package com.correai.api.application.coach;

import com.correai.api.domain.model.activity.Activity;
import com.correai.api.domain.model.activity.ActivityType;
import com.correai.api.domain.model.activity.PerceivedEffort;
import com.correai.api.domain.model.activity.TrainingType;
import com.correai.api.domain.model.coach.CoachActivity;
import com.correai.api.domain.model.coach.CoachGoal;
import com.correai.api.domain.model.coach.CoachMessage;
import com.correai.api.domain.model.coach.CoachReply;
import com.correai.api.domain.model.coach.CoachUnavailableException;
import com.correai.api.domain.model.goal.Goal;
import com.correai.api.domain.model.goal.GoalPeriod;
import com.correai.api.domain.model.goal.GoalType;
import com.correai.api.domain.model.pagination.PageQuery;
import com.correai.api.domain.model.pagination.PageResult;
import com.correai.api.domain.port.in.activity.ListActivitiesUseCase;
import com.correai.api.domain.port.in.coach.AskCoachUseCase;
import com.correai.api.domain.port.in.goal.GoalProgress;
import com.correai.api.domain.port.in.goal.ListGoalsUseCase;
import com.correai.api.domain.port.in.stats.GetStatsSummaryUseCase;
import com.correai.api.domain.port.in.stats.StatsSummary;
import com.correai.api.domain.port.out.coach.CoachModelPort;
import com.correai.api.domain.port.out.coach.CoachToolbox;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class CoachApplicationServiceTest {

    private final UUID userId = UUID.randomUUID();
    private final GetStatsSummaryUseCase stats = mock(GetStatsSummaryUseCase.class);
    private final ListActivitiesUseCase activities = mock(ListActivitiesUseCase.class);
    private final ListGoalsUseCase goals = mock(ListGoalsUseCase.class);
    private final Clock clock = Clock.fixed(Instant.parse("2026-03-10T12:00:00Z"), ZoneOffset.UTC);

    private CoachApplicationService serviceWith(CoachModelPort model) {
        return new CoachApplicationService(stats, activities, goals, model, clock);
    }

    @Test
    void ask_shouldPassPromptHistoryAndQuestionToModel() {
        CoachModelPort model = mock(CoachModelPort.class);
        when(model.chat(any(), any(), any(), any())).thenReturn("Bom treino!");
        List<CoachMessage> history = List.of(
                new CoachMessage(CoachMessage.Role.USER, "Quanto corri?"),
                new CoachMessage(CoachMessage.Role.ASSISTANT, "12 km nesta semana."));

        CoachReply reply = serviceWith(model).ask(userId, "  Como estou indo?  ", history);

        ArgumentCaptor<String> systemPrompt = ArgumentCaptor.forClass(String.class);
        verify(model).chat(systemPrompt.capture(), eq(history), eq("Como estou indo?"), any());
        assertThat(systemPrompt.getValue()).contains("2026-03-10");
        assertThat(reply.answer()).isEqualTo("Bom treino!");
        assertThat(reply.suggestedGoal()).isNull();
    }

    @Test
    void ask_shouldExposeToolsBoundToAuthenticatedUser() {
        StatsSummary summary = new StatsSummary(10, 30, 2, 3, 8);
        when(stats.getSummary(userId)).thenReturn(summary);
        AtomicReference<StatsSummary> seen = new AtomicReference<>();
        CoachModelPort model = (system, history, question, toolbox) -> {
            seen.set(toolbox.statsSummary());
            return "ok";
        };

        serviceWith(model).ask(userId, "Quantos km nesta semana?", List.of());

        assertThat(seen.get()).isEqualTo(summary);
        verify(stats).getSummary(userId);
    }

    @Test
    void ask_shouldReturnGoalProposedByModel() {
        CoachModelPort model = (system, history, question, toolbox) -> {
            toolbox.proposeGoal(GoalType.DISTANCE_KM, GoalPeriod.WEEKLY, 15.0);
            return "Que tal 15 km por semana?";
        };

        CoachReply reply = serviceWith(model).ask(userId, "Sugira uma meta", List.of());

        assertThat(reply.suggestedGoal()).isNotNull();
        assertThat(reply.suggestedGoal().type()).isEqualTo(GoalType.DISTANCE_KM);
        assertThat(reply.suggestedGoal().period()).isEqualTo(GoalPeriod.WEEKLY);
        assertThat(reply.suggestedGoal().target()).isEqualTo(15.0);
    }

    @Test
    void ask_shouldIgnoreInvalidGoalProposal() {
        AtomicReference<String> toolResult = new AtomicReference<>();
        CoachModelPort model = (system, history, question, toolbox) -> {
            toolResult.set(toolbox.proposeGoal(GoalType.DISTANCE_KM, null, -3.0));
            return "ok";
        };

        CoachReply reply = serviceWith(model).ask(userId, "Sugira uma meta", List.of());

        assertThat(toolResult.get()).startsWith("Invalid goal");
        assertThat(reply.suggestedGoal()).isNull();
    }

    @Test
    void ask_withBlankOrTooLongQuestion_shouldFailWithoutCallingModel() {
        CoachModelPort model = mock(CoachModelPort.class);
        CoachApplicationService service = serviceWith(model);

        assertThatThrownBy(() -> service.ask(userId, "   ", List.of())).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.ask(userId, null, List.of())).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.ask(userId, "a".repeat(501), List.of())).isInstanceOf(IllegalArgumentException.class);
        List<CoachMessage> tooLong = java.util.Collections.nCopies(AskCoachUseCase.MAX_HISTORY_MESSAGES + 1,
                new CoachMessage(CoachMessage.Role.USER, "oi"));
        assertThatThrownBy(() -> service.ask(userId, "Oi", tooLong)).isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(model);
    }

    @Test
    void ask_withNullHistory_shouldSendEmptyHistory() {
        CoachModelPort model = mock(CoachModelPort.class);
        when(model.chat(any(), any(), any(), any())).thenReturn("ok");

        serviceWith(model).ask(userId, "Oi", null);

        verify(model).chat(any(), eq(List.of()), eq("Oi"), any());
    }

    @Test
    void ask_shouldPropagateModelUnavailability() {
        CoachModelPort model = mock(CoachModelPort.class);
        when(model.chat(any(), any(), any(), any())).thenThrow(new CoachUnavailableException());

        assertThatThrownBy(() -> serviceWith(model).ask(userId, "Oi", List.of()))
                .isInstanceOf(CoachUnavailableException.class);
    }

    @Test
    void toolbox_recentActivities_shouldClampLimitAndHideNotesAndIds() {
        Activity activity = Activity.reconstruct(UUID.randomUUID(), userId, ActivityType.RUN,
                LocalDate.of(2026, 3, 9), 5.0, 1800, 360, TrainingType.EASY, PerceivedEffort.OK,
                "nota privada", Instant.now());
        when(activities.list(eq(userId), any())).thenReturn(new PageResult<>(List.of(activity), 0, 20, 1));
        UserCoachToolbox toolbox = new UserCoachToolbox(userId, stats, activities, goals);

        List<CoachActivity> result = toolbox.recentActivities(500);
        toolbox.recentActivities(0);

        ArgumentCaptor<PageQuery> query = ArgumentCaptor.forClass(PageQuery.class);
        verify(activities, org.mockito.Mockito.times(2)).list(eq(userId), query.capture());
        assertThat(query.getAllValues()).extracting(PageQuery::size)
                .containsExactly(CoachToolbox.MAX_RECENT_ACTIVITIES, 1);
        assertThat(result).containsExactly(new CoachActivity(LocalDate.of(2026, 3, 9), ActivityType.RUN, 5.0,
                1800, 360, TrainingType.EASY, PerceivedEffort.OK));
    }

    @Test
    void toolbox_activeGoals_shouldMapProgress() {
        Goal goal = Goal.reconstruct(UUID.randomUUID(), userId, GoalType.DISTANCE_KM, GoalPeriod.WEEKLY, 20,
                true, Instant.now());
        LocalDate end = LocalDate.of(2026, 3, 15);
        when(goals.listActive(userId)).thenReturn(List.of(
                new GoalProgress(goal, LocalDate.of(2026, 3, 9), end, 10.0, 50.0, false)));
        UserCoachToolbox toolbox = new UserCoachToolbox(userId, stats, activities, goals);

        assertThat(toolbox.activeGoals()).containsExactly(
                new CoachGoal(GoalType.DISTANCE_KM, GoalPeriod.WEEKLY, 20, 10.0, 50.0, false, end));
    }
}
