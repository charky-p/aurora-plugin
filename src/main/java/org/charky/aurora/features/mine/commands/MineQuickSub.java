package org.charky.aurora.features.mine.commands;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.type.Stairs;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.charky.aurora.common.util.TextUtils;
import org.charky.aurora.core.Aurora;
import org.charky.aurora.features.mine.AutoMines;
import org.charky.aurora.features.mine.MineBlock;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

// /aurora mine quick <name> <block> [stairs]:
// Places a 9x9 bedrock base, a 9x9x6 Aurora mine on top of it, and a ring of
// automine blocks spaced by 1 block with inward-facing stairs in between.
public class MineQuickSub extends MineSub {
    private static final int HALF = 4; // 9x9
    private static final int HEIGHT = 6;
    private static final int RING = 5; // 1 block outside the 9x9

    private final Aurora plugin;

    public MineQuickSub(Aurora plugin) {
        super(plugin);
        this.plugin = plugin;
    }

    @Override
    public void execute(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            TextUtils.error(sender, "Run this in-game where you want the mine centered");
            return;
        }
        if (args.length < 2) {
            TextUtils.usage(sender, getFullUsage());
            return;
        }

        String mineName = args[0];
        if (mineManager.exists(mineName)) {
            TextUtils.error(sender, "Mine '" + mineName + "' already exists");
            return;
        }

        String blockId = args[1].toLowerCase();
        if (!registry.hasBlock(blockId)) {
            TextUtils.error(sender, "Invalid block '" + args[1] + "', block must be in blocks.csv");
            return;
        }

        Material stairsMat = Material.STONE_BRICK_STAIRS;
        if (args.length >= 3) {
            Material parsed = Material.matchMaterial(args[2].toUpperCase());
            if (parsed == null || !(parsed.createBlockData() instanceof Stairs)) {
                TextUtils.error(sender, "Invalid stairs material '" + args[2] + "'");
                return;
            }
            stairsMat = parsed;
        }

        Location origin = player.getLocation();
        World world = origin.getWorld();
        int cx = origin.getBlockX();
        int cy = origin.getBlockY();
        int cz = origin.getBlockZ();

        // 1. 9x9 bedrock floor under the mine
        for (int dx = -HALF; dx <= HALF; dx++) {
            for (int dz = -HALF; dz <= HALF; dz++) {
                world.getBlockAt(cx + dx, cy - 1, cz + dz).setType(Material.BEDROCK, false);
            }
        }

        // 2. 9x9x6 Aurora mine
        Location loc1 = new Location(world, cx - HALF, cy, cz - HALF);
        Location loc2 = new Location(world, cx + HALF, cy + HEIGHT - 1, cz + HALF);
        try {
            mineManager.addMine(mineName, loc1, loc2, 101, 1200);
            mineManager.setBlocks(mineName, List.of(new MineBlock(registry.getMaterial(blockId), 100, blockId)));
            mineManager.resetMine(mineName);
        } catch (MineException e) {
            TextUtils.error(sender, e.getMessage());
            return;
        }

        // 3. Automine blocks spaced by 1 block around the bedrock, with stairs in between
        AutoMines autoMines = plugin.getAutoMines();
        int automineCount = 0;
        for (int i = -HALF; i <= HALF; i++) {
            boolean isAutomine = Math.abs(i) % 2 == 0;
            automineCount += placeRingSpot(world, cx + i, cy, cz - RING, isAutomine, blockId, stairsMat, BlockFace.SOUTH, autoMines);
            automineCount += placeRingSpot(world, cx + i, cy, cz + RING, isAutomine, blockId, stairsMat, BlockFace.NORTH, autoMines);
            automineCount += placeRingSpot(world, cx - RING, cy, cz + i, isAutomine, blockId, stairsMat, BlockFace.EAST, autoMines);
            automineCount += placeRingSpot(world, cx + RING, cy, cz + i, isAutomine, blockId, stairsMat, BlockFace.WEST, autoMines);
        }

        player.teleport(new Location(world, cx + 0.5, cy + HEIGHT, cz + 0.5, origin.getYaw(), origin.getPitch()));
        TextUtils.success(sender, "Created 9x9x6 mine '" + mineName + "' (" + blockId + ") with " + automineCount + " automine blocks and stairs");
    }

    private int placeRingSpot(World world, int x, int y, int z, boolean isAutomine,
                              String blockId, Material stairsMat, BlockFace facing, AutoMines autoMines) {
        Block target = world.getBlockAt(x, y, z);
        if (isAutomine) {
            autoMines.add(target, blockId);
            return 1;
        }
        Stairs data = (Stairs) stairsMat.createBlockData();
        data.setFacing(facing);
        target.setBlockData(data, false);
        return 0;
    }

    @Override
    public List<String> tabComplete(Player player, String[] args) {
        if (args.length == 2) return registry.getBlocks(args[1].toLowerCase());
        if (args.length == 3) {
            String prefix = args[2].toUpperCase();
            return Arrays.stream(Material.values())
                    .map(Material::name)
                    .filter(n -> n.endsWith("_STAIRS") && n.startsWith(prefix))
                    .limit(20)
                    .toList();
        }
        return Collections.emptyList();
    }

    @Override
    public String getUsage() {
        return "<name> <block> [stairs]";
    }

    @Override
    public String getName() {
        return "quick";
    }

    @Override
    public String getDescription() {
        return "Create a 9x9x6 mine on bedrock with automine blocks and stairs around it";
    }
}
