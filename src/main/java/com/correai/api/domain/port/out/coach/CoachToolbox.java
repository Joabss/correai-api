package com.correai.api.domain.port.out.coach;

import com.correai.api.domain.model.coach.CoachActivity;
import com.correai.api.domain.model.coach.CoachGoal;
import com.correai.api.domain.model.goal.GoalPeriod;
import com.correai.api.domain.model.goal.GoalType;
import com.correai.api.domain.port.in.stats.StatsSummary;

import java.util.List;

/**
 * Tools the language model may call while answering. Each instance is bound to a single authenticated user,
 * so the model never chooses whose data is read.
 */
public interface CoachToolbox {

    int MAX_RECENT_ACTIVITIES = 20;

    StatsSummary statsSummary();

    List<CoachActivity> recentActivities(int limit);

    List<CoachGoal> activeGoals();

    /**
     * Records a goal suggestion to be confirmed by the user. Nothing is persisted.
     *
     * @return a short message for the model describing the outcome
     */
    String proposeGoal(GoalType type, GoalPeriod period, Double target);
}
