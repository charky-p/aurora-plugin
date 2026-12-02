package org.charky.aurora.features.player;

import java.util.List;

// Prestige milestones: free and kept for good, by how many times a player has prestiged.
// Strong early so the next run is much easier, and the World Key (the Caverns, the
// next world on the main line, not built yet) comes at WORLD_KEY. Fortune, XP and Coins add up as percents
public final class Milestones {
    public static final int WORLD_KEY = 1;
    public static final int GOLD_NAME = 10;

    // fortune and xpCoins in percent, slots more wisp slots
    public record Milestone(int prestige, double fortune, double xpCoins, int slots, List<String> rewards) {
    }

    public static final List<Milestone> ALL = List.of(
            new Milestone(1, 100, 0, 1, List.of("+100% Fortune", "+1 wisp slot", "the ✦ star", "the World Key (the Caverns)")),
            new Milestone(2, 0, 50, 0, List.of("+50% XP and Coins")),
            new Milestone(3, 50, 0, 0, List.of("+50% Fortune")),
            new Milestone(4, 0, 0, 1, List.of("+1 wisp slot")),
            new Milestone(5, 0, 50, 0, List.of("+50% XP and Coins")),
            new Milestone(6, 50, 0, 0, List.of("+50% Fortune")),
            new Milestone(7, 0, 50, 0, List.of("+50% XP and Coins")),
            new Milestone(8, 0, 0, 1, List.of("+1 wisp slot")),
            new Milestone(9, 50, 0, 0, List.of("+50% Fortune")),
            new Milestone(10, 100, 0, 0, List.of("+100% Fortune", "a gold name")));

    private Milestones() {
    }

    // The milestone this prestige reaches, null for none
    public static Milestone at(int prestige) {
        for (Milestone milestone : ALL) {
            if (milestone.prestige() == prestige) return milestone;
        }
        return null;
    }

    // What every milestone up to this prestige adds: Fortune as a fraction (1.0 for +100%)
    public static double fortune(int prestige) {
        return ALL.stream().filter(m -> m.prestige() <= prestige).mapToDouble(Milestone::fortune).sum() / 100.0;
    }

    // XP and Coins as a fraction
    public static double xpCoins(int prestige) {
        return ALL.stream().filter(m -> m.prestige() <= prestige).mapToDouble(Milestone::xpCoins).sum() / 100.0;
    }

    public static int slots(int prestige) {
        return ALL.stream().filter(m -> m.prestige() <= prestige).mapToInt(Milestone::slots).sum();
    }
}
