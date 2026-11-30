package org.charky.aurora.features.mine;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;
import org.charky.aurora.core.Aurora;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

public class Mine {
    // One second, matches the floor MineCreateSub already uses
    private static final long MIN_DELAY_TICKS = 20L;

    private final Aurora plugin;
    private final MineManager manager;
    private final MineData data;
    private List<MineBlock> blocks;
    private BukkitTask task;
    private int blocksBroken;
    private long lastResetTick = -1;
    // For metric_mines: when it last refilled and when a block was last broken in it
    private long lastResetMs = System.currentTimeMillis();
    private long lastBreakMs = 0;
    // A refill's player count takes anyone this close to the mine's box
    private static final int NEAR_BLOCKS = 16;

    public Mine(Aurora plugin, MineManager manager, MineData data, List<MineBlock> blocks) {
        this.plugin = plugin;
        this.manager = manager;
        this.data = data;
        this.blocks = blocks;
    }

    public void setBlocks(List<MineBlock> blocks) {
        this.blocks = blocks;
    }

    public List<MineBlock> getBlocks() {
        return blocks;
    }

    public void setThreshold(double threshold) {
        data.setThreshold(threshold);
    }

    public void setDelay(int delay) {
        data.setDelay(delay);
    }

    public void rename(String name) {
        data.setName(name);
    }

    public MineData getData() {
        return data;
    }

    public void setLocations(Location location1, Location location2) {
        data.setLocations(location1, location2);
    }

    public void startTimer() {
        stopTimer();
        // A delay of 0 or less would reset the mine every tick
        long delayTicks = Math.max(MIN_DELAY_TICKS, this.data.getDelay());
        this.task = Bukkit.getScheduler().runTaskTimer(this.plugin, this::timedReset, delayTicks, delayTicks);
    }

    public void stopTimer() {
        if (this.task != null) {
            this.task.cancel();
            this.task = null;
        }
    }

    // Filling unloaded chunks would load them on the main thread every delay, for a
    // mine nobody is near. Skipped, the next timer resets it once someone is close
    private void timedReset() {
        World world = Bukkit.getWorld(this.data.getWorld());
        if (world == null || !chunksLoaded(world)) return;
        resetMine("timer");
    }

    private boolean chunksLoaded(World world) {
        for (int cx = this.data.getX1() >> 4; cx <= this.data.getX2() >> 4; cx++) {
            for (int cz = this.data.getZ1() >> 4; cz <= this.data.getZ2() >> 4; cz++) {
                if (!world.isChunkLoaded(cx, cz)) return false;
            }
        }
        return true;
    }

    public void handleBlockBreak() {
        this.blocksBroken++;
        this.lastBreakMs = System.currentTimeMillis();
        // A mined out mine always refills, even with the threshold off (above 100)
        long volume = data.getBox().volume();
        if (blocksBroken < volume && (double) blocksBroken / volume * 100 < data.getThreshold()) return;

        // Ensure we only reset at most once a tick, e.g. blast pickaxe
        if (this.lastResetTick == Bukkit.getCurrentTick()) return;

        this.resetMine(blocksBroken >= volume ? "mined" : "threshold");
        this.startTimer();
    }

    public boolean atLoc(Location location) {
        return data.getBox().contains(location);
    }

    public Location getTpLocation() {
        World world = Bukkit.getWorld(this.data.getWorld());
        if (world == null) return null;

        return new Location(world, this.data.getTpX(), this.data.getTpY(), this.data.getTpZ());
    }

    public void setTp(double x, double y, double z) {
        data.updateTeleport(x, y, z);
    }

    public void resetMine() {
        resetMine("manual");
    }

    // A refill, recorded for the metrics unless nobody had touched it or was near
    private void resetMine(String cause) {
        World here = Bukkit.getWorld(this.data.getWorld());
        int near = here == null ? 0 : nearby(here);
        if (blocksBroken > 0 || near > 0) {
            long now = System.currentTimeMillis();
            org.charky.aurora.features.metrics.Metrics.mineReset(new org.charky.aurora.core.database.MetricStore.MineReset(
                    now, data.getName(), cause, blocksBroken, data.getBox().volume(), (now - lastResetMs) / 1000.0,
                    lastBreakMs == 0 ? -1 : (now - lastBreakMs) / 1000.0, near));
            lastResetMs = now;
        }
        this.blocksBroken = 0;
        this.lastResetTick = Bukkit.getCurrentTick();
        World world = Bukkit.getWorld(this.data.getWorld());
        if (world == null) return;

        for (int x = this.data.getX1(); x <= this.data.getX2(); x++) {
            for (int y = this.data.getY1(); y <= this.data.getY2(); y++) {
                for (int z = this.data.getZ1(); z <= this.data.getZ2(); z++) {
                    MineBlock choice = this.getRandomBlock();
                    world.getBlockAt(x, y, z).setType(choice.material(), false);

                    Location location = new Location(world, x, y, z);
                    manager.registerBlock(location, choice.id());
                }
            }
        }

        for (Player player : world.getPlayers()) {
            if (!isInside(player.getLocation())) continue;

            Location tpLocation = new Location(world, data.getTpX(), data.getTpY(), data.getTpZ(),
                    player.getLocation().getYaw(), player.getLocation().getPitch());
            player.teleport(tpLocation);
        }
    }

    // Players within NEAR_BLOCKS of the mine's box
    private int nearby(World world) {
        int count = 0;
        for (Player player : world.getPlayers()) {
            Location at = player.getLocation();
            if (at.getX() >= data.getX1() - NEAR_BLOCKS && at.getX() <= data.getX2() + 1 + NEAR_BLOCKS
                    && at.getY() >= data.getY1() - NEAR_BLOCKS && at.getY() <= data.getY2() + 1 + NEAR_BLOCKS
                    && at.getZ() >= data.getZ1() - NEAR_BLOCKS && at.getZ() <= data.getZ2() + 1 + NEAR_BLOCKS) count++;
        }
        return count;
    }

    // Feet inside the blocks being refilled. Upper bounds are exclusive, so someone
    // standing on top of the mine (feet at y2 + 1) stays where they are
    private boolean isInside(Location location) {
        return location.getX() >= data.getX1() && location.getX() < data.getX2() + 1 &&
                location.getY() >= data.getY1() && location.getY() < data.getY2() + 1 &&
                location.getZ() >= data.getZ1() && location.getZ() < data.getZ2() + 1;
    }

    private MineBlock getRandomBlock() {
        double random = ThreadLocalRandom.current().nextDouble(100.0);
        double totalWeight = 0.0;

        for (MineBlock block : this.blocks) {
            totalWeight += block.percentage();

            if (random < totalWeight) {
                return block;
            }
        }

        return blocks.getLast();
    }
}
