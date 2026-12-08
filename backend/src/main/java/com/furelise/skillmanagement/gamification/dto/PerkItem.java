package com.furelise.skillmanagement.gamification.dto;

/** One perk catalog row for GET /api/v1/gamification/perks (BA FR-G4). */
public record PerkItem(
        String code,
        String name,
        String description,
        int cost,
        Integer durationDays,
        int ownedActiveCount
) {
}
