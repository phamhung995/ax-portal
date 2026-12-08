package com.furelise.skillmanagement.skillrequest.repository;

import com.furelise.skillmanagement.skillrequest.model.SkillRequest;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

/**
 * Repository for skill_requests.
 * All requests are visible to every authenticated user (no scope concept),
 * so no visibility Specification is needed.
 */
public interface SkillRequestRepository
        extends JpaRepository<SkillRequest, Long>, JpaSpecificationExecutor<SkillRequest> {

    /** Requests fulfilled by any of the given skills (contributor fulfilled count, GĐ5). */
    long countByFulfilledSkillIdInAndFulfillmentStatus(List<Long> skillIds, String fulfillmentStatus);

    /** Row lock for bounty state transitions (payout/refund must not race). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM SkillRequest r WHERE r.id = :id")
    Optional<SkillRequest> findForUpdate(@Param("id") Long id);

    List<SkillRequest> findByBountyStatus(String bountyStatus);
}
