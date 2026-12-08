package com.furelise.skillmanagement.gamification.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

/** One perk purchase. Status: ACTIVE | USED | EXPIRED. Points are deducted
 *  at redeem time and never refunded (BA §10.4). */
@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
@Entity
@Table(name = "perk_redemptions")
public class PerkRedemption {

    public static final String STATUS_ACTIVE = "ACTIVE";
    public static final String STATUS_USED = "USED";
    public static final String STATUS_EXPIRED = "EXPIRED";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "perk_id", nullable = false)
    private Long perkId;

    @Column(nullable = false)
    private int cost;

    @Column(nullable = false, length = 20)
    @Builder.Default
    private String status = STATUS_ACTIVE;

    /** Boosted skill (boost perks only), else NULL. */
    @Column(name = "ref_skill_id")
    private Long refSkillId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "expires_at")
    private Instant expiresAt;

    @jakarta.persistence.PrePersist
    protected void onCreate() {
        if (createdAt == null) {
            createdAt = Instant.now();
        }
    }

    /** ACTIVE and not past its expiry (null expiry = never expires). */
    public boolean isLiveAt(Instant now) {
        return STATUS_ACTIVE.equals(status)
                && (expiresAt == null || expiresAt.isAfter(now));
    }
}
