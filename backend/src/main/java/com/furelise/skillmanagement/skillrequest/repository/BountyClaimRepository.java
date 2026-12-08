package com.furelise.skillmanagement.skillrequest.repository;

import com.furelise.skillmanagement.skillrequest.model.BountyClaim;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;

public interface BountyClaimRepository extends JpaRepository<BountyClaim, Long> {

    List<BountyClaim> findByRequestIdOrderByCreatedAtAsc(Long requestId);

    boolean existsByRequestIdAndSkillId(Long requestId, Long skillId);

    List<BountyClaim> findByStatusOrderByCreatedAtAsc(String status);

    /**
     * Anti-fraud pair limit (BA §11.3): accepted/auto-awarded claims between
     * the same (request creator, claimant) pair since an instant.
     */
    @Query("SELECT COUNT(c) FROM BountyClaim c, SkillRequest r "
            + "WHERE c.requestId = r.id AND r.createdBy = :creatorId "
            + "AND c.claimantId = :claimantId "
            + "AND c.status IN ('ACCEPTED', 'AUTO_AWARDED') "
            + "AND c.decidedAt >= :since")
    long countAcceptedBetweenPairSince(@Param("creatorId") Long creatorId,
                                       @Param("claimantId") Long claimantId,
                                       @Param("since") Instant since);
}
