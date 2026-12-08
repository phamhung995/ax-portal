package com.furelise.skillmanagement.gamification;

import com.furelise.skillmanagement.exception.BusinessErrorCode;
import com.furelise.skillmanagement.exception.BusinessException;
import com.furelise.skillmanagement.gamification.model.PointsTransaction;
import com.furelise.skillmanagement.gamification.model.UserPoints;
import com.furelise.skillmanagement.gamification.repository.PointsTransactionRepository;
import com.furelise.skillmanagement.gamification.repository.UserPointsRepository;
import com.furelise.skillmanagement.gamification.service.GamificationRules;
import com.furelise.skillmanagement.gamification.service.impl.PointsServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Ledger rules (BA §10.6): append-only, balance never negative, idempotent
 * by key, daily caps award partially then stop.
 */
@ExtendWith(MockitoExtension.class)
class PointsServiceTest {

    @Mock private UserPointsRepository userPointsRepository;
    @Mock private PointsTransactionRepository transactionRepository;

    private PointsServiceImpl service;
    private UserPoints points;
    private final List<PointsTransaction> ledger = new ArrayList<>();
    private final AtomicLong ids = new AtomicLong(1);

    @BeforeEach
    void setUp() {
        service = new PointsServiceImpl(userPointsRepository, transactionRepository);
        // Fixed VN morning so the daily-cap window is deterministic.
        Instant fixed = LocalDateTime.of(2026, 12, 8, 10, 0)
                .atZone(GamificationRules.ZONE).toInstant();
        service.setClock(Clock.fixed(fixed, GamificationRules.ZONE));
        points = UserPoints.builder().userId(7L).balance(0).build();
        lenient().when(userPointsRepository.findForUpdate(7L)).thenReturn(Optional.of(points));
        lenient().when(userPointsRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        lenient().when(transactionRepository.findByIdempotencyKey(anyString()))
                .thenAnswer(inv -> ledger.stream()
                        .filter(t -> inv.getArgument(0).equals(t.getIdempotencyKey()))
                        .findFirst());
        lenient().when(transactionRepository.save(any())).thenAnswer(inv -> {
            PointsTransaction tx = inv.getArgument(0);
            tx.setId(ids.getAndIncrement());
            ledger.add(tx);
            return tx;
        });
        lenient().when(transactionRepository.sumAmountSince(eq(7L), anyString(), any()))
                .thenAnswer(inv -> ledger.stream()
                        .filter(t -> inv.getArgument(1).equals(t.getType()))
                        .filter(t -> !t.getCreatedAt().isBefore(inv.getArgument(2)))
                        .mapToLong(PointsTransaction::getAmount).sum());
    }

    @Test
    void awardUpdatesBalanceAndWritesLedgerWithBalanceAfter() {
        PointsTransaction tx = service.award(7L, "PUBLISH_SKILL", 50,
                "SKILL", 1L, "PUBLISH:1", null);
        assertEquals(50, points.getBalance());
        assertEquals(50, tx.getAmount());
        assertEquals(50, tx.getBalanceAfter());
        assertEquals(1, ledger.size());
    }

    @Test
    void awardWithSameIdempotencyKeyDoesNotDoubleAward() {
        PointsTransaction first = service.award(7L, "FULFILL_REQUEST", 80,
                "SKILL_REQUEST", 3L, "FULFILL:3", null);
        PointsTransaction retry = service.award(7L, "FULFILL_REQUEST", 80,
                "SKILL_REQUEST", 3L, "FULFILL:3", null);
        assertEquals(first.getId(), retry.getId());
        assertEquals(80, points.getBalance());
        assertEquals(1, ledger.size());
    }

    @Test
    void spendDeductsAndRecordsNegativeAmount() {
        points.setBalance(300);
        PointsTransaction tx = service.spend(7L, "PERK_REDEEM", 100,
                "PERK", 9L, "PERK_REDEEM:9", null);
        assertEquals(200, points.getBalance());
        assertEquals(-100, tx.getAmount());
        assertEquals(200, tx.getBalanceAfter());
    }

    @Test
    void spendBeyondBalanceThrowsAndChangesNothing() {
        points.setBalance(40);
        BusinessException e = assertThrows(BusinessException.class, () ->
                service.spend(7L, "BOUNTY_STAKE", 100,
                        "SKILL_REQUEST", 5L, "BOUNTY_STAKE:5:1", null));
        assertEquals(BusinessErrorCode.INSUFFICIENT_POINTS, e.getCode());
        assertEquals(40, points.getBalance());
        assertTrue(ledger.isEmpty());
    }

    @Test
    void awardCappedAwardsPartiallyThenStopsAtCap() {
        assertEquals(8, service.awardCapped(7L, "RATING", 8, 10,
                "SKILL", 1L, "RATING:1:7", null));
        // Only 2 of the next 5 fit under the cap of 10.
        assertEquals(2, service.awardCapped(7L, "RATING", 5, 10,
                "SKILL", 2L, "RATING:2:7", null));
        // Cap exhausted: nothing more today.
        assertEquals(0, service.awardCapped(7L, "RATING", 2, 10,
                "SKILL", 3L, "RATING:3:7", null));
        assertEquals(10, points.getBalance());
        assertEquals(2, ledger.size());
    }

    @Test
    void awardCappedWithUsedKeyAwardsNothing() {
        assertEquals(2, service.awardCapped(7L, "VOTE", 1 + 1, 10,
                "SKILL_REQUEST", 4L, "VOTE:4:7", null));
        assertEquals(0, service.awardCapped(7L, "VOTE", 2, 10,
                "SKILL_REQUEST", 4L, "VOTE:4:7", null));
        assertEquals(2, points.getBalance());
    }
}
