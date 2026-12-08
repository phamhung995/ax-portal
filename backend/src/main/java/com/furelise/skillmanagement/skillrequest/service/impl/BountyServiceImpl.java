package com.furelise.skillmanagement.skillrequest.service.impl;

import com.furelise.skillmanagement.audit.service.AuditService;
import com.furelise.skillmanagement.exception.BusinessErrorCode;
import com.furelise.skillmanagement.exception.BusinessException;
import com.furelise.skillmanagement.gamification.service.GamificationRules;
import com.furelise.skillmanagement.gamification.service.GamificationService;
import com.furelise.skillmanagement.gamification.service.PointsService;
import com.furelise.skillmanagement.skill.model.Skill;
import com.furelise.skillmanagement.skill.repository.SkillRepository;
import com.furelise.skillmanagement.skillrequest.dto.BountyClaimItem;
import com.furelise.skillmanagement.skillrequest.dto.BountyDisputeItem;
import com.furelise.skillmanagement.skillrequest.model.BountyClaim;
import com.furelise.skillmanagement.skillrequest.model.SkillRequest;
import com.furelise.skillmanagement.skillrequest.repository.BountyClaimRepository;
import com.furelise.skillmanagement.skillrequest.repository.SkillRequestRepository;
import com.furelise.skillmanagement.skillrequest.service.BountyService;
import com.furelise.skillmanagement.user.model.User;
import com.furelise.skillmanagement.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Bounty implementation (BA §11). State transitions lock the skill_requests
 * row (PESSIMISTIC_WRITE) so accept / auto-award / refund / dispute-resolve
 * can never race each other into a double payout; ledger idempotency keys
 * are the second line of defence.
 *
 * <p>Stake/refund idempotency keys are scoped to the stake ROUND
 * (BOUNTY_STAKE:{requestId}:{stakedAtMillis}) rather than just the request:
 * a request can be re-staked after a refund, and a bare
 * BOUNTY_STAKE:{requestId} key would make the second stake a silent no-op
 * (points never deducted) and the second refund never pay out.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BountyServiceImpl implements BountyService {

    /** Anti-fraud: max accepted claims per (creator, claimant) pair / 30d. */
    private static final int PAIR_LIMIT = 5;
    private static final int PAIR_WINDOW_DAYS = 30;

    private final SkillRequestRepository skillRequestRepository;
    private final BountyClaimRepository claimRepository;
    private final SkillRepository skillRepository;
    private final UserRepository userRepository;
    private final PointsService pointsService;
    private final GamificationService gamificationService;
    private final AuditService auditService;

    /** Injectable for tests. */
    private Clock clock = Clock.system(GamificationRules.ZONE);

    public void setClock(Clock clock) {
        this.clock = clock;
    }

    private Instant now() {
        return Instant.now(clock);
    }

    // ------------------------------------------------------------------
    // Stake
    // ------------------------------------------------------------------

    @Override
    @Transactional
    public void stakeOnCreate(SkillRequest request, User creator, int points) {
        validatePoints(points);
        applyStake(request, creator.getId(), points, now());
        skillRequestRepository.save(request);
    }

    @Override
    @Transactional
    public void stake(Long requestId, User user, int points) {
        validatePoints(points);
        SkillRequest request = lockRequest(requestId);
        if (!request.getCreatedBy().equals(user.getId())) {
            throw new BusinessException(BusinessErrorCode.BOUNTY_CLAIM_FORBIDDEN,
                    "Only the request creator can stake a bounty");
        }
        String status = request.getBountyStatus();
        if (!SkillRequest.BOUNTY_NONE.equals(status)
                && !SkillRequest.BOUNTY_REFUNDED.equals(status)
                && !SkillRequest.BOUNTY_EXPIRED.equals(status)) {
            throw new BusinessException(BusinessErrorCode.BOUNTY_ALREADY_ACTIVE,
                    "This request already has an active or fulfilled bounty");
        }
        if (SkillRequest.FULFILLMENT_FULFILLED.equals(request.getFulfillmentStatus())) {
            throw new BusinessException(BusinessErrorCode.BOUNTY_NOT_ACTIVE,
                    "This request is already fulfilled");
        }
        applyStake(request, user.getId(), points, now());
        skillRequestRepository.save(request);
    }

    /** Deducts the stake into escrow and arms the 14-day window. */
    private void applyStake(SkillRequest request, Long creatorId, int points, Instant now) {
        request.setBountyPoints(points);
        request.setBountyStatus(SkillRequest.BOUNTY_ACTIVE);
        request.setBountyStakedAt(now);
        request.setBountyExpiresAt(now.plus(Duration.ofDays(BOUNTY_DURATION_DAYS)));
        // Escrow: points leave the balance immediately (ledger BOUNTY_STAKE).
        // INSUFFICIENT_POINTS propagates and rolls back the transaction —
        // on create, that includes the request itself.
        pointsService.spend(creatorId, GamificationRules.TYPE_BOUNTY_STAKE, points,
                "SKILL_REQUEST", request.getId(),
                "BOUNTY_STAKE:" + request.getId() + ":" + now.toEpochMilli(),
                "Treo thưởng cho skill request");
    }

    private void validatePoints(int points) {
        if (points < MIN_BOUNTY_POINTS || points > MAX_BOUNTY_POINTS) {
            throw new BusinessException(BusinessErrorCode.BOUNTY_POINTS_INVALID,
                    "Bounty points must be between " + MIN_BOUNTY_POINTS
                            + " and " + MAX_BOUNTY_POINTS);
        }
    }

    // ------------------------------------------------------------------
    // Claim
    // ------------------------------------------------------------------

    @Override
    @Transactional
    public Long claim(Long requestId, Long skillId, User claimant) {
        SkillRequest request = lockRequest(requestId);
        Instant now = now();
        if (!SkillRequest.BOUNTY_ACTIVE.equals(request.getBountyStatus())
                || (request.getBountyExpiresAt() != null
                        && now.isAfter(request.getBountyExpiresAt()))) {
            throw new BusinessException(BusinessErrorCode.BOUNTY_NOT_ACTIVE,
                    "This request has no active bounty");
        }
        // The one hard ban (BA §11.2): never claim your own request's bounty.
        if (request.getCreatedBy().equals(claimant.getId())) {
            throw new BusinessException(BusinessErrorCode.BOUNTY_SELF_CLAIM_FORBIDDEN,
                    "You cannot claim the bounty on your own request");
        }
        if (skillId == null) {
            throw new BusinessException(BusinessErrorCode.BOUNTY_SKILL_NOT_ELIGIBLE,
                    "skillId is required");
        }
        Skill skill = skillRepository.findById(skillId)
                .filter(s -> !"Y".equals(s.getDeletedYn()))
                .orElseThrow(() -> new BusinessException(BusinessErrorCode.SKILL_NOT_FOUND,
                        "Skill not found: " + skillId));
        String claimType;
        if (claimant.getId().equals(skill.getCreatedBy())) {
            // Own skill: APPROVED, or still PENDING_APPROVAL (it must be
            // APPROVED before any payout). BUILD when created after the
            // stake, MATCH when it already existed.
            if (!Skill.STATUS_APPROVED.equals(skill.getApprovalStatus())
                    && !Skill.STATUS_PENDING_APPROVAL.equals(skill.getApprovalStatus())) {
                throw new BusinessException(BusinessErrorCode.BOUNTY_SKILL_NOT_ELIGIBLE,
                        "Your skill must be APPROVED or PENDING_APPROVAL to claim");
            }
            claimType = request.getBountyStakedAt() != null
                    && skill.getCreatedAt() != null
                    && !skill.getCreatedAt().isBefore(request.getBountyStakedAt())
                    ? BountyClaim.TYPE_BUILD : BountyClaim.TYPE_MATCH;
        } else {
            // Someone else's skill: MATCH only, and it must be APPROVED.
            if (!Skill.STATUS_APPROVED.equals(skill.getApprovalStatus())) {
                throw new BusinessException(BusinessErrorCode.BOUNTY_SKILL_NOT_ELIGIBLE,
                        "Only an APPROVED skill can be matched to a bounty");
            }
            claimType = BountyClaim.TYPE_MATCH;
        }
        if (claimRepository.existsByRequestIdAndSkillId(requestId, skillId)) {
            throw new BusinessException(BusinessErrorCode.BOUNTY_CLAIM_DUPLICATE,
                    "This skill has already claimed this bounty");
        }
        long pairAccepted = claimRepository.countAcceptedBetweenPairSince(
                request.getCreatedBy(), claimant.getId(),
                now.minus(Duration.ofDays(PAIR_WINDOW_DAYS)));
        if (pairAccepted >= PAIR_LIMIT) {
            throw new BusinessException(BusinessErrorCode.BOUNTY_PAIR_LIMIT_EXCEEDED,
                    "Too many accepted bounty claims between this pair in 30 days");
        }
        BountyClaim saved = claimRepository.save(BountyClaim.builder()
                .requestId(requestId)
                .skillId(skillId)
                .claimantId(claimant.getId())
                .claimType(claimType)
                .status(BountyClaim.STATUS_PENDING)
                .decideBy(now.plus(Duration.ofDays(CLAIM_DECISION_DAYS)))
                .createdAt(now)
                .build());
        return saved.getId();
    }

    @Override
    @Transactional(readOnly = true)
    public List<BountyClaimItem> listClaims(Long requestId, User viewer) {
        SkillRequest request = skillRequestRepository.findById(requestId)
                .orElseThrow(() -> new BusinessException(
                        BusinessErrorCode.SKILL_REQUEST_NOT_FOUND,
                        "Skill request not found: " + requestId));
        List<BountyClaim> claims = claimRepository.findByRequestIdOrderByCreatedAtAsc(requestId);
        Map<Long, Skill> skills = skillRepository.findByIdIn(
                        claims.stream().map(BountyClaim::getSkillId).distinct().toList())
                .stream().collect(Collectors.toMap(Skill::getId, Function.identity()));
        Map<Long, User> claimants = userRepository.findAllById(
                        claims.stream().map(BountyClaim::getClaimantId).distinct().toList())
                .stream().collect(Collectors.toMap(User::getId, Function.identity()));
        boolean viewerIsCreator = request.getCreatedBy().equals(viewer.getId());
        boolean viewerIsAdmin = isAdmin(viewer);
        // Transparency choice: every authenticated user sees the claim list,
        // but the dispute reason is only shown to the two parties + admin.
        return claims.stream().map(c -> {
            Skill skill = skills.get(c.getSkillId());
            User claimant = claimants.get(c.getClaimantId());
            boolean canSeeDispute = viewerIsCreator || viewerIsAdmin
                    || c.getClaimantId().equals(viewer.getId());
            return new BountyClaimItem(
                    c.getId(), c.getSkillId(),
                    skill != null ? skill.getName() : null,
                    skill != null ? skill.getApprovalStatus() : null,
                    c.getClaimantId(),
                    claimant != null ? claimant.getName() : null,
                    c.getClaimType(), c.getStatus(), c.getDecideBy(), c.getCreatedAt(),
                    c.getRejectReason(),
                    canSeeDispute ? c.getDisputeReason() : null);
        }).toList();
    }

    // ------------------------------------------------------------------
    // Decide: accept / reject / dispute
    // ------------------------------------------------------------------

    @Override
    @Transactional
    public void acceptClaim(Long claimId, User user) {
        BountyClaim claim = getClaim(claimId);
        SkillRequest request = lockRequest(claim.getRequestId());
        if (!request.getCreatedBy().equals(user.getId())) {
            throw new BusinessException(BusinessErrorCode.BOUNTY_CLAIM_FORBIDDEN,
                    "Only the request creator can accept a claim");
        }
        requirePendingActive(request, claim);
        requireNoDispute(request.getId());
        Skill skill = requireApprovedSkill(claim);
        payout(request, claim, skill, BountyClaim.STATUS_ACCEPTED, now());
    }

    @Override
    @Transactional
    public void rejectClaim(Long claimId, User user, String reason) {
        BountyClaim claim = getClaim(claimId);
        SkillRequest request = lockRequest(claim.getRequestId());
        if (!request.getCreatedBy().equals(user.getId())) {
            throw new BusinessException(BusinessErrorCode.BOUNTY_CLAIM_FORBIDDEN,
                    "Only the request creator can reject a claim");
        }
        if (!BountyClaim.STATUS_PENDING.equals(claim.getStatus())) {
            throw new BusinessException(BusinessErrorCode.BOUNTY_CLAIM_INVALID_STATE,
                    "Only a PENDING claim can be rejected");
        }
        claim.setStatus(BountyClaim.STATUS_REJECTED);
        claim.setRejectReason(trimToNull(reason));
        claim.setDecidedAt(now());
        claimRepository.save(claim);
    }

    @Override
    @Transactional
    public void disputeClaim(Long claimId, User user, String reason) {
        BountyClaim claim = getClaim(claimId);
        SkillRequest request = lockRequest(claim.getRequestId());
        if (!request.getCreatedBy().equals(user.getId())
                && !claim.getClaimantId().equals(user.getId())) {
            throw new BusinessException(BusinessErrorCode.BOUNTY_CLAIM_FORBIDDEN,
                    "Only the request creator or the claimant can dispute");
        }
        if (!SkillRequest.BOUNTY_ACTIVE.equals(request.getBountyStatus())) {
            throw new BusinessException(BusinessErrorCode.BOUNTY_NOT_ACTIVE,
                    "This bounty is no longer active");
        }
        if (!BountyClaim.STATUS_PENDING.equals(claim.getStatus())
                && !BountyClaim.STATUS_REJECTED.equals(claim.getStatus())) {
            throw new BusinessException(BusinessErrorCode.BOUNTY_CLAIM_INVALID_STATE,
                    "Only a PENDING or REJECTED claim can be disputed");
        }
        // Points stay locked in escrow until an admin resolves the dispute.
        claim.setStatus(BountyClaim.STATUS_DISPUTED);
        claim.setDisputeReason(trimToNull(reason));
        claim.setDisputedBy(user.getId());
        claimRepository.save(claim);
    }

    // ------------------------------------------------------------------
    // Admin disputes
    // ------------------------------------------------------------------

    @Override
    @Transactional(readOnly = true)
    public List<BountyDisputeItem> listDisputes() {
        List<BountyClaim> disputed = claimRepository
                .findByStatusOrderByCreatedAtAsc(BountyClaim.STATUS_DISPUTED);
        Map<Long, SkillRequest> requests = skillRequestRepository.findAllById(
                        disputed.stream().map(BountyClaim::getRequestId).distinct().toList())
                .stream().collect(Collectors.toMap(SkillRequest::getId, Function.identity()));
        Map<Long, Skill> skills = skillRepository.findByIdIn(
                        disputed.stream().map(BountyClaim::getSkillId).distinct().toList())
                .stream().collect(Collectors.toMap(Skill::getId, Function.identity()));
        java.util.Set<Long> userIds = new java.util.HashSet<>();
        disputed.forEach(c -> userIds.add(c.getClaimantId()));
        requests.values().forEach(r -> userIds.add(r.getCreatedBy()));
        Map<Long, User> users = userRepository.findAllById(userIds).stream()
                .collect(Collectors.toMap(User::getId, Function.identity()));
        return disputed.stream().map(c -> {
            SkillRequest request = requests.get(c.getRequestId());
            Skill skill = skills.get(c.getSkillId());
            User creator = request != null ? users.get(request.getCreatedBy()) : null;
            User claimant = users.get(c.getClaimantId());
            return new BountyDisputeItem(
                    c.getId(), c.getRequestId(),
                    request != null ? request.getTitle() : null,
                    request != null ? request.getBountyPoints() : null,
                    request != null ? request.getCreatedBy() : null,
                    creator != null ? creator.getName() : null,
                    c.getClaimantId(),
                    claimant != null ? claimant.getName() : null,
                    c.getSkillId(),
                    skill != null ? skill.getName() : null,
                    c.getClaimType(), c.getDisputeReason(), c.getDisputedBy(),
                    c.getCreatedAt());
        }).toList();
    }

    @Override
    @Transactional
    public void resolveDispute(Long claimId, User admin, String decision, String note) {
        BountyClaim claim = getClaim(claimId);
        SkillRequest request = lockRequest(claim.getRequestId());
        if (!BountyClaim.STATUS_DISPUTED.equals(claim.getStatus())) {
            throw new BusinessException(BusinessErrorCode.BOUNTY_CLAIM_INVALID_STATE,
                    "Only a DISPUTED claim can be resolved");
        }
        String normalized = decision == null ? "" : decision.trim().toUpperCase();
        Instant now = now();
        claim.setAdminDecision(normalized);
        claim.setAdminNote(trimToNull(note));
        claim.setResolvedBy(admin.getId());
        claim.setResolvedAt(now);
        switch (normalized) {
            case "AWARD" -> {
                if (!SkillRequest.BOUNTY_ACTIVE.equals(request.getBountyStatus())) {
                    throw new BusinessException(BusinessErrorCode.BOUNTY_NOT_ACTIVE,
                            "This bounty is no longer active");
                }
                Skill skill = requireApprovedSkill(claim);
                payout(request, claim, skill, BountyClaim.STATUS_ACCEPTED, now);
            }
            case "REFUND" -> {
                claim.setStatus(BountyClaim.STATUS_REJECTED);
                claim.setDecidedAt(now);
                claimRepository.save(claim);
                refund(request, now, "Admin hoàn điểm tranh chấp bounty");
                rejectOtherPending(request.getId(), claim.getId(),
                        "Bounty đã hoàn điểm sau tranh chấp", now);
            }
            case "REJECT_CLAIM" -> {
                // Claim rejected, bounty stays ACTIVE for other claims.
                claim.setStatus(BountyClaim.STATUS_REJECTED);
                claim.setDecidedAt(now);
                claimRepository.save(claim);
            }
            default -> throw new BusinessException(
                    BusinessErrorCode.BOUNTY_CLAIM_INVALID_STATE,
                    "Decision must be AWARD, REFUND or REJECT_CLAIM");
        }
        auditService.log(admin, "BOUNTY_DISPUTE_" + normalized, "BOUNTY_CLAIM",
                String.valueOf(claimId),
                "requestId=" + request.getId() + ", points=" + request.getBountyPoints()
                        + (note == null || note.isBlank() ? "" : ", note=" + note.trim()));
    }

    // ------------------------------------------------------------------
    // Auto-award / refund evaluation (nightly job + lazy on detail read)
    // ------------------------------------------------------------------

    @Override
    @Transactional
    public void evaluateBounty(Long requestId, Instant now) {
        SkillRequest request = skillRequestRepository.findForUpdate(requestId).orElse(null);
        if (request == null
                || !SkillRequest.BOUNTY_ACTIVE.equals(request.getBountyStatus())) {
            return;
        }
        List<BountyClaim> claims = claimRepository.findByRequestIdOrderByCreatedAtAsc(requestId);
        // A dispute freezes everything: points stay locked for the admin.
        if (claims.stream().anyMatch(c -> BountyClaim.STATUS_DISPUTED.equals(c.getStatus()))) {
            return;
        }
        List<BountyClaim> pending = claims.stream()
                .filter(c -> BountyClaim.STATUS_PENDING.equals(c.getStatus()))
                .toList();
        // (a) Creator silent past a claim's 7-day deadline and the skill is
        // APPROVED → auto-award the earliest such claim (BA §11.3).
        for (BountyClaim claim : pending) {
            if (claim.getDecideBy() != null && now.isAfter(claim.getDecideBy())) {
                Skill skill = skillRepository.findById(claim.getSkillId()).orElse(null);
                if (skill != null && Skill.STATUS_APPROVED.equals(skill.getApprovalStatus())
                        && !"Y".equals(skill.getDeletedYn())) {
                    payout(request, claim, skill, BountyClaim.STATUS_AUTO_AWARDED, now);
                    return;
                }
            }
        }
        // (b) Stake expired and no pending claim is still inside its
        // decision window → refund the creator. (A pending claim whose
        // deadline is still ahead keeps the escrow alive past day 14.)
        boolean expired = request.getBountyExpiresAt() != null
                && now.isAfter(request.getBountyExpiresAt());
        boolean anyPendingInWindow = pending.stream()
                .anyMatch(c -> c.getDecideBy() != null && now.isBefore(c.getDecideBy()));
        if (expired && !anyPendingInWindow) {
            refund(request, now, "Bounty hết hạn, hoàn điểm");
            rejectOtherPending(requestId, null, "Bounty đã hết hạn", now);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public List<Long> activeBountyRequestIds() {
        return skillRequestRepository.findByBountyStatus(SkillRequest.BOUNTY_ACTIVE)
                .stream().map(SkillRequest::getId).toList();
    }

    // ------------------------------------------------------------------
    // Payout / refund internals
    // ------------------------------------------------------------------

    /**
     * Pays the escrow out (BA §11.2): claimant's own skill → 100% to the
     * claimant; MATCH of someone else's skill → author floor(70%), claimant
     * the remainder, so the split always sums to the stake. Plus the +80
     * fulfill reward to the claimant (same FULFILL:{requestId} key as the
     * non-bounty fulfillment paths — never paid twice).
     */
    private void payout(SkillRequest request, BountyClaim claim, Skill skill,
                        String claimStatus, Instant now) {
        int points = request.getBountyPoints() == null ? 0 : request.getBountyPoints();
        Long authorId = skill.getCreatedBy();
        if (authorId != null && authorId.equals(claim.getClaimantId())) {
            awardBounty(claim, claim.getClaimantId(), points);
        } else {
            int authorShare = (int) Math.floor(points * 0.7);
            int claimantShare = points - authorShare;
            if (authorId != null && authorShare > 0) {
                awardBounty(claim, authorId, authorShare);
            }
            if (claimantShare > 0) {
                awardBounty(claim, claim.getClaimantId(), claimantShare);
            }
        }
        pointsService.award(claim.getClaimantId(),
                GamificationRules.TYPE_FULFILL_REQUEST,
                GamificationRules.POINTS_FULFILL,
                "SKILL_REQUEST", request.getId(),
                "FULFILL:" + request.getId(), "Đáp ứng skill request (bounty)");
        gamificationService.awardAchievement(claim.getClaimantId(),
                GamificationRules.ACH_FIRST_STEP);

        claim.setStatus(claimStatus);
        claim.setDecidedAt(now);
        claimRepository.save(claim);

        request.setBountyStatus(SkillRequest.BOUNTY_FULFILLED);
        request.setFulfillmentStatus(SkillRequest.FULFILLMENT_FULFILLED);
        request.setFulfilledSkillId(claim.getSkillId());
        request.setFulfilledAt(now);
        request.setFulfillmentDeadline(null);
        skillRequestRepository.save(request);

        rejectOtherPending(request.getId(), claim.getId(),
                "Bounty đã trao cho claim khác", now);
    }

    private void awardBounty(BountyClaim claim, Long recipientId, int amount) {
        if (amount <= 0) {
            return;
        }
        pointsService.award(recipientId, GamificationRules.TYPE_BOUNTY_AWARD, amount,
                "BOUNTY_CLAIM", claim.getId(),
                "BOUNTY_AWARD:" + claim.getId() + ":" + recipientId,
                "Nhận thưởng bounty");
    }

    /** Refunds the whole stake to the creator; bounty closes as REFUNDED. */
    private void refund(SkillRequest request, Instant now, String note) {
        int points = request.getBountyPoints() == null ? 0 : request.getBountyPoints();
        long round = request.getBountyStakedAt() == null ? 0
                : request.getBountyStakedAt().toEpochMilli();
        if (points > 0) {
            pointsService.award(request.getCreatedBy(),
                    GamificationRules.TYPE_BOUNTY_REFUND, points,
                    "SKILL_REQUEST", request.getId(),
                    "BOUNTY_REFUND:" + request.getId() + ":" + round, note);
        }
        // REFUNDED (not EXPIRED) for both expiry and admin refunds — one
        // terminal state meaning "stake returned, may re-stake"; the ledger
        // note carries the reason.
        request.setBountyStatus(SkillRequest.BOUNTY_REFUNDED);
        skillRequestRepository.save(request);
    }

    private void rejectOtherPending(Long requestId, Long exceptClaimId,
                                    String reason, Instant now) {
        for (BountyClaim other : claimRepository.findByRequestIdOrderByCreatedAtAsc(requestId)) {
            if (BountyClaim.STATUS_PENDING.equals(other.getStatus())
                    && (exceptClaimId == null || !exceptClaimId.equals(other.getId()))) {
                other.setStatus(BountyClaim.STATUS_REJECTED);
                other.setRejectReason(reason);
                other.setDecidedAt(now);
                claimRepository.save(other);
            }
        }
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    private SkillRequest lockRequest(Long requestId) {
        return skillRequestRepository.findForUpdate(requestId)
                .orElseThrow(() -> new BusinessException(
                        BusinessErrorCode.SKILL_REQUEST_NOT_FOUND,
                        "Skill request not found: " + requestId));
    }

    private BountyClaim getClaim(Long claimId) {
        return claimRepository.findById(claimId)
                .orElseThrow(() -> new BusinessException(
                        BusinessErrorCode.BOUNTY_CLAIM_NOT_FOUND,
                        "Bounty claim not found: " + claimId));
    }

    private void requirePendingActive(SkillRequest request, BountyClaim claim) {
        if (!SkillRequest.BOUNTY_ACTIVE.equals(request.getBountyStatus())) {
            throw new BusinessException(BusinessErrorCode.BOUNTY_NOT_ACTIVE,
                    "This bounty is no longer active");
        }
        if (!BountyClaim.STATUS_PENDING.equals(claim.getStatus())) {
            throw new BusinessException(BusinessErrorCode.BOUNTY_CLAIM_INVALID_STATE,
                    "Only a PENDING claim can be accepted");
        }
    }

    /** While any claim is disputed the escrow is frozen — no payout to others. */
    private void requireNoDispute(Long requestId) {
        boolean disputed = claimRepository.findByRequestIdOrderByCreatedAtAsc(requestId)
                .stream().anyMatch(c -> BountyClaim.STATUS_DISPUTED.equals(c.getStatus()));
        if (disputed) {
            throw new BusinessException(BusinessErrorCode.BOUNTY_CLAIM_INVALID_STATE,
                    "A disputed claim is locking this bounty");
        }
    }

    private Skill requireApprovedSkill(BountyClaim claim) {
        Skill skill = skillRepository.findById(claim.getSkillId())
                .filter(s -> !"Y".equals(s.getDeletedYn()))
                .orElseThrow(() -> new BusinessException(BusinessErrorCode.SKILL_NOT_FOUND,
                        "Skill not found: " + claim.getSkillId()));
        if (!Skill.STATUS_APPROVED.equals(skill.getApprovalStatus())) {
            throw new BusinessException(BusinessErrorCode.BOUNTY_SKILL_NOT_ELIGIBLE,
                    "The claimed skill must be APPROVED before payout");
        }
        return skill;
    }

    private static String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static boolean isAdmin(User user) {
        return user.getRole() != null && "ADMIN_USER".equals(user.getRole().getName());
    }
}
