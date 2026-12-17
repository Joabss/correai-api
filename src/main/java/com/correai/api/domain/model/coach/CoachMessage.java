package com.correai.api.domain.model.coach;

import java.util.Objects;

/**
 * Previous message of a coach conversation. The history is kept by the client and sent back on each
 * question, so it is untrusted input: the user's data must always come from the coach tools.
 */
public record CoachMessage(Role role, String content) {

    public static final int MAX_CONTENT_LENGTH = 2000;

    public enum Role { USER, ASSISTANT }

    public CoachMessage {
        Objects.requireNonNull(role, "Message role is required");
        if (content == null || content.isBlank()) {
            throw new IllegalArgumentException("Message content must not be blank");
        }
        content = content.strip();
        if (content.length() > MAX_CONTENT_LENGTH) {
            throw new IllegalArgumentException(
                    "Message content must have at most " + MAX_CONTENT_LENGTH + " characters");
        }
    }
}
