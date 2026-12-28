package com.foodya.backend.application.dto;

import java.util.List;
import java.util.UUID;

/** Only server-validated choices are used for relative requests, never names from generated prose. */
public record AiPreviousTurn(String prompt, List<UUID> chosenIds) {
    public AiPreviousTurn {
        chosenIds = List.copyOf(chosenIds);
    }
}
