package com.furelise.skillmanagement.gamification.dto;

/** One "how to earn points" row for the UI (dailyCap null = uncapped). */
public record EarnRuleItem(String action, int points, Integer dailyCap) {
}
