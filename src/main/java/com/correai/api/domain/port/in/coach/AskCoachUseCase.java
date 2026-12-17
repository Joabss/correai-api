package com.correai.api.domain.port.in.coach;

import com.correai.api.domain.model.coach.CoachMessage;
import com.correai.api.domain.model.coach.CoachReply;

import java.util.List;
import java.util.UUID;

/**
 * Inbound port (use case): answers a question of the user using their own training data. The conversation
 * is stateless on the server: the client sends the previous messages, oldest first.
 */
public interface AskCoachUseCase {

    int MAX_QUESTION_LENGTH = 500;
    int MAX_HISTORY_MESSAGES = 10;

    CoachReply ask(UUID userId, String question, List<CoachMessage> history);
}
