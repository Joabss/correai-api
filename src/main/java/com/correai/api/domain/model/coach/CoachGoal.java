package com.correai.api.domain.model.coach;

import com.correai.api.domain.model.goal.GoalPeriod;
import com.correai.api.domain.model.goal.GoalType;

import java.time.LocalDate;

/**
 * Minimal view of an active goal and its progress shared with the language model. For {@code AVG_PACE}
 * goals, {@code target} and {@code current} are seconds per km.
 */
public record CoachGoal(
        GoalType type,
        GoalPeriod period,
        double target,
        Double current,
        Double percentage,
        boolean achieved,
        LocalDate periodEnd
) {
}
