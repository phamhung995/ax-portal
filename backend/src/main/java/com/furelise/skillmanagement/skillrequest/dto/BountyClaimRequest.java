package com.furelise.skillmanagement.skillrequest.dto;

/** POST /api/v1/skill-requests/{id}/claims body. */
public record BountyClaimRequest(Long skillId) {
}
