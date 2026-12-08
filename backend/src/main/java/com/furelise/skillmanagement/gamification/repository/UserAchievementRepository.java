package com.furelise.skillmanagement.gamification.repository;

import com.furelise.skillmanagement.gamification.model.UserAchievement;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface UserAchievementRepository extends JpaRepository<UserAchievement, UserAchievement.Id> {

    List<UserAchievement> findByIdUserIdOrderByAwardedAtAsc(Long userId);
}
