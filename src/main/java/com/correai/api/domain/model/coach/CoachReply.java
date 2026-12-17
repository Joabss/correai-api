package com.correai.api.domain.model.coach;

import java.util.Objects;

/**
 * Answer of the coach. {@code suggestedGoal} is null when the coach did not propose a goal.
 */
public record CoachReply(String answer, GoalSuggestion suggestedGoal) {

    public CoachReply {
        Objects.requireNonNull(answer);
    }
}
