package com.furelise.skillmanagement.gamification.model;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.time.Instant;
import java.util.Objects;

/** One awarded badge (BA §10.5). Badges are recognition, not points —
 *  except FIRST_STEP, which also pays +20 once via the ledger. */
@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
@Entity
@Table(name = "user_achievements")
public class UserAchievement {

    @EmbeddedId
    private Id id;

    @Column(name = "awarded_at", nullable = false, updatable = false)
    private Instant awardedAt;

    @jakarta.persistence.PrePersist
    protected void onCreate() {
        if (awardedAt == null) {
            awardedAt = Instant.now();
        }
    }

    @Data
    @Embeddable
    @AllArgsConstructor
    @NoArgsConstructor
    public static class Id implements Serializable {
        @Column(name = "user_id")
        private Long userId;
        @Column(length = 50)
        private String code;

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof Id other)) return false;
            return Objects.equals(userId, other.userId)
                    && Objects.equals(code, other.code);
        }

        @Override
        public int hashCode() {
            return Objects.hash(userId, code);
        }
    }
}
