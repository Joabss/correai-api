package com.correai.api.domain.model.coach;

import com.correai.api.domain.model.goal.GoalPeriod;
import com.correai.api.domain.model.goal.GoalType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GoalSuggestionTest {

    @Test
    void shouldCreateValidSuggestion() {
        GoalSuggestion suggestion = new GoalSuggestion(GoalType.DISTANCE_KM, GoalPeriod.WEEKLY, 20);

        assertThat(suggestion.target()).isEqualTo(20);
    }

    @ParameterizedTest
    @ValueSource(doubles = {0, -1, Double.NaN, Double.POSITIVE_INFINITY})
    void shouldRejectInvalidTarget(double target) {
        assertThatThrownBy(() -> new GoalSuggestion(GoalType.DISTANCE_KM, GoalPeriod.WEEKLY, target))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldRejectMissingTypeOrPeriod() {
        assertThatThrownBy(() -> new GoalSuggestion(null, GoalPeriod.WEEKLY, 10))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new GoalSuggestion(GoalType.ACTIVITIES, null, 10))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void replyShouldRequireAnswer() {
        assertThatThrownBy(() -> new CoachReply(null, null)).isInstanceOf(NullPointerException.class);
        assertThat(new CoachReply("ok", null).suggestedGoal()).isNull();
    }
}
