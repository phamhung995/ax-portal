package com.furelise.skillmanagement.gamification.dto;

import java.time.Instant;
import java.util.List;

/** GET /api/v1/gamification/history (BA FR-G3). */
public record PointsHistoryResponse(
        List<Item> items,
        long total,
        int page,
        int pageSize
) {
    public record Item(
            Long id,
            String type,
            int amount,
            Integer balanceAfter,
            String refType,
            Long refId,
            String note,
            Instant createdAt
    ) {
    }
}
