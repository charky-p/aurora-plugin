package org.charky.aurora.features.farming;

import org.bukkit.Location;

// A field of a farm: wheat broken inside it regrows instead of dropping like vanilla.
// Corners are stored lowest first, like a fishing area
public record FarmPlot(String name, String farm, String world, int x1, int y1, int z1, int x2, int y2, int z2) {

    public static FarmPlot of(String name, String farm, Location a, Location b) {
        return new FarmPlot(name, farm, a.getWorld().getName(),
                Math.min(a.getBlockX(), b.getBlockX()), Math.min(a.getBlockY(), b.getBlockY()), Math.min(a.getBlockZ(), b.getBlockZ()),
                Math.max(a.getBlockX(), b.getBlockX()), Math.max(a.getBlockY(), b.getBlockY()), Math.max(a.getBlockZ(), b.getBlockZ()));
    }

    public boolean contains(Location at) {
        if (at.getWorld() == null || !at.getWorld().getName().equals(world)) return false;
        return at.getBlockX() >= x1 && at.getBlockX() <= x2
                && at.getBlockY() >= y1 && at.getBlockY() <= y2
                && at.getBlockZ() >= z1 && at.getBlockZ() <= z2;
    }
}
