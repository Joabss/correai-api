package com.correai.api.domain.model.coach;

public class CoachUnavailableException extends RuntimeException {

    public CoachUnavailableException() {
        super("Coach is temporarily unavailable");
    }
}
