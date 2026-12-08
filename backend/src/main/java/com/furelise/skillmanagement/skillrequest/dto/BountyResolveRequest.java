package com.furelise.skillmanagement.skillrequest.dto;

/** Admin dispute resolution: decision AWARD | REFUND | REJECT_CLAIM. */
public record BountyResolveRequest(String decision, String note) {
}
