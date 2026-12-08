package com.furelise.skillmanagement.gamification.repository;

import com.furelise.skillmanagement.gamification.model.DailyCheckin;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DailyCheckinRepository extends JpaRepository<DailyCheckin, DailyCheckin.Id> {
}
