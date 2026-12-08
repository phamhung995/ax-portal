package com.furelise.skillmanagement.skillrequest.dto;

import java.time.Instant;

/** One bounty claim row (GET /api/v1/skill-requests/{id}/claims). */
public record BountyClaimItem(
        Long id,
        Long skillId,
        String skillName,
        String skillStatus,
        Long claimantId,
        String claimantName,
        String claimType,
        String status,
        Instant decideBy,
        Instant createdAt,
        String rejectReason,
        String disputeReason
) {
}
