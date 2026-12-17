package com.correai.api.application.coach;

import com.correai.api.domain.model.activity.Activity;
import com.correai.api.domain.model.coach.CoachActivity;
import com.correai.api.domain.model.coach.CoachGoal;
import com.correai.api.domain.model.coach.GoalSuggestion;
import com.correai.api.domain.model.goal.GoalPeriod;
import com.correai.api.domain.model.goal.GoalType;
import com.correai.api.domain.model.pagination.PageQuery;
import com.correai.api.domain.port.in.activity.ListActivitiesUseCase;
import com.correai.api.domain.port.in.goal.GoalProgress;
import com.correai.api.domain.port.in.goal.ListGoalsUseCase;
import com.correai.api.domain.port.in.stats.GetStatsSummaryUseCase;
import com.correai.api.domain.port.in.stats.StatsSummary;
import com.correai.api.domain.port.out.coach.CoachToolbox;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Toolbox bound to one authenticated user for the duration of a single coach request.
 */
class UserCoachToolbox implements CoachToolbox {

    private final UUID userId;
    private final GetStatsSummaryUseCase stats;
    private final ListActivitiesUseCase activities;
    private final ListGoalsUseCase goals;
    private GoalSuggestion suggestion;

    UserCoachToolbox(UUID userId, GetStatsSummaryUseCase stats, ListActivitiesUseCase activities,
                     ListGoalsUseCase goals) {
        this.userId = Objects.requireNonNull(userId);
        this.stats = stats;
        this.activities = activities;
        this.goals = goals;
    }

    @Override
    public StatsSummary statsSummary() {
        return stats.getSummary(userId);
    }

    @Override
    public List<CoachActivity> recentActivities(int limit) {
        int size = Math.clamp(limit, 1, MAX_RECENT_ACTIVITIES);
        return activities.list(userId, new PageQuery(0, size)).content().stream()
                .map(UserCoachToolbox::toCoachActivity)
                .toList();
    }

    @Override
    public List<CoachGoal> activeGoals() {
        return goals.listActive(userId).stream().map(UserCoachToolbox::toCoachGoal).toList();
    }

    @Override
    public String proposeGoal(GoalType type, GoalPeriod period, Double target) {
        try {
            suggestion = new GoalSuggestion(type, period, target == null ? Double.NaN : target);
        } catch (IllegalArgumentException | NullPointerException exception) {
            return "Invalid goal: " + exception.getMessage();
        }
        return "Goal suggestion recorded. The user must confirm it in the app; it has NOT been created yet.";
    }

    Optional<GoalSuggestion> suggestion() {
        return Optional.ofNullable(suggestion);
    }

    private static CoachActivity toCoachActivity(Activity activity) {
        return new CoachActivity(activity.activityDate(), activity.type(), activity.distanceKm(),
                activity.durationSeconds(), activity.avgPaceSeconds(), activity.trainingType(),
                activity.perceivedEffort());
    }

    private static CoachGoal toCoachGoal(GoalProgress progress) {
        return new CoachGoal(progress.goal().type(), progress.goal().period(), progress.goal().target(),
                progress.current(), progress.percentage(), progress.achieved(), progress.periodEnd());
    }
}
