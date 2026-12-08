package com.furelise.skillmanagement.gamification.service.impl;

import com.furelise.skillmanagement.exception.BusinessErrorCode;
import com.furelise.skillmanagement.exception.BusinessException;
import com.furelise.skillmanagement.gamification.dto.PointsHistoryResponse;
import com.furelise.skillmanagement.gamification.model.PointsTransaction;
import com.furelise.skillmanagement.gamification.model.UserPoints;
import com.furelise.skillmanagement.gamification.repository.PointsTransactionRepository;
import com.furelise.skillmanagement.gamification.repository.UserPointsRepository;
import com.furelise.skillmanagement.gamification.service.GamificationRules;
import com.furelise.skillmanagement.gamification.service.PointsService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;

/**
 * Ledger implementation. Every movement: (1) ensure + lock the user's
 * user_points row (PESSIMISTIC_WRITE serializes concurrent hooks for the
 * same user, so balance_after is always consistent), (2) idempotency-key
 * check under that lock, (3) update the cached balance, (4) append the
 * ledger row. Callers in other modules join the surrounding transaction;
 * standalone calls (e.g. AI News view) get their own.
 */
@Service
@RequiredArgsConstructor
public class PointsServiceImpl implements PointsService {

    private final UserPointsRepository userPointsRepository;
    private final PointsTransactionRepository transactionRepository;

    /** Injectable for tests; day boundaries are Asia/Ho_Chi_Minh. */
    private Clock clock = Clock.system(GamificationRules.ZONE);

    public void setClock(Clock clock) {
        this.clock = clock;
    }

    @Override
    @Transactional
    public PointsTransaction award(Long userId, String type, int amount,
                                   String refType, Long refId,
                                   String idempotencyKey, String note) {
        UserPoints points = lockBalance(userId);
        PointsTransaction existing = existingByKey(idempotencyKey);
        if (existing != null) {
            return existing;
        }
        return apply(points, type, amount, refType, refId, idempotencyKey, note);
    }

    @Override
    @Transactional
    public int awardCapped(Long userId, String type, int amount, int dailyCap,
                           String refType, Long refId,
                           String idempotencyKey, String note) {
        UserPoints points = lockBalance(userId);
        if (existingByKey(idempotencyKey) != null) {
            return 0;
        }
        Instant startOfDayVn = LocalDate.now(clock)
                .atStartOfDay(GamificationRules.ZONE).toInstant();
        long awardedToday = transactionRepository.sumAmountSince(userId, type, startOfDayVn);
        long remaining = dailyCap - awardedToday;
        if (remaining <= 0) {
            return 0;
        }
        // Partial award when only part of the amount fits under the cap.
        // The idempotency key is still consumed, so a retry of the same
        // event cannot top up later the same day.
        int granted = (int) Math.min(amount, remaining);
        apply(points, type, granted, refType, refId, idempotencyKey, note);
        return granted;
    }

    @Override
    @Transactional
    public PointsTransaction spend(Long userId, String type, int amount,
                                   String refType, Long refId,
                                   String idempotencyKey, String note) {
        UserPoints points = lockBalance(userId);
        PointsTransaction existing = existingByKey(idempotencyKey);
        if (existing != null) {
            return existing;
        }
        if (points.getBalance() < amount) {
            throw new BusinessException(BusinessErrorCode.INSUFFICIENT_POINTS,
                    "Not enough points: balance=" + points.getBalance()
                            + ", required=" + amount);
        }
        return apply(points, type, -amount, refType, refId, idempotencyKey, note);
    }

    @Override
    @Transactional(readOnly = true)
    public int getBalance(Long userId) {
        return userPointsRepository.findById(userId)
                .map(UserPoints::getBalance).orElse(0);
    }

    @Override
    @Transactional(readOnly = true)
    public PointsHistoryResponse history(Long userId, int page, int pageSize, String type) {
        int p = page < 1 ? 1 : page;
        int size = pageSize < 1 ? 20 : Math.min(pageSize, 100);
        Page<PointsTransaction> result = (type == null || type.isBlank())
                ? transactionRepository.findByUserIdOrderByCreatedAtDescIdDesc(
                        userId, PageRequest.of(p - 1, size))
                : transactionRepository.findByUserIdAndTypeOrderByCreatedAtDescIdDesc(
                        userId, type.trim(), PageRequest.of(p - 1, size));
        return new PointsHistoryResponse(
                result.getContent().stream().map(t -> new PointsHistoryResponse.Item(
                        t.getId(), t.getType(), t.getAmount(), t.getBalanceAfter(),
                        t.getRefType(), t.getRefId(), t.getNote(), t.getCreatedAt())).toList(),
                result.getTotalElements(), p, size);
    }

    /** Creates the balance row if needed, then locks it for this transaction. */
    private UserPoints lockBalance(Long userId) {
        userPointsRepository.insertIfAbsent(userId);
        return userPointsRepository.findForUpdate(userId)
                .orElseThrow(() -> new IllegalStateException(
                        "user_points row missing for user " + userId));
    }

    private PointsTransaction existingByKey(String idempotencyKey) {
        if (idempotencyKey == null) {
            return null;
        }
        return transactionRepository.findByIdempotencyKey(idempotencyKey).orElse(null);
    }

    /** Moves the cached balance by the signed amount and appends the ledger row. */
    private PointsTransaction apply(UserPoints points, String type, int signedAmount,
                                    String refType, Long refId,
                                    String idempotencyKey, String note) {
        int newBalance = points.getBalance() + signedAmount;
        // Defensive: spend() already checks; the DB CHECK (balance >= 0)
        // is the backstop. Never let the cache go negative.
        if (newBalance < 0) {
            throw new BusinessException(BusinessErrorCode.INSUFFICIENT_POINTS,
                    "Not enough points: balance=" + points.getBalance());
        }
        points.setBalance(newBalance);
        points.setUpdatedAt(Instant.now(clock));
        userPointsRepository.save(points);
        return transactionRepository.save(PointsTransaction.builder()
                .userId(points.getUserId())
                .type(type)
                .amount(signedAmount)
                .balanceAfter(newBalance)
                .refType(refType)
                .refId(refId)
                .idempotencyKey(idempotencyKey)
                .note(note)
                .createdAt(Instant.now(clock))
                .build());
    }
}
