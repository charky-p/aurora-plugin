package org.charky.aurora.core.models;

import java.util.ArrayList;
import java.util.List;

// One zone of upgrades.yml, generated from upgrades.csv with the prices worked out
public class UpgradeModel {
    public String name;
    public String realm;
    public String region;
    // Marked released in regions.csv, players are not shown the rest
    public boolean released;
    // The player level its region needs, regions.csv
    public int level;
    // The prestige its region needs, regions.csv
    public int prestige;
    // The zones played before this one, worked out from zones.csv and regions.csv
    public List<String> before = new ArrayList<>();
    // The blocks of its mines and its mobs, so the metrics know which zone something happened in
    public List<String> blocks = new ArrayList<>();
    public List<String> mobs = new ArrayList<>();
    public List<StepModel> steps = new ArrayList<>();
    // Tools a trader of their own sells here (traders.csv upgrades:<zone>@<tool>), left
    // out of the zone's main trader
    public List<String> split = new ArrayList<>();
    // Its place among every zone of its world, and its number among those with a mine
    // (ZONE #n), worked out by generate.py
    public int place;
    public int number;

    public static class StepModel {
        public String tool;
        public String stat;
        // A number, or the name of a material
        public String level;
        public List<GuiModel.CostEntry> cost = new ArrayList<>();
    }
}
