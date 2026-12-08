package com.furelise.skillmanagement.gamification;

import com.furelise.skillmanagement.exception.BusinessErrorCode;
import com.furelise.skillmanagement.exception.BusinessException;
import com.furelise.skillmanagement.gamification.dto.CheckInResponse;
import com.furelise.skillmanagement.gamification.dto.RedeemPerkResponse;
import com.furelise.skillmanagement.gamification.model.DailyCheckin;
import com.furelise.skillmanagement.gamification.model.Perk;
import com.furelise.skillmanagement.gamification.model.PerkRedemption;
import com.furelise.skillmanagement.gamification.model.SkillBoost;
import com.furelise.skillmanagement.gamification.repository.DailyCheckinRepository;
import com.furelise.skillmanagement.gamification.repository.PerkRedemptionRepository;
import com.furelise.skillmanagement.gamification.repository.PerkRepository;
import com.furelise.skillmanagement.gamification.repository.SkillBoostRepository;
import com.furelise.skillmanagement.gamification.repository.UserAchievementRepository;
import com.furelise.skillmanagement.gamification.service.GamificationRules;
import com.furelise.skillmanagement.gamification.service.PointsService;
import com.furelise.skillmanagement.gamification.service.impl.GamificationServiceImpl;
import com.furelise.skillmanagement.skill.model.Skill;
import com.furelise.skillmanagement.skill.repository.SkillRepository;
import com.furelise.skillmanagement.user.model.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Check-in/streak/perk rules (BA §10.3-10.4) with a fixed VN clock:
 * today = 2026-12-08.
 */
@ExtendWith(MockitoExtension.class)
class GamificationServiceTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 8);

    @Mock private PointsService pointsService;
    @Mock private DailyCheckinRepository checkinRepository;
    @Mock private PerkRepository perkRepository;
    @Mock private PerkRedemptionRepository redemptionRepository;
    @Mock private SkillBoostRepository skillBoostRepository;
    @Mock private UserAchievementRepository achievementRepository;
    @Mock private SkillRepository skillRepository;

    private GamificationServiceImpl service;
    private final Map<LocalDate, DailyCheckin> checkins = new HashMap<>();
    private final User user = User.builder().id(7L).name("Alice")
            .email("alice@test.com").build();

    @BeforeEach
    void setUp() {
        service = new GamificationServiceImpl(pointsService, checkinRepository,
                perkRepository, redemptionRepository, skillBoostRepository,
                achievementRepository, skillRepository);
        Instant fixed = LocalDateTime.of(2026, 12, 8, 10, 0)
                .atZone(GamificationRules.ZONE).toInstant();
        service.setClock(Clock.fixed(fixed, GamificationRules.ZONE));
        lenient().when(checkinRepository.findById(any())).thenAnswer(inv -> {
            DailyCheckin.Id id = inv.getArgument(0);
            return Optional.ofNullable(checkins.get(id.getCheckinDate()));
        });
        lenient().when(checkinRepository.save(any())).thenAnswer(inv -> {
            DailyCheckin row = inv.getArgument(0);
            checkins.put(row.getId().getCheckinDate(), row);
            return row;
        });
        lenient().when(pointsService.getBalance(7L)).thenReturn(110);
        lenient().when(achievementRepository.existsById(any())).thenReturn(false);
        lenient().when(achievementRepository.save(any()))
                .thenAnswer(inv -> inv.getArgument(0));
    }

    private void seedCheckin(LocalDate date, int streak) {
        checkins.put(date, DailyCheckin.builder()
                .id(new DailyCheckin.Id(7L, date)).streak(streak).build());
    }

    // ---- check-in ----

    @Test
    void consecutiveDayExtendsStreakAndPaysTen() {
        seedCheckin(TODAY.minusDays(1), 3);
        CheckInResponse result = service.checkIn(user);
        assertEquals(4, result.streak());
        assertEquals(10, result.pointsEarned());
        assertEquals(0, result.bonusEarned());
        assertFalse(result.alreadyCheckedIn());
        assertFalse(result.freezeUsed());
        verify(pointsService).award(eq(7L), eq("CHECK_IN"), eq(10),
                any(), any(), eq("CHECK_IN:7:" + TODAY), any());
    }

    @Test
    void repeatCheckInSameDayReturnsStateWithoutPayingAgain() {
        seedCheckin(TODAY, 4);
        CheckInResponse result = service.checkIn(user);
        assertTrue(result.alreadyCheckedIn());
        assertEquals(4, result.streak());
        assertEquals(0, result.pointsEarned());
        verify(pointsService, never()).award(anyLong(), anyString(), anyInt(),
                any(), any(), any(), any());
    }

    @Test
    void missedDayWithoutFreezeResetsStreak() {
        seedCheckin(TODAY.minusDays(2), 5);
        when(redemptionRepository.findLiveByUserAndPerkCode(
                eq(7L), eq("STREAK_FREEZE"), any())).thenReturn(List.of());
        CheckInResponse result = service.checkIn(user);
        assertEquals(1, result.streak());
        assertFalse(result.freezeUsed());
    }

    @Test
    void freezeTicketSavesStreakAfterOneMissedDay() {
        seedCheckin(TODAY.minusDays(2), 5);
        PerkRedemption ticket = PerkRedemption.builder()
                .id(11L).userId(7L).perkId(1L).cost(100)
                .status(PerkRedemption.STATUS_ACTIVE)
                .expiresAt(Instant.now().plus(Duration.ofDays(10))).build();
        when(redemptionRepository.findLiveByUserAndPerkCode(
                eq(7L), eq("STREAK_FREEZE"), any())).thenReturn(List.of(ticket));
        CheckInResponse result = service.checkIn(user);
        assertEquals(6, result.streak());
        assertTrue(result.freezeUsed());
        assertEquals(PerkRedemption.STATUS_USED, ticket.getStatus());
        verify(redemptionRepository).save(ticket);
    }

    @Test
    void seventhDayPaysStreakBonusAndBadge() {
        seedCheckin(TODAY.minusDays(1), 6);
        CheckInResponse result = service.checkIn(user);
        assertEquals(7, result.streak());
        assertEquals(20, result.bonusEarned());
        verify(pointsService).award(eq(7L), eq("STREAK_BONUS"), eq(20),
                any(), any(), eq("STREAK7:7:" + TODAY), any());
        ArgumentCaptor<com.furelise.skillmanagement.gamification.model.UserAchievement>
                captor = ArgumentCaptor.forClass(
                        com.furelise.skillmanagement.gamification.model.UserAchievement.class);
        verify(achievementRepository).save(captor.capture());
        assertEquals("STREAK_7", captor.getValue().getId().getCode());
    }

    // ---- perk redeem ----

    private Perk perk(String code, int cost, Integer durationDays) {
        return Perk.builder().id(1L).code(code).name(code).cost(cost)
                .durationDays(durationDays).active("Y").build();
    }

    private void stubRedemptionSave() {
        when(redemptionRepository.save(any())).thenAnswer(inv -> {
            PerkRedemption r = inv.getArgument(0);
            if (r.getId() == null) {
                r.setId(99L);
            }
            return r;
        });
    }

    @Test
    void redeemFreezeDeductsPointsAndExpiresInThirtyDays() {
        when(perkRepository.findByCode("STREAK_FREEZE"))
                .thenReturn(Optional.of(perk("STREAK_FREEZE", 100, 30)));
        stubRedemptionSave();
        RedeemPerkResponse result = service.redeem(user, "STREAK_FREEZE", null);
        verify(pointsService).spend(eq(7L), eq("PERK_REDEEM"), eq(100),
                eq("PERK"), eq(99L), eq("PERK_REDEEM:99"), any());
        Instant expected = LocalDateTime.of(2026, 12, 8, 10, 0)
                .atZone(GamificationRules.ZONE).toInstant().plus(Duration.ofDays(30));
        assertEquals(expected, result.expiresAt());
    }

    @Test
    void redeemBoostCreatesSkillBoostForOwnApprovedSkill() {
        when(perkRepository.findByCode("BOOST_SMALL"))
                .thenReturn(Optional.of(perk("BOOST_SMALL", 300, 7)));
        Skill skill = Skill.builder().id(10L).name("S")
                .approvalStatus(Skill.STATUS_APPROVED).createdBy(7L)
                .deletedYn("N").build();
        when(skillRepository.findById(10L)).thenReturn(Optional.of(skill));
        stubRedemptionSave();
        when(skillBoostRepository.findBySkillIdAndExpiresAtAfterOrderByExpiresAtDesc(
                eq(10L), any())).thenReturn(List.of());
        when(skillBoostRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        RedeemPerkResponse result = service.redeem(user, "BOOST_SMALL", 10L);

        verify(pointsService).spend(eq(7L), eq("PERK_REDEEM"), eq(300),
                any(), any(), any(), any());
        ArgumentCaptor<SkillBoost> captor = ArgumentCaptor.forClass(SkillBoost.class);
        verify(skillBoostRepository).save(captor.capture());
        assertEquals(10L, captor.getValue().getSkillId());
        assertEquals(1, captor.getValue().getLevel());
        assertEquals(captor.getValue().getExpiresAt(), result.expiresAt());
        assertEquals(10L, result.refSkillId());
    }

    @Test
    void redeemBoostForSomeoneElsesSkillIsForbidden() {
        when(perkRepository.findByCode("BOOST_SMALL"))
                .thenReturn(Optional.of(perk("BOOST_SMALL", 300, 7)));
        Skill skill = Skill.builder().id(10L).name("S")
                .approvalStatus(Skill.STATUS_APPROVED).createdBy(8L)
                .deletedYn("N").build();
        when(skillRepository.findById(10L)).thenReturn(Optional.of(skill));
        BusinessException e = assertThrows(BusinessException.class,
                () -> service.redeem(user, "BOOST_SMALL", 10L));
        assertEquals(BusinessErrorCode.PERK_SKILL_NOT_OWNED, e.getCode());
        verify(pointsService, never()).spend(anyLong(), anyString(), anyInt(),
                any(), any(), any(), any());
    }

    @Test
    void redeemEarlyAccessTwiceIsRejected() {
        when(perkRepository.findByCode("EARLY_ACCESS"))
                .thenReturn(Optional.of(perk("EARLY_ACCESS", 1200, null)));
        when(redemptionRepository.findLiveByUserAndPerkCode(
                eq(7L), eq("EARLY_ACCESS"), any()))
                .thenReturn(List.of(PerkRedemption.builder()
                        .id(5L).userId(7L).perkId(1L).cost(1200)
                        .status(PerkRedemption.STATUS_ACTIVE).build()));
        BusinessException e = assertThrows(BusinessException.class,
                () -> service.redeem(user, "EARLY_ACCESS", null));
        assertEquals(BusinessErrorCode.PERK_ALREADY_OWNED, e.getCode());
        verify(pointsService, never()).spend(anyLong(), anyString(), anyInt(),
                any(), any(), any(), any());
    }
}
