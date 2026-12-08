package com.furelise.skillmanagement.skillrequest.service;

import com.furelise.skillmanagement.skillrequest.dto.BountyClaimItem;
import com.furelise.skillmanagement.skillrequest.dto.BountyDisputeItem;
import com.furelise.skillmanagement.skillrequest.model.SkillRequest;
import com.furelise.skillmanagement.user.model.User;

import java.time.Instant;
import java.util.List;

/**
 * Skill Market bounty (BA §11): stake (escrow) → claim → creator decides
 * within 7 days → payout split (§11.2) or auto-award / refund. Disputes
 * lock the points until an admin resolves them.
 */
public interface BountyService {

    int MIN_BOUNTY_POINTS = 50;
    int MAX_BOUNTY_POINTS = 5000;
    int BOUNTY_DURATION_DAYS = 14;
    int CLAIM_DECISION_DAYS = 7;

    /**
     * Stakes a bounty on a just-created request, inside the create
     * transaction: insufficient points roll back the whole request.
     */
    void stakeOnCreate(SkillRequest request, User creator, int points);

    /** Stakes / re-stakes on an existing request (creator only). */
    void stake(Long requestId, User user, int points);

    /** Claims the bounty with a skill; returns the claim id. */
    Long claim(Long requestId, Long skillId, User claimant);

    List<BountyClaimItem> listClaims(Long requestId, User viewer);

    void acceptClaim(Long claimId, User user);

    void rejectClaim(Long claimId, User user, String reason);

    void disputeClaim(Long claimId, User user, String reason);

    List<BountyDisputeItem> listDisputes();

    /** decision: AWARD | REFUND | REJECT_CLAIM. */
    void resolveDispute(Long claimId, User admin, String decision, String note);

    /**
     * Idempotent lazy/nightly evaluation: auto-award an overdue eligible
     * claim, or refund an expired stake. Safe to run repeatedly — status
     * check under the request row lock + ledger idempotency keys.
     */
    void evaluateBounty(Long requestId, Instant now);

    /** Request ids with an ACTIVE bounty (for the nightly job). */
    List<Long> activeBountyRequestIds();
}
