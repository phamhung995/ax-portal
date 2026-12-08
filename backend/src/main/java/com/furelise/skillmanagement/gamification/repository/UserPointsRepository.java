package com.furelise.skillmanagement.gamification.repository;

import com.furelise.skillmanagement.gamification.model.UserPoints;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface UserPointsRepository extends JpaRepository<UserPoints, Long> {

    /** Creates the balance row if absent (race-safe; loser is a no-op). */
    @Modifying
    @Query(value = "INSERT INTO user_points (user_id, balance, updated_at) "
            + "VALUES (:userId, 0, CURRENT_TIMESTAMP) ON CONFLICT (user_id) DO NOTHING",
            nativeQuery = true)
    void insertIfAbsent(@Param("userId") Long userId);

    /** Row lock serializing all point movements of one user. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM UserPoints p WHERE p.userId = :userId")
    Optional<UserPoints> findForUpdate(@Param("userId") Long userId);
}
