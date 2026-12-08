package com.furelise.skillmanagement.gamification.dto;

/** POST /api/v1/gamification/check-in (BA FR-G2). A repeat check-in on the
 *  same VN day is not an error: alreadyCheckedIn=true, pointsEarned=0. */
public record CheckInResponse(
        int balance,
        int streak,
        int pointsEarned,
        int bonusEarned,
        boolean alreadyCheckedIn,
        boolean freezeUsed
) {
}
