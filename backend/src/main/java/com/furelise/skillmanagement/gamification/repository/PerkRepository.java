package com.furelise.skillmanagement.gamification.repository;

import com.furelise.skillmanagement.gamification.model.Perk;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface PerkRepository extends JpaRepository<Perk, Long> {

    Optional<Perk> findByCode(String code);

    List<Perk> findByActiveOrderByCostAsc(String active);
}
