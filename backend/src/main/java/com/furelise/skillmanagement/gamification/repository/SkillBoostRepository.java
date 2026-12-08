package com.furelise.skillmanagement.gamification.repository;

import com.furelise.skillmanagement.gamification.model.SkillBoost;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

public interface SkillBoostRepository extends JpaRepository<SkillBoost, Long> {

    List<SkillBoost> findBySkillIdInAndExpiresAtAfter(Collection<Long> skillIds, Instant now);

    List<SkillBoost> findBySkillIdAndExpiresAtAfterOrderByExpiresAtDesc(Long skillId, Instant now);
}
