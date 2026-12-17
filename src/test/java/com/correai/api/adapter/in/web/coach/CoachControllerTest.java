package com.correai.api.adapter.in.web.coach;

import com.correai.api.adapter.in.web.config.UserContextInterceptor;
import com.correai.api.adapter.in.web.config.WebConfig;
import com.correai.api.domain.model.coach.CoachMessage;
import com.correai.api.domain.model.coach.CoachReply;
import com.correai.api.domain.model.coach.CoachUnavailableException;
import com.correai.api.domain.model.coach.GoalSuggestion;
import com.correai.api.domain.model.goal.GoalPeriod;
import com.correai.api.domain.model.goal.GoalType;
import com.correai.api.domain.port.in.coach.AskCoachUseCase;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = CoachController.class,
        excludeFilters = @ComponentScan.Filter(type = FilterType.ASSIGNABLE_TYPE,
                classes = {UserContextInterceptor.class, WebConfig.class}))
class CoachControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AskCoachUseCase askCoachUseCase;

    private final UUID userId = UUID.randomUUID();

    @Test
    void ask_shouldReturnAnswerWithoutSuggestion() throws Exception {
        when(askCoachUseCase.ask(userId, "Como estou?", List.of())).thenReturn(new CoachReply("Muito bem!", null));

        mockMvc.perform(post("/coach/ask")
                        .requestAttr("userId", userId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"Como estou?\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.answer").value("Muito bem!"))
                .andExpect(jsonPath("$.suggestedGoal").isEmpty());
    }

    @Test
    void ask_shouldForwardHistory() throws Exception {
        List<CoachMessage> history = List.of(
                new CoachMessage(CoachMessage.Role.USER, "Quanto corri?"),
                new CoachMessage(CoachMessage.Role.ASSISTANT, "12 km."));
        when(askCoachUseCase.ask(userId, "E no mês?", history)).thenReturn(new CoachReply("40 km.", null));

        mockMvc.perform(post("/coach/ask")
                        .requestAttr("userId", userId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"question":"E no mês?","history":[
                                  {"role":"USER","content":"Quanto corri?"},
                                  {"role":"ASSISTANT","content":"12 km."}]}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.answer").value("40 km."));
    }

    @Test
    void ask_withInvalidHistory_shouldReturnBadRequest() throws Exception {
        String tooMany = String.join(",", java.util.Collections.nCopies(
                AskCoachUseCase.MAX_HISTORY_MESSAGES + 1, "{\"role\":\"USER\",\"content\":\"oi\"}"));

        mockMvc.perform(post("/coach/ask")
                        .requestAttr("userId", userId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"Oi\",\"history\":[" + tooMany + "]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.history").exists());

        mockMvc.perform(post("/coach/ask")
                        .requestAttr("userId", userId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"Oi\",\"history\":[{\"role\":\"USER\",\"content\":\" \"}]}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/coach/ask")
                        .requestAttr("userId", userId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"Oi\",\"history\":[{\"role\":\"SYSTEM\",\"content\":\"x\"}]}"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(askCoachUseCase);
    }

    @Test
    void ask_shouldReturnSuggestedGoal() throws Exception {
        when(askCoachUseCase.ask(eq(userId), any(), any())).thenReturn(new CoachReply("Tente este pace.",
                new GoalSuggestion(GoalType.AVG_PACE, GoalPeriod.MONTHLY, 330)));

        mockMvc.perform(post("/coach/ask")
                        .requestAttr("userId", userId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"Sugira uma meta\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.suggestedGoal.type").value("AVG_PACE"))
                .andExpect(jsonPath("$.suggestedGoal.period").value("MONTHLY"))
                .andExpect(jsonPath("$.suggestedGoal.target").value(330.0))
                .andExpect(jsonPath("$.suggestedGoal.targetPace").value("05:30"));
    }

    @Test
    void ask_withInvalidQuestion_shouldReturnBadRequest() throws Exception {
        mockMvc.perform(post("/coach/ask")
                        .requestAttr("userId", userId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"" + "a".repeat(501) + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.question").exists());

        mockMvc.perform(post("/coach/ask")
                        .requestAttr("userId", userId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\" \"}"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(askCoachUseCase);
    }

    @Test
    void ask_whenCoachUnavailable_shouldReturnServiceUnavailable() throws Exception {
        when(askCoachUseCase.ask(any(), any(), any())).thenThrow(new CoachUnavailableException());

        mockMvc.perform(post("/coach/ask")
                        .requestAttr("userId", userId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"Oi\"}"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.title").value("Service Unavailable"));
    }
}
