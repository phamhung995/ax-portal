package com.furelise.skillmanagement.gamification.service.impl;

import com.furelise.skillmanagement.exception.BusinessErrorCode;
import com.furelise.skillmanagement.exception.BusinessException;
import com.furelise.skillmanagement.gamification.dto.CheckInResponse;
import com.furelise.skillmanagement.gamification.dto.EarnRuleItem;
import com.furelise.skillmanagement.gamification.dto.GamificationMeResponse;
import com.furelise.skillmanagement.gamification.dto.PerkItem;
import com.furelise.skillmanagement.gamification.dto.RedeemPerkResponse;
import com.furelise.skillmanagement.gamification.model.DailyCheckin;
import com.furelise.skillmanagement.gamification.model.Perk;
import com.furelise.skillmanagement.gamification.model.PerkRedemption;
import com.furelise.skillmanagement.gamification.model.SkillBoost;
import com.furelise.skillmanagement.gamification.model.UserAchievement;
import com.furelise.skillmanagement.gamification.repository.DailyCheckinRepository;
import com.furelise.skillmanagement.gamification.repository.PerkRedemptionRepository;
import com.furelise.skillmanagement.gamification.repository.PerkRepository;
import com.furelise.skillmanagement.gamification.repository.SkillBoostRepository;
import com.furelise.skillmanagement.gamification.repository.UserAchievementRepository;
import com.furelise.skillmanagement.gamification.service.GamificationRules;
import com.furelise.skillmanagement.gamification.service.GamificationService;
import com.furelise.skillmanagement.gamification.service.PointsService;
import com.furelise.skillmanagement.skill.model.Skill;
import com.furelise.skillmanagement.skill.repository.SkillRepository;
import com.furelise.skillmanagement.user.model.User;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Check-in / streak / perks / achievements (BA §10.3-10.5). All dates are
 * Asia/Ho_Chi_Minh calendar days. Perks buy utilities/status only — never
 * tier, approval rights or reputation rank (BA P1).
 */
@Service
@RequiredArgsConstructor
public class GamificationServiceImpl implements GamificationService {

    private final PointsService pointsService;
    private final DailyCheckinRepository checkinRepository;
    private final PerkRepository perkRepository;
    private final PerkRedemptionRepository redemptionRepository;
    private final SkillBoostRepository skillBoostRepository;
    private final UserAchievementRepository achievementRepository;
    private final SkillRepository skillRepository;

    /** Injectable for tests; "today" is the VN calendar day. */
    private Clock clock = Clock.system(GamificationRules.ZONE);

    public void setClock(Clock clock) {
        this.clock = clock;
    }

    private LocalDate today() {
        return LocalDate.now(clock);
    }

    private Instant now() {
        return Instant.now(clock);
    }

    // ------------------------------------------------------------------
    // Me / check-in
    // ------------------------------------------------------------------

    @Override
    @Transactional(readOnly = true)
    public GamificationMeResponse getMe(User user) {
        Long userId = user.getId();
        LocalDate today = today();
        DailyCheckin todayRow = checkin(userId, today);
        int freezeCount = liveRedemptions(userId, GamificationRules.PERK_STREAK_FREEZE).size();
        // Display streak: today's if checked in, else yesterday's (still
        // alive until end of today), else the day-before streak when a
        // freeze ticket can still save it, else 0.
        int streak;
        if (todayRow != null) {
            streak = todayRow.getStreak();
        } else {
            DailyCheckin yesterday = checkin(userId, today.minusDays(1));
            if (yesterday != null) {
                streak = yesterday.getStreak();
            } else {
                DailyCheckin dayBefore = checkin(userId, today.minusDays(2));
                streak = (dayBefore != null && freezeCount > 0) ? dayBefore.getStreak() : 0;
            }
        }
        Map<Long, Perk> perksById = new HashMap<>();
        perkRepository.findAll().forEach(p -> perksById.put(p.getId(), p));
        List<GamificationMeResponse.ActivePerk> activePerks = redemptionRepository
                .findByUserIdAndStatusOrderByCreatedAtAsc(userId, PerkRedemption.STATUS_ACTIVE)
                .stream()
                .filter(r -> r.isLiveAt(now()))
                .map(r -> {
                    Perk perk = perksById.get(r.getPerkId());
                    return new GamificationMeResponse.ActivePerk(
                            perk != null ? perk.getCode() : null,
                            perk != null ? perk.getName() : null,
                            r.getExpiresAt(), r.getRefSkillId());
                })
                .toList();
        List<GamificationMeResponse.Achievement> achievements = achievementRepository
                .findByIdUserIdOrderByAwardedAtAsc(userId).stream()
                .map(a -> new GamificationMeResponse.Achievement(
                        a.getId().getCode(), a.getAwardedAt()))
                .toList();
        return new GamificationMeResponse(
                pointsService.getBalance(userId),
                todayRow != null,
                streak,
                freezeCount,
                hasEarlyAccess(userId),
                activePerks,
                achievements);
    }

    @Override
    @Transactional
    public CheckInResponse checkIn(User user) {
        Long userId = user.getId();
        LocalDate today = today();
        DailyCheckin existing = checkin(userId, today);
        if (existing != null) {
            // Already checked in today — return current state, no hard error
            // (double-click / two tabs must not look like a failure).
            return new CheckInResponse(pointsService.getBalance(userId),
                    existing.getStreak(), 0, 0, true, false);
        }

        boolean freezeUsed = false;
        int streak;
        DailyCheckin yesterday = checkin(userId, today.minusDays(1));
        if (yesterday != null) {
            streak = yesterday.getStreak() + 1;
        } else {
            DailyCheckin dayBefore = checkin(userId, today.minusDays(2));
            List<PerkRedemption> freezes = dayBefore == null ? List.of()
                    : liveRedemptions(userId, GamificationRules.PERK_STREAK_FREEZE);
            if (dayBefore != null && !freezes.isEmpty()) {
                // Missed exactly yesterday and holds a freeze ticket:
                // consume the oldest ticket, the streak survives.
                PerkRedemption ticket = freezes.get(0);
                ticket.setStatus(PerkRedemption.STATUS_USED);
                redemptionRepository.save(ticket);
                freezeUsed = true;
                streak = dayBefore.getStreak() + 1;
            } else {
                streak = 1;
            }
        }

        checkinRepository.save(DailyCheckin.builder()
                .id(new DailyCheckin.Id(userId, today))
                .streak(streak)
                .createdAt(now())
                .build());
        pointsService.award(userId, GamificationRules.TYPE_CHECK_IN,
                GamificationRules.POINTS_CHECK_IN, "CHECK_IN", null,
                "CHECK_IN:" + userId + ":" + today, "Điểm danh hằng ngày");

        int bonus = 0;
        if (streak % 7 == 0) {
            bonus += GamificationRules.POINTS_STREAK_7_BONUS;
            pointsService.award(userId, GamificationRules.TYPE_STREAK_BONUS,
                    GamificationRules.POINTS_STREAK_7_BONUS, "CHECK_IN", null,
                    "STREAK7:" + userId + ":" + today,
                    "Thưởng chuỗi " + streak + " ngày");
        }
        if (streak == 7) {
            awardAchievement(userId, GamificationRules.ACH_STREAK_7);
        }
        if (streak == 30) {
            bonus += GamificationRules.POINTS_STREAK_30_BONUS;
            pointsService.award(userId, GamificationRules.TYPE_STREAK_BONUS,
                    GamificationRules.POINTS_STREAK_30_BONUS, "CHECK_IN", null,
                    "STREAK30:" + userId + ":" + today, "Thưởng chuỗi 30 ngày");
            awardAchievement(userId, GamificationRules.ACH_STREAK_30);
        }
        return new CheckInResponse(pointsService.getBalance(userId), streak,
                GamificationRules.POINTS_CHECK_IN, bonus, false, freezeUsed);
    }

    private DailyCheckin checkin(Long userId, LocalDate date) {
        return checkinRepository.findById(new DailyCheckin.Id(userId, date)).orElse(null);
    }

    // ------------------------------------------------------------------
    // Perks
    // ------------------------------------------------------------------

    @Override
    @Transactional(readOnly = true)
    public List<PerkItem> listPerks(User user) {
        Instant now = now();
        Map<Long, Long> ownedByPerkId = new HashMap<>();
        redemptionRepository
                .findByUserIdAndStatusOrderByCreatedAtAsc(user.getId(), PerkRedemption.STATUS_ACTIVE)
                .stream()
                .filter(r -> r.isLiveAt(now))
                .forEach(r -> ownedByPerkId.merge(r.getPerkId(), 1L, Long::sum));
        return perkRepository.findByActiveOrderByCostAsc("Y").stream()
                .map(p -> new PerkItem(p.getCode(), p.getName(), p.getDescription(),
                        p.getCost(), p.getDurationDays(),
                        ownedByPerkId.getOrDefault(p.getId(), 0L).intValue()))
                .toList();
    }

    @Override
    @Transactional
    public RedeemPerkResponse redeem(User user, String perkCode, Long skillId) {
        Long userId = user.getId();
        Perk perk = perkRepository.findByCode(perkCode == null ? "" : perkCode.trim())
                .filter(p -> "Y".equals(p.getActive()))
                .orElseThrow(() -> new BusinessException(BusinessErrorCode.PERK_NOT_FOUND,
                        "Perk not found: " + perkCode));
        Instant now = now();
        boolean isBoost = GamificationRules.PERK_BOOST_SMALL.equals(perk.getCode())
                || GamificationRules.PERK_BOOST_LARGE.equals(perk.getCode());

        Skill boostSkill = null;
        if (isBoost) {
            if (skillId == null) {
                throw new BusinessException(BusinessErrorCode.PERK_SKILL_REQUIRED,
                        "skillId is required for a boost perk");
            }
            boostSkill = skillRepository.findById(skillId)
                    .filter(s -> !"Y".equals(s.getDeletedYn()))
                    .orElseThrow(() -> new BusinessException(BusinessErrorCode.SKILL_NOT_FOUND,
                            "Skill not found: " + skillId));
            if (!userId.equals(boostSkill.getCreatedBy())) {
                throw new BusinessException(BusinessErrorCode.PERK_SKILL_NOT_OWNED,
                        "You can only boost your own skill");
            }
            if (!Skill.STATUS_APPROVED.equals(boostSkill.getApprovalStatus())) {
                throw new BusinessException(BusinessErrorCode.SKILL_NOT_APPROVED,
                        "Only an APPROVED skill can be boosted");
            }
        }
        // EARLY_ACCESS is a one-time unlock; freeze/boost/priority can be
        // bought repeatedly (tickets stack).
        if (GamificationRules.PERK_EARLY_ACCESS.equals(perk.getCode())
                && hasEarlyAccess(userId)) {
            throw new BusinessException(BusinessErrorCode.PERK_ALREADY_OWNED,
                    "Early access is already active");
        }

        Instant expiresAt = perk.getDurationDays() == null ? null
                : now.plus(Duration.ofDays(perk.getDurationDays()));
        PerkRedemption redemption = redemptionRepository.save(PerkRedemption.builder()
                .userId(userId)
                .perkId(perk.getId())
                .cost(perk.getCost())
                .status(PerkRedemption.STATUS_ACTIVE)
                .refSkillId(isBoost ? skillId : null)
                .createdAt(now)
                .expiresAt(expiresAt)
                .build());
        // Deduct immediately, no refund. INSUFFICIENT_POINTS rolls back the
        // whole transaction, redemption row included. The idempotency key
        // carries the redemption id so a retry can never double-charge.
        pointsService.spend(userId, GamificationRules.TYPE_PERK_REDEEM, perk.getCost(),
                "PERK", redemption.getId(),
                "PERK_REDEEM:" + redemption.getId(),
                "Đổi perk " + perk.getCode());

        if (isBoost) {
            int level = GamificationRules.PERK_BOOST_LARGE.equals(perk.getCode()) ? 2 : 1;
            int durationDays = perk.getDurationDays() == null
                    ? (level == 2 ? 14 : 7) : perk.getDurationDays();
            Instant boostExpires = applyBoost(boostSkill, userId, level,
                    durationDays, redemption.getId(), now);
            // The redemption mirrors the (possibly extended) boost window.
            redemption.setExpiresAt(boostExpires);
            redemptionRepository.save(redemption);
            expiresAt = boostExpires;
        }
        return new RedeemPerkResponse(perk.getCode(), pointsService.getBalance(userId),
                expiresAt, isBoost ? skillId : null);
    }

    /**
     * Boost stacking rule (chosen over one-row-per-purchase): re-boosting a
     * skill that is still boosted EXTENDS the existing row —
     * expires = max(now, current expiry) + duration, level = max(old, new).
     * One live row per skill keeps list ordering unambiguous.
     */
    private Instant applyBoost(Skill skill, Long userId, int level, int durationDays,
                               Long redemptionId, Instant now) {
        List<SkillBoost> live = skillBoostRepository
                .findBySkillIdAndExpiresAtAfterOrderByExpiresAtDesc(skill.getId(), now);
        if (!live.isEmpty()) {
            SkillBoost boost = live.get(0);
            Instant base = boost.getExpiresAt().isAfter(now) ? boost.getExpiresAt() : now;
            boost.setExpiresAt(base.plus(Duration.ofDays(durationDays)));
            boost.setLevel(Math.max(boost.getLevel(), level));
            boost.setRedemptionId(redemptionId);
            return skillBoostRepository.save(boost).getExpiresAt();
        }
        Instant expires = now.plus(Duration.ofDays(durationDays));
        skillBoostRepository.save(SkillBoost.builder()
                .skillId(skill.getId())
                .userId(userId)
                .level(level)
                .startsAt(now)
                .expiresAt(expires)
                .redemptionId(redemptionId)
                .build());
        return expires;
    }

    @Override
    @Transactional(readOnly = true)
    public boolean hasEarlyAccess(Long userId) {
        return !liveRedemptions(userId, GamificationRules.PERK_EARLY_ACCESS).isEmpty();
    }

    @Override
    @Transactional(readOnly = true)
    public Map<Long, Integer> activeBoosts(Collection<Long> skillIds) {
        if (skillIds == null || skillIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, Integer> levels = new HashMap<>();
        for (SkillBoost boost : skillBoostRepository
                .findBySkillIdInAndExpiresAtAfter(skillIds, now())) {
            levels.merge(boost.getSkillId(), boost.getLevel(), Math::max);
        }
        return levels;
    }

    @Override
    @Transactional
    public boolean consumePriorityReviewIfAvailable(User user, Skill skill) {
        List<PerkRedemption> live = liveRedemptions(user.getId(),
                GamificationRules.PERK_PRIORITY_REVIEW);
        if (live.isEmpty()) {
            return false;
        }
        PerkRedemption redemption = live.get(0);
        redemption.setStatus(PerkRedemption.STATUS_USED);
        redemption.setRefSkillId(skill.getId());
        redemptionRepository.save(redemption);
        skill.setPriorityReview(true);
        return true;
    }

    private List<PerkRedemption> liveRedemptions(Long userId, String perkCode) {
        return redemptionRepository.findLiveByUserAndPerkCode(userId, perkCode, now());
    }

    // ------------------------------------------------------------------
    // Achievements / earn rules
    // ------------------------------------------------------------------

    @Override
    @Transactional
    public boolean awardAchievement(Long userId, String code) {
        UserAchievement.Id id = new UserAchievement.Id(userId, code);
        if (achievementRepository.existsById(id)) {
            return false;
        }
        achievementRepository.save(UserAchievement.builder()
                .id(id).awardedAt(now()).build());
        if (GamificationRules.ACH_FIRST_STEP.equals(code)) {
            // The one badge that also pays (BA §10.1): +20, once per user.
            pointsService.award(userId, GamificationRules.TYPE_FIRST_STEP_BONUS,
                    GamificationRules.POINTS_FIRST_STEP, "ACHIEVEMENT", null,
                    "FIRST_STEP:" + userId, "Huy hiệu Bước đầu tiên");
        }
        return true;
    }

    @Override
    public List<EarnRuleItem> earnRules() {
        return List.of(
                new EarnRuleItem("FULFILL_REQUEST", GamificationRules.POINTS_FULFILL, null),
                new EarnRuleItem("PUBLISH_SKILL", GamificationRules.POINTS_PUBLISH, null),
                new EarnRuleItem("CHECK_IN", GamificationRules.POINTS_CHECK_IN, null),
                new EarnRuleItem("INSTALL", GamificationRules.POINTS_INSTALL,
                        GamificationRules.CAP_INSTALL),
                new EarnRuleItem("INSTALL_AUTHOR", GamificationRules.POINTS_INSTALL_AUTHOR,
                        GamificationRules.CAP_INSTALL_AUTHOR),
                new EarnRuleItem("RATING", GamificationRules.POINTS_RATING,
                        GamificationRules.CAP_RATING),
                new EarnRuleItem("COMMENT", GamificationRules.POINTS_COMMENT,
                        GamificationRules.CAP_COMMENT),
                new EarnRuleItem("COMMENT_BONUS", GamificationRules.POINTS_COMMENT_BONUS,
                        GamificationRules.CAP_COMMENT_BONUS),
                new EarnRuleItem("VOTE", GamificationRules.POINTS_VOTE,
                        GamificationRules.CAP_VOTE),
                new EarnRuleItem("READ_NEWS", GamificationRules.POINTS_READ_NEWS,
                        GamificationRules.CAP_READ_NEWS));
    }
}
