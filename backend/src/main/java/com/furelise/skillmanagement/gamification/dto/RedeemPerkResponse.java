package com.furelise.skillmanagement.gamification.dto;

import java.time.Instant;

/** Result of a perk redemption (points already deducted, no refund). */
public record RedeemPerkResponse(
        String code,
        int balance,
        Instant expiresAt,
        Long refSkillId
) {
}
