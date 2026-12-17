package com.correai.api.domain.model.coach;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CoachMessageTest {

    @Test
    void shouldStripContent() {
        assertThat(new CoachMessage(CoachMessage.Role.USER, "  oi  ").content()).isEqualTo("oi");
    }

    @Test
    void shouldRejectInvalidMessages() {
        assertThatThrownBy(() -> new CoachMessage(null, "oi")).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new CoachMessage(CoachMessage.Role.USER, " "))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new CoachMessage(CoachMessage.Role.ASSISTANT, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new CoachMessage(CoachMessage.Role.ASSISTANT,
                "a".repeat(CoachMessage.MAX_CONTENT_LENGTH + 1)))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
