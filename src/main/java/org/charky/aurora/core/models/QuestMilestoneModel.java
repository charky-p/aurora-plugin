package org.charky.aurora.core.models;

// One tier of a lifetime milestone line, see quest_milestones.csv
public class QuestMilestoneModel {
    // blocks, mobs, playtime (minutes) or dailies
    public String line;
    public int tier;
    public long target;
    public int essence;
    // A cosmetic id given with it, empty for none
    public String cosmetic = "";
}
