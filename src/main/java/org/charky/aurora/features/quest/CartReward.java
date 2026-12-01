package org.charky.aurora.features.quest;

// A reward waiting in the Reward Cart: what it was for and what it pays.
// booster and cosmetic are ids, null for none
public record CartReward(String id, long created, String title, double coins, int essence, String booster, String cosmetic) {
}
