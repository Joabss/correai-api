package com.correai.api.adapter.in.web.coach;

import com.correai.api.domain.port.in.coach.AskCoachUseCase;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/coach")
@SecurityRequirement(name = "bearerAuth")
public class CoachController {

    private final AskCoachUseCase askCoachUseCase;

    public CoachController(AskCoachUseCase askCoachUseCase) {
        this.askCoachUseCase = askCoachUseCase;
    }

    @Operation(summary = "Asks the AI coach a question about the user's training; it may suggest a goal "
            + "that is only created after the user confirms it via POST /goals")
    @PostMapping("/ask")
    public CoachResponse ask(@RequestAttribute("userId") UUID userId, @Valid @RequestBody CoachRequest request) {
        return CoachResponse.from(askCoachUseCase.ask(userId, request.question(), request.toHistory()));
    }
}
