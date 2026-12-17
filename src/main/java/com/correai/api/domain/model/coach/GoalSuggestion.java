package com.correai.api.domain.model.coach;

import com.correai.api.domain.model.goal.GoalPeriod;
import com.correai.api.domain.model.goal.GoalType;

import java.util.Objects;

/**
 * Goal proposed by the coach. It is never persisted by the coach: the user must confirm it through the
 * regular goal creation flow.
 */
public record GoalSuggestion(GoalType type, GoalPeriod period, double target) {

    public GoalSuggestion {
        Objects.requireNonNull(type, "Goal type is required");
        Objects.requireNonNull(period, "Goal period is required");
        if (!Double.isFinite(target) || target <= 0) {
            throw new IllegalArgumentException("Target must be greater than zero");
        }
    }
}
