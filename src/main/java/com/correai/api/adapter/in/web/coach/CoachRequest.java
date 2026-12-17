package com.correai.api.adapter.in.web.coach;

import com.correai.api.domain.model.coach.CoachMessage;
import com.correai.api.domain.port.in.coach.AskCoachUseCase;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * {@code history} holds the previous messages of the conversation, oldest first; it is optional.
 */
public record CoachRequest(
        @NotBlank @Size(max = AskCoachUseCase.MAX_QUESTION_LENGTH) String question,
        @Valid @Size(max = AskCoachUseCase.MAX_HISTORY_MESSAGES) List<@NotNull HistoryMessage> history
) {

    List<CoachMessage> toHistory() {
        return history == null ? List.of()
                : history.stream().map(message -> new CoachMessage(message.role(), message.content())).toList();
    }

    public record HistoryMessage(
            @NotNull CoachMessage.Role role,
            @NotBlank @Size(max = CoachMessage.MAX_CONTENT_LENGTH) String content
    ) {
    }
}
