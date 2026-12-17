package com.correai.api.domain.port.out.coach;

import com.correai.api.domain.model.coach.CoachMessage;

import java.util.List;

/**
 * Outbound port to a language model able to call the tools of a {@link CoachToolbox}.
 */
public interface CoachModelPort {

    /**
     * @param history previous messages of the conversation, oldest first
     * @return the final text answer of the model
     * @throws com.correai.api.domain.model.coach.CoachUnavailableException when the model cannot answer
     */
    String chat(String systemPrompt, List<CoachMessage> history, String userMessage, CoachToolbox toolbox);
}
