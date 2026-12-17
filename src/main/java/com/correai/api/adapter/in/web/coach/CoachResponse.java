package com.correai.api.adapter.in.web.coach;

import com.correai.api.adapter.in.web.activity.PaceFormatter;
import com.correai.api.domain.model.coach.CoachReply;
import com.correai.api.domain.model.coach.GoalSuggestion;
import com.correai.api.domain.model.goal.GoalPeriod;
import com.correai.api.domain.model.goal.GoalType;

/**
 * {@code suggestedGoal} is null when the coach did not propose a goal. Its {@code type}, {@code period} and
 * {@code target} can be sent as-is to {@code POST /goals} once the user confirms.
 */
public record CoachResponse(String answer, SuggestedGoal suggestedGoal) {

    public static CoachResponse from(CoachReply reply) {
        return new CoachResponse(reply.answer(),
                reply.suggestedGoal() == null ? null : SuggestedGoal.from(reply.suggestedGoal()));
    }

    /** For {@code AVG_PACE}, {@code target} is seconds per km and {@code targetPace} is the same value as mm:ss. */
    public record SuggestedGoal(GoalType type, GoalPeriod period, double target, String targetPace) {

        static SuggestedGoal from(GoalSuggestion suggestion) {
            String pace = suggestion.type() == GoalType.AVG_PACE
                    ? PaceFormatter.format((int) suggestion.target()) : null;
            return new SuggestedGoal(suggestion.type(), suggestion.period(), suggestion.target(), pace);
        }
    }
}
