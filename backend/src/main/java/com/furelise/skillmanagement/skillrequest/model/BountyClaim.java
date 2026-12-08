package com.furelise.skillmanagement.skillrequest.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

/**
 * One claim on a request's bounty (BA §11). claim_type BUILD = claimant's
 * own skill created after the stake; MATCH = an existing skill (own or
 * someone else's). Status: PENDING | ACCEPTED | REJECTED | DISPUTED |
 * AUTO_AWARDED. While DISPUTED the staked points stay locked.
 */
@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
@Entity
@Table(name = "bounty_claims")
public class BountyClaim {

    public static final String TYPE_BUILD = "BUILD";
    public static final String TYPE_MATCH = "MATCH";

    public static final String STATUS_PENDING = "PENDING";
    public static final String STATUS_ACCEPTED = "ACCEPTED";
    public static final String STATUS_REJECTED = "REJECTED";
    public static final String STATUS_DISPUTED = "DISPUTED";
    public static final String STATUS_AUTO_AWARDED = "AUTO_AWARDED";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "request_id", nullable = false)
    private Long requestId;

    @Column(name = "skill_id", nullable = false)
    private Long skillId;

    @Column(name = "claimant_id", nullable = false)
    private Long claimantId;

    @Column(name = "claim_type", nullable = false, length = 10)
    private String claimType;

    @Column(nullable = false, length = 20)
    @Builder.Default
    private String status = STATUS_PENDING;

    /** Creator decision deadline (claim time + 7 days); silence auto-awards. */
    @Column(name = "decide_by")
    private Instant decideBy;

    @Column(name = "decided_at")
    private Instant decidedAt;

    @Column(name = "reject_reason", length = 500)
    private String rejectReason;

    @Column(name = "dispute_reason", length = 500)
    private String disputeReason;

    @Column(name = "disputed_by")
    private Long disputedBy;

    /** AWARD | REFUND | REJECT_CLAIM (admin dispute resolution). */
    @Column(name = "admin_decision", length = 20)
    private String adminDecision;

    @Column(name = "admin_note", length = 500)
    private String adminNote;

    @Column(name = "resolved_by")
    private Long resolvedBy;

    @Column(name = "resolved_at")
    private Instant resolvedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @jakarta.persistence.PrePersist
    protected void onCreate() {
        if (createdAt == null) {
            createdAt = Instant.now();
        }
    }
}
