package com.furelise.skillmanagement.skillrequest;

import com.furelise.skillmanagement.audit.service.AuditService;
import com.furelise.skillmanagement.exception.BusinessErrorCode;
import com.furelise.skillmanagement.exception.BusinessException;
import com.furelise.skillmanagement.gamification.service.GamificationRules;
import com.furelise.skillmanagement.gamification.service.GamificationService;
import com.furelise.skillmanagement.gamification.service.PointsService;
import com.furelise.skillmanagement.skill.model.Skill;
import com.furelise.skillmanagement.skill.repository.SkillRepository;
import com.furelise.skillmanagement.skillrequest.model.BountyClaim;
import com.furelise.skillmanagement.skillrequest.model.SkillRequest;
import com.furelise.skillmanagement.skillrequest.repository.BountyClaimRepository;
import com.furelise.skillmanagement.skillrequest.repository.SkillRequestRepository;
import com.furelise.skillmanagement.skillrequest.service.impl.BountyServiceImpl;
import com.furelise.skillmanagement.user.model.User;
import com.furelise.skillmanagement.user.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Bounty lifecycle (BA §11): 70/30 split, 100% own skill, self-claim ban,
 * auto-award after 7 silent days, expiry refund, dispute lock + admin
 * resolution. Fixed clock: 2026-12-08 10:00 VN.
 */
@ExtendWith(MockitoExtension.class)
class BountyServiceTest {

    @Mock private SkillRequestRepository skillRequestRepository;
    @Mock private BountyClaimRepository claimRepository;
    @Mock private SkillRepository skillRepository;
    @Mock private UserRepository userRepository;
    @Mock private PointsService pointsService;
    @Mock private GamificationService gamificationService;
    @Mock private AuditService auditService;

    private BountyServiceImpl service;
    private Instant now;
    private SkillRequest request;
    private final User creator = User.builder().id(1L).name("Creator")
            .email("c@test.com").build();
    private final User claimant = User.builder().id(2L).name("Claimant")
            .email("cl@test.com").build();
    private final User admin = User.builder().id(9L).name("Admin")
            .email("a@test.com").build();

    @BeforeEach
    void setUp() {
        service = new BountyServiceImpl(skillRequestRepository, claimRepository,
                skillRepository, userRepository, pointsService,
                gamificationService, auditService);
        now = LocalDateTime.of(2026, 12, 8, 10, 0)
                .atZone(GamificationRules.ZONE).toInstant();
        service.setClock(Clock.fixed(now, GamificationRules.ZONE));
        request = SkillRequest.builder()
                .id(100L).title("Need a skill").createdBy(1L)
                .createdAt(now.minus(Duration.ofDays(2)))
                .fulfillmentStatus(SkillRequest.FULFILLMENT_OPEN)
                .bountyPoints(999)
                .bountyStatus(SkillRequest.BOUNTY_ACTIVE)
                .bountyStakedAt(now.minus(Duration.ofDays(1)))
                .bountyExpiresAt(now.plus(Duration.ofDays(13)))
                .build();
        lenient().when(skillRequestRepository.findForUpdate(100L))
                .thenReturn(Optional.of(request));
        lenient().when(skillRequestRepository.save(any()))
                .thenAnswer(inv -> inv.getArgument(0));
        lenient().when(claimRepository.save(any()))
                .thenAnswer(inv -> inv.getArgument(0));
    }

    private Skill skill(long authorId, String status) {
        return Skill.builder().id(10L).name("Answer")
                .approvalStatus(status).createdBy(authorId).deletedYn("N")
                .createdAt(now.minus(Duration.ofDays(5))).build();
    }

    private BountyClaim claim(String status) {
        return BountyClaim.builder()
                .id(50L).requestId(100L).skillId(10L).claimantId(2L)
                .claimType(BountyClaim.TYPE_MATCH).status(status)
                .decideBy(now.plus(Duration.ofDays(6)))
                .createdAt(now.minus(Duration.ofDays(1))).build();
    }

    // ---- payout split ----

    @Test
    void acceptMatchOfOthersSkillSplitsSeventyThirtySummingToStake() {
        BountyClaim claim = claim(BountyClaim.STATUS_PENDING);
        BountyClaim other = BountyClaim.builder()
                .id(51L).requestId(100L).skillId(11L).claimantId(3L)
                .claimType(BountyClaim.TYPE_MATCH)
                .status(BountyClaim.STATUS_PENDING)
                .createdAt(now).build();
        when(claimRepository.findById(50L)).thenReturn(Optional.of(claim));
        when(skillRepository.findById(10L))
                .thenReturn(Optional.of(skill(3L, Skill.STATUS_APPROVED)));
        when(claimRepository.findByRequestIdOrderByCreatedAtAsc(100L))
                .thenReturn(List.of(claim, other));

        service.acceptClaim(50L, creator);

        // 999 stake: author floor(70%) = 699, claimant remainder 300.
        verify(pointsService).award(eq(3L), eq("BOUNTY_AWARD"), eq(699),
                any(), any(), eq("BOUNTY_AWARD:50:3"), any());
        verify(pointsService).award(eq(2L), eq("BOUNTY_AWARD"), eq(300),
                any(), any(), eq("BOUNTY_AWARD:50:2"), any());
        // +80 fulfill reward to the claimant, idempotent per request.
        verify(pointsService).award(eq(2L), eq("FULFILL_REQUEST"), eq(80),
                any(), any(), eq("FULFILL:100"), any());
        verify(gamificationService).awardAchievement(2L, "FIRST_STEP");
        assertEquals(BountyClaim.STATUS_ACCEPTED, claim.getStatus());
        assertEquals(SkillRequest.BOUNTY_FULFILLED, request.getBountyStatus());
        assertEquals(SkillRequest.FULFILLMENT_FULFILLED, request.getFulfillmentStatus());
        assertEquals(10L, request.getFulfilledSkillId());
        assertEquals(BountyClaim.STATUS_REJECTED, other.getStatus());
        assertEquals("Bounty đã trao cho claim khác", other.getRejectReason());
    }

    @Test
    void acceptOwnSkillPaysClaimantOneHundredPercent() {
        request.setBountyPoints(1000);
        BountyClaim claim = claim(BountyClaim.STATUS_PENDING);
        when(claimRepository.findById(50L)).thenReturn(Optional.of(claim));
        when(skillRepository.findById(10L))
                .thenReturn(Optional.of(skill(2L, Skill.STATUS_APPROVED)));
        when(claimRepository.findByRequestIdOrderByCreatedAtAsc(100L))
                .thenReturn(List.of(claim));

        service.acceptClaim(50L, creator);

        verify(pointsService).award(eq(2L), eq("BOUNTY_AWARD"), eq(1000),
                any(), any(), eq("BOUNTY_AWARD:50:2"), any());
        verify(pointsService, times(2)).award(anyLong(), anyString(), anyInt(),
                any(), any(), any(), any()); // bounty + fulfill only
    }

    // ---- claim rules ----

    @Test
    void creatorCannotClaimOwnRequest() {
        BusinessException e = assertThrows(BusinessException.class,
                () -> service.claim(100L, 10L, creator));
        assertEquals(BusinessErrorCode.BOUNTY_SELF_CLAIM_FORBIDDEN, e.getCode());
    }

    @Test
    void claimWithOwnNewSkillIsBuild() {
        Skill own = skill(2L, Skill.STATUS_PENDING_APPROVAL);
        own.setCreatedAt(now); // created after the stake (staked yesterday)
        when(skillRepository.findById(10L)).thenReturn(Optional.of(own));
        when(claimRepository.existsByRequestIdAndSkillId(100L, 10L)).thenReturn(false);
        when(claimRepository.countAcceptedBetweenPairSince(eq(1L), eq(2L), any()))
                .thenReturn(0L);
        when(claimRepository.save(any())).thenAnswer(inv -> {
            BountyClaim c = inv.getArgument(0);
            c.setId(60L);
            return c;
        });
        Long claimId = service.claim(100L, 10L, claimant);
        assertEquals(60L, claimId);
        var captor = org.mockito.ArgumentCaptor.forClass(BountyClaim.class);
        verify(claimRepository).save(captor.capture());
        assertEquals(BountyClaim.TYPE_BUILD, captor.getValue().getClaimType());
        assertEquals(now.plus(Duration.ofDays(7)), captor.getValue().getDecideBy());
    }

    @Test
    void stakeBeyondBalancePropagatesInsufficientPoints() {
        SkillRequest fresh = SkillRequest.builder()
                .id(101L).title("T").createdBy(1L).createdAt(now).build();
        doThrow(new BusinessException(BusinessErrorCode.INSUFFICIENT_POINTS, "no"))
                .when(pointsService).spend(anyLong(), anyString(), anyInt(),
                        any(), any(), any(), any());
        BusinessException e = assertThrows(BusinessException.class,
                () -> service.stakeOnCreate(fresh, creator, 500));
        assertEquals(BusinessErrorCode.INSUFFICIENT_POINTS, e.getCode());
    }

    @Test
    void stakeOutOfRangeIsRejected() {
        BusinessException e = assertThrows(BusinessException.class,
                () -> service.stake(100L, creator, 10));
        assertEquals(BusinessErrorCode.BOUNTY_POINTS_INVALID, e.getCode());
    }

    // ---- auto-award / refund evaluation ----

    @Test
    void overdueEligibleClaimAutoAwards() {
        BountyClaim claim = claim(BountyClaim.STATUS_PENDING);
        claim.setDecideBy(now.minus(Duration.ofHours(1)));
        when(claimRepository.findByRequestIdOrderByCreatedAtAsc(100L))
                .thenReturn(List.of(claim));
        when(skillRepository.findById(10L))
                .thenReturn(Optional.of(skill(2L, Skill.STATUS_APPROVED)));

        service.evaluateBounty(100L, now);

        assertEquals(BountyClaim.STATUS_AUTO_AWARDED, claim.getStatus());
        assertEquals(SkillRequest.BOUNTY_FULFILLED, request.getBountyStatus());
        verify(pointsService).award(eq(2L), eq("BOUNTY_AWARD"), eq(999),
                any(), any(), any(), any());
    }

    @Test
    void expiredStakeRefundsCreatorAndEvaluateIsIdempotent() {
        request.setBountyExpiresAt(now.minus(Duration.ofHours(1)));
        when(claimRepository.findByRequestIdOrderByCreatedAtAsc(100L))
                .thenReturn(List.of());

        service.evaluateBounty(100L, now);
        // Second run sees REFUNDED and must not refund again.
        service.evaluateBounty(100L, now);

        assertEquals(SkillRequest.BOUNTY_REFUNDED, request.getBountyStatus());
        verify(pointsService, times(1)).award(eq(1L), eq("BOUNTY_REFUND"), eq(999),
                any(), any(), any(), any());
    }

    @Test
    void disputedClaimLocksPointsAgainstEvaluation() {
        request.setBountyExpiresAt(now.minus(Duration.ofHours(1)));
        BountyClaim disputed = claim(BountyClaim.STATUS_DISPUTED);
        when(claimRepository.findByRequestIdOrderByCreatedAtAsc(100L))
                .thenReturn(List.of(disputed));

        service.evaluateBounty(100L, now);

        assertEquals(SkillRequest.BOUNTY_ACTIVE, request.getBountyStatus());
        verify(pointsService, never()).award(anyLong(), anyString(), anyInt(),
                any(), any(), any(), any());
    }

    // ---- dispute + admin resolution ----

    @Test
    void disputeMovesClaimToDisputed() {
        BountyClaim claim = claim(BountyClaim.STATUS_REJECTED);
        when(claimRepository.findById(50L)).thenReturn(Optional.of(claim));
        service.disputeClaim(50L, claimant, "Skill đã đáp ứng yêu cầu");
        assertEquals(BountyClaim.STATUS_DISPUTED, claim.getStatus());
        assertEquals(2L, claim.getDisputedBy());
    }

    @Test
    void adminResolveAwardPaysOutAndAudits() {
        BountyClaim claim = claim(BountyClaim.STATUS_DISPUTED);
        when(claimRepository.findById(50L)).thenReturn(Optional.of(claim));
        when(skillRepository.findById(10L))
                .thenReturn(Optional.of(skill(2L, Skill.STATUS_APPROVED)));
        when(claimRepository.findByRequestIdOrderByCreatedAtAsc(100L))
                .thenReturn(List.of(claim));

        service.resolveDispute(50L, admin, "AWARD", "Claim hợp lệ");

        assertEquals(BountyClaim.STATUS_ACCEPTED, claim.getStatus());
        assertEquals("AWARD", claim.getAdminDecision());
        assertEquals(9L, claim.getResolvedBy());
        assertEquals(SkillRequest.BOUNTY_FULFILLED, request.getBountyStatus());
        verify(pointsService).award(eq(2L), eq("BOUNTY_AWARD"), eq(999),
                any(), any(), any(), any());
        verify(auditService).log(eq(admin), eq("BOUNTY_DISPUTE_AWARD"),
                eq("BOUNTY_CLAIM"), eq("50"), anyString());
    }

    @Test
    void adminResolveRefundReturnsStakeAndAudits() {
        BountyClaim claim = claim(BountyClaim.STATUS_DISPUTED);
        when(claimRepository.findById(50L)).thenReturn(Optional.of(claim));
        when(claimRepository.findByRequestIdOrderByCreatedAtAsc(100L))
                .thenReturn(List.of(claim));

        service.resolveDispute(50L, admin, "REFUND", "Skill không đạt");

        assertEquals(BountyClaim.STATUS_REJECTED, claim.getStatus());
        assertEquals("REFUND", claim.getAdminDecision());
        assertEquals(SkillRequest.BOUNTY_REFUNDED, request.getBountyStatus());
        verify(pointsService).award(eq(1L), eq("BOUNTY_REFUND"), eq(999),
                any(), any(), any(), any());
        verify(auditService).log(eq(admin), eq("BOUNTY_DISPUTE_REFUND"),
                eq("BOUNTY_CLAIM"), eq("50"), anyString());
    }

    @Test
    void adminResolveRejectClaimKeepsBountyActive() {
        BountyClaim claim = claim(BountyClaim.STATUS_DISPUTED);
        when(claimRepository.findById(50L)).thenReturn(Optional.of(claim));

        service.resolveDispute(50L, admin, "REJECT_CLAIM", null);

        assertEquals(BountyClaim.STATUS_REJECTED, claim.getStatus());
        assertEquals(SkillRequest.BOUNTY_ACTIVE, request.getBountyStatus());
        verify(pointsService, never()).award(anyLong(), anyString(), anyInt(),
                any(), any(), any(), any());
    }
}
