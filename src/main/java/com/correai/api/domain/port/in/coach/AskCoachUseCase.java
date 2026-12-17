package com.correai.api.domain.port.in.coach;

import com.correai.api.domain.model.coach.CoachReply;

import java.util.UUID;

/**
 * Inbound port (use case): answers a question of the user using their own training data.
 */
public interface AskCoachUseCase {

    int MAX_QUESTION_LENGTH = 500;

    CoachReply ask(UUID userId, String question);
}
