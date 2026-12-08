package com.furelise.skillmanagement.gamification.service;

import com.furelise.skillmanagement.gamification.dto.PointsHistoryResponse;
import com.furelise.skillmanagement.gamification.model.PointsTransaction;

/**
 * The point ledger (BA §10.6). Every point movement goes through here:
 * append-only rows, balance never negative, idempotent by key. This module
 * depends only on repositories so other modules can call it without cycles.
 */
public interface PointsService {

    /**
     * Awards {@code amount} points. If {@code idempotencyKey} already exists
     * in the ledger, the original transaction is returned and nothing is
     * awarded again.
     */
    PointsTransaction award(Long userId, String type, int amount,
                            String refType, Long refId,
                            String idempotencyKey, String note);

    /**
     * Like {@link #award} but bounded by a daily cap (Asia/Ho_Chi_Minh day):
     * only the part still under the cap is awarded (possibly partial);
     * cap exhausted (or key already used) → awards 0.
     *
     * @return the amount actually awarded
     */
    int awardCapped(Long userId, String type, int amount, int dailyCap,
                    String refType, Long refId,
                    String idempotencyKey, String note);

    /**
     * Deducts {@code amount} points (perk redeem, bounty stake). Throws
     * INSUFFICIENT_POINTS when the balance cannot cover it — the balance
     * never goes negative. Idempotent by key like {@link #award}.
     */
    PointsTransaction spend(Long userId, String type, int amount,
                            String refType, Long refId,
                            String idempotencyKey, String note);

    int getBalance(Long userId);

    PointsHistoryResponse history(Long userId, int page, int pageSize, String type);
}
