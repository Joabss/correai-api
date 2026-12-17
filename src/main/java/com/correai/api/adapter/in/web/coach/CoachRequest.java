package com.correai.api.adapter.in.web.coach;

import com.correai.api.domain.port.in.coach.AskCoachUseCase;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CoachRequest(
        @NotBlank @Size(max = AskCoachUseCase.MAX_QUESTION_LENGTH) String question
) {
}
