package com.furelise.skillmanagement.gamification.service;

import com.furelise.skillmanagement.gamification.dto.CheckInResponse;
import com.furelise.skillmanagement.gamification.dto.EarnRuleItem;
import com.furelise.skillmanagement.gamification.dto.GamificationMeResponse;
import com.furelise.skillmanagement.gamification.dto.PerkItem;
import com.furelise.skillmanagement.gamification.dto.RedeemPerkResponse;
import com.furelise.skillmanagement.skill.model.Skill;
import com.furelise.skillmanagement.user.model.User;

import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * Check-in / streak / perks / achievements (BA §10.3-10.5). Depends only on
 * repositories + {@link PointsService}; other modules call into it for the
 * award hooks, never the reverse (no dependency cycles).
 */
public interface GamificationService {

    GamificationMeResponse getMe(User user);

    /** 1x/day (VN). Repeat check-in returns current state, not an error. */
    CheckInResponse checkIn(User user);

    List<PerkItem> listPerks(User user);

    /** Deducts points immediately (no refund) and activates the perk. */
    RedeemPerkResponse redeem(User user, String perkCode, Long skillId);

    boolean hasEarlyAccess(Long userId);

    /** skillId → active boost level (1|2) for the given skills. */
    Map<Long, Integer> activeBoosts(Collection<Long> skillIds);

    /**
     * Awards a badge once. FIRST_STEP additionally pays +20 through the
     * ledger (idempotency FIRST_STEP:userId). Returns true if newly awarded.
     */
    boolean awardAchievement(Long userId, String code);

    /**
     * If the user holds a live PRIORITY_REVIEW redemption, consumes it
     * (USED) and flags the skill for the head of the approval queue.
     * Call only when the skill actually enters PENDING_APPROVAL.
     *
     * @return true when a redemption was consumed
     */
    boolean consumePriorityReviewIfAvailable(User user, Skill skill);

    List<EarnRuleItem> earnRules();
}
