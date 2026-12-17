package com.correai.api.domain.model.coach;

import com.correai.api.domain.model.activity.ActivityType;
import com.correai.api.domain.model.activity.PerceivedEffort;
import com.correai.api.domain.model.activity.TrainingType;

import java.time.LocalDate;

/**
 * Minimal view of an activity shared with the language model. Identifiers and free-text notes are omitted
 * on purpose.
 */
public record CoachActivity(
        LocalDate date,
        ActivityType type,
        Double distanceKm,
        Integer durationSeconds,
        Integer avgPaceSecondsPerKm,
        TrainingType trainingType,
        PerceivedEffort perceivedEffort
) {
}
