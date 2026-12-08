package com.furelise.skillmanagement.gamification.service;

import java.time.ZoneId;

/**
 * Single home for the gamification point table + daily caps (BA §10.1-10.2,
 * chốt 16/11). Points are a currency SEPARATE from reputation: they buy
 * utilities/status only, never tier, approval rights or reputation rank.
 * All day boundaries (caps, check-in, streak) use Asia/Ho_Chi_Minh.
 */
public final class GamificationRules {

    public static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    // Earn amounts (BA §10.1)
    public static final int POINTS_FULFILL = 80;
    public static final int POINTS_PUBLISH = 50;
    public static final int POINTS_CHECK_IN = 10;
    public static final int POINTS_STREAK_7_BONUS = 20;
    public static final int POINTS_STREAK_30_BONUS = 50;
    public static final int POINTS_FIRST_STEP = 20;
    public static final int POINTS_INSTALL = 5;
    public static final int POINTS_INSTALL_AUTHOR = 5;
    public static final int POINTS_RATING = 2;
    public static final int POINTS_COMMENT = 2;
    public static final int POINTS_COMMENT_BONUS = 3;
    public static final int POINTS_VOTE = 1;
    public static final int POINTS_READ_NEWS = 1;

    // Daily caps (BA §10.2); -1 / absent = uncapped
    public static final int CAP_INSTALL = 25;
    public static final int CAP_INSTALL_AUTHOR = 25;
    public static final int CAP_RATING = 10;
    public static final int CAP_COMMENT = 10;
    public static final int CAP_COMMENT_BONUS = 10;
    public static final int CAP_VOTE = 10;
    public static final int CAP_READ_NEWS = 5;

    // Ledger types (points_transactions.type, VARCHAR(30))
    public static final String TYPE_CHECK_IN = "CHECK_IN";
    public static final String TYPE_STREAK_BONUS = "STREAK_BONUS";
    public static final String TYPE_FIRST_STEP_BONUS = "FIRST_STEP_BONUS";
    public static final String TYPE_PUBLISH_SKILL = "PUBLISH_SKILL";
    public static final String TYPE_INSTALL = "INSTALL";
    public static final String TYPE_INSTALL_AUTHOR = "INSTALL_AUTHOR";
    public static final String TYPE_RATING = "RATING";
    public static final String TYPE_COMMENT = "COMMENT";
    public static final String TYPE_COMMENT_BONUS = "COMMENT_BONUS";
    public static final String TYPE_VOTE = "VOTE";
    public static final String TYPE_READ_NEWS = "READ_NEWS";
    public static final String TYPE_FULFILL_REQUEST = "FULFILL_REQUEST";
    public static final String TYPE_PERK_REDEEM = "PERK_REDEEM";
    public static final String TYPE_BOUNTY_STAKE = "BOUNTY_STAKE";
    public static final String TYPE_BOUNTY_AWARD = "BOUNTY_AWARD";
    public static final String TYPE_BOUNTY_REFUND = "BOUNTY_REFUND";

    // Perk codes (seeded in V128)
    public static final String PERK_STREAK_FREEZE = "STREAK_FREEZE";
    public static final String PERK_BOOST_SMALL = "BOOST_SMALL";
    public static final String PERK_BOOST_LARGE = "BOOST_LARGE";
    public static final String PERK_PRIORITY_REVIEW = "PRIORITY_REVIEW";
    public static final String PERK_EARLY_ACCESS = "EARLY_ACCESS";

    // Achievement codes
    public static final String ACH_FIRST_STEP = "FIRST_STEP";
    public static final String ACH_STREAK_7 = "STREAK_7";
    public static final String ACH_STREAK_30 = "STREAK_30";

    private GamificationRules() {
    }
}
