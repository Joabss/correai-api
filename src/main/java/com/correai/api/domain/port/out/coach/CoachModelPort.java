package com.correai.api.domain.port.out.coach;

/**
 * Outbound port to a language model able to call the tools of a {@link CoachToolbox}.
 */
public interface CoachModelPort {

    /**
     * @return the final text answer of the model
     * @throws com.correai.api.domain.model.coach.CoachUnavailableException when the model cannot answer
     */
    String chat(String systemPrompt, String userMessage, CoachToolbox toolbox);
}
