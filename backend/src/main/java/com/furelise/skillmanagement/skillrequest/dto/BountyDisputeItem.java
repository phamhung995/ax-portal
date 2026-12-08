package com.furelise.skillmanagement.skillrequest.dto;

import java.time.Instant;

/** One disputed claim for the admin queue (GET /api/v1/admin/bounty/disputes). */
public record BountyDisputeItem(
        Long claimId,
        Long requestId,
        String requestTitle,
        Integer bountyPoints,
        Long creatorId,
        String creatorName,
        Long claimantId,
        String claimantName,
        Long skillId,
        String skillName,
        String claimType,
        String disputeReason,
        Long disputedBy,
        Instant createdAt
) {
}
