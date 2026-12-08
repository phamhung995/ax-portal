package com.furelise.skillmanagement.gamification.dto;

/** POST /api/v1/gamification/perks/{code}/redeem body. skillId is required
 *  for boost perks, ignored otherwise. */
public record RedeemPerkRequest(Long skillId) {
}
