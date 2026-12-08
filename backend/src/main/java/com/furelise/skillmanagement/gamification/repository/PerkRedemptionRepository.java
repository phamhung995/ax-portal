package com.furelise.skillmanagement.gamification.repository;

import com.furelise.skillmanagement.gamification.model.PerkRedemption;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;

public interface PerkRedemptionRepository extends JpaRepository<PerkRedemption, Long> {

    List<PerkRedemption> findByUserIdAndStatusOrderByCreatedAtAsc(Long userId, String status);

    /** Live (ACTIVE, unexpired) redemptions of one perk code for a user, oldest first. */
    @Query("SELECT r FROM PerkRedemption r, Perk p "
            + "WHERE r.perkId = p.id AND r.userId = :userId AND p.code = :code "
            + "AND r.status = 'ACTIVE' AND (r.expiresAt IS NULL OR r.expiresAt > :now) "
            + "ORDER BY r.createdAt ASC")
    List<PerkRedemption> findLiveByUserAndPerkCode(@Param("userId") Long userId,
                                                   @Param("code") String code,
                                                   @Param("now") Instant now);
}
