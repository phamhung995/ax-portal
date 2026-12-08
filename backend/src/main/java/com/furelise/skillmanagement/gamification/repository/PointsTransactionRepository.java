package com.furelise.skillmanagement.gamification.repository;

import com.furelise.skillmanagement.gamification.model.PointsTransaction;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;

public interface PointsTransactionRepository extends JpaRepository<PointsTransaction, Long> {

    Optional<PointsTransaction> findByIdempotencyKey(String idempotencyKey);

    boolean existsByIdempotencyKey(String idempotencyKey);

    /** Sum awarded for one type since an instant (daily-cap accounting). */
    @Query("SELECT COALESCE(SUM(t.amount), 0) FROM PointsTransaction t "
            + "WHERE t.userId = :userId AND t.type = :type AND t.createdAt >= :since")
    long sumAmountSince(@Param("userId") Long userId, @Param("type") String type,
                        @Param("since") Instant since);

    Page<PointsTransaction> findByUserIdOrderByCreatedAtDescIdDesc(Long userId, Pageable pageable);

    Page<PointsTransaction> findByUserIdAndTypeOrderByCreatedAtDescIdDesc(
            Long userId, String type, Pageable pageable);
}
