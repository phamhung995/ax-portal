package com.furelise.skillmanagement.gamification.dto;

import java.time.Instant;
import java.util.List;

/** GET /api/v1/gamification/me (BA FR-G1). */
public record GamificationMeResponse(
        int balance,
        boolean checkedInToday,
        int streak,
        int freezeCount,
        boolean earlyAccess,
        List<ActivePerk> activePerks,
        List<Achievement> achievements
) {
    public record ActivePerk(String code, String name, Instant expiresAt, Long refSkillId) {
    }

    public record Achievement(String code, Instant awardedAt) {
    }
}
