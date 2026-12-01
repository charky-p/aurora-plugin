package org.charky.aurora.features.mine;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Material;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.charky.aurora.features.tool.ToolManager;
import org.charky.aurora.features.perk.PerkManager;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockDamageAbortEvent;
import org.bukkit.event.block.BlockDamageEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.block.LeavesDecayEvent;
import org.bukkit.inventory.ItemStack;
import org.charky.aurora.common.util.ItemStats;
import org.charky.aurora.common.util.TextUtils;
import org.charky.aurora.features.player.Prestige;
import org.charky.aurora.features.wisp.WispManager;
import org.charky.aurora.common.util.MiningTool;
import org.charky.aurora.core.Aurora;
import org.charky.aurora.features.build.BuildManager;
import org.charky.aurora.features.tutorial.TutorialManager;
import org.charky.aurora.core.DataRegistry;
import org.charky.aurora.features.player.BackpackManager;
import org.charky.aurora.features.metrics.MetricsManager;
import org.charky.aurora.features.collection.CollectionManager;
import org.charky.aurora.features.player.Essence;
import org.charky.aurora.features.booster.Boosters;
import org.charky.aurora.features.player.LevelManager;
import org.charky.aurora.features.player.PlayerManager;
import org.charky.aurora.features.player.ScoreboardManager;
import org.charky.aurora.common.loot.MenuItem;

import java.util.ArrayList;
import java.util.List;

public class MineListener implements Listener {
    // How far the block a player is mining can be from them
    private static final int REACH = 6;

    private final MineManager manager;
    private final PlayerManager players;
    private final ScoreboardManager scoreboard;
    private final BackpackManager backpackManager;
    private final MetricsManager metrics;
    private final DataRegistry registry;
    private final LevelManager levels;
    private final CollectionManager collections;

    private final PerkManager perks;
    private static final int CRIT_MULTIPLIER = 2;

    private final TutorialManager tutorial;
    private final MiningMobs miningMobs;
    // For the storm, made after the listeners
    private final Aurora plugin;
    private final WispManager wisps;
    private final BuildManager build;

    public MineListener(Aurora plugin) {
        this.manager = plugin.getMineManager();
        this.players = plugin.getPlayerManager();
        this.tutorial = plugin.getTutorialManager();
        this.miningMobs = plugin.getMiningMobs();
        this.plugin = plugin;
        this.wisps = plugin.getWispManager();
        this.scoreboard = plugin.getScoreboardManager();
        this.registry = plugin.getRegistry();
        this.backpackManager = plugin.getBackpackManager();
        this.levels = plugin.getLevelManager();
        this.collections = plugin.getCollectionManager();
        this.perks = plugin.getPerkManager();
        this.build = plugin.getBuildManager();
        this.metrics = plugin.getMetricsManager();
    }

    // HIGH, not MONITOR: this changes the event, and MONITOR is for watching only
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMine(BlockBreakEvent event) {
        Player player = event.getPlayer();
        // Build worlds have no mines: builders break for real, everyone else not at all
        if (build.isBuildWorld(player.getWorld())) {
            if (!build.canBuild(player, player.getWorld())) event.setCancelled(true);
            return;
        }
        event.setDropItems(false);
        // Players never really break blocks, the mine sets them to air itself below,
        // so nothing outside a mine can be broken. Admins break for real to build,
        // unless they turned it off with /aurora breaking
        if (!manager.breaksForReal(player)) event.setCancelled(true);

        ItemStack pick = player.getInventory().getItemInMainHand();
        processBlock(player, pick, event.getBlock(), false);

        // The blocks Blast breaks around it pay drops and Coins but no XP, so levels go
        // with time played, not with how many blocks one swing takes (xp_pace.py)
        int blast = ItemStats.level(pick, "blast");
        if (blast > 0) {
            for (Block target : blastArea(player, event.getBlock(), blast)) {
                if (target.getType() != Material.BEDROCK && target.getType() != Material.AIR) {
                    processBlock(player, pick, target, true);
                }
            }
        }

        scoreboard.updateBoard(player);
    }

    // Buckets are placing too: no lava, water or anything else poured, and nothing scooped
    // up, by anyone who can't build there (the Gauntlet's PvP zone lets water in itself)
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBucket(org.bukkit.event.player.PlayerBucketEmptyEvent event) {
        Player player = event.getPlayer();
        if (!player.hasPermission("aurora.admin") && !build.canBuild(player, player.getWorld())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onScoop(org.bukkit.event.player.PlayerBucketFillEvent event) {
        Player player = event.getPlayer();
        if (!player.hasPermission("aurora.admin") && !build.canBuild(player, player.getWorld())) event.setCancelled(true);
    }

    // No fire lit by players who can't build there: flint and steel, fire charges
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onIgnite(org.bukkit.event.block.BlockIgniteEvent event) {
        Player player = event.getPlayer();
        if (player != null && !player.hasPermission("aurora.admin") && !build.canBuild(player, player.getWorld())) event.setCancelled(true);
    }

    // Players can't break anything outside a mine, so a placed block would stay for
    // good, and one placed in a mined out spot would pay out that mine's drop
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        Player player = event.getPlayer();
        if (!player.hasPermission("aurora.admin") && !build.canBuild(player, player.getWorld())) event.setCancelled(true);
    }

    private void processBlock(Player player, ItemStack pick, Block block, boolean blasted) {
        mine(player, pick, block, manager.getBlockIdAt(block.getLocation()), false, blasted);
    }

    // An automine block mined by looking at it (AutoMines): it pays like the same block
    // in a mine, but stays where it is
    public void automine(Player player, ItemStack pick, Block block, String dropId) {
        mine(player, pick, block, dropId, true, false);
    }

    private void mine(Player player, ItemStack pick, Block block, String dropId, boolean automine, boolean blasted) {
        if (!registry.hasBlock(dropId)) return;
        // Someone else's tool mines nothing, so nobody is boosted by a friend's pick
        if (ToolManager.someoneElses(player, pick)) {
            player.sendActionBar(TextUtils.parse("<bad><b>That isn't your tool"));
            return;
        }

        int density = registry.getDensity(dropId);
        // Only the right tool mines a block at all: a pick does nothing to a log. A bare
        // hand always mines what the axe, shovel and hoe do, slowly and with no Fortune
        if (!rightTool(pick, block.getType()) && !bareHanded(pick, block.getType())) {
            player.sendActionBar(Component.text("Wrong tool, this needs " + MiningTool.forBlock(block.getType()).withArticle(),
                    NamedTextColor.RED, TextDecoration.BOLD));
            return;
        }
        // A block's density is the Efficiency it is meant for (MiningSpeed): short of it
        // the block mines slowly with its base drops only, too far short not at all.
        // Fortune only adds drops, from the held tool and the wisp's pets
        double efficiency = ItemStats.value(pick, "efficiency");
        if (!MiningSpeed.canMine(efficiency, density)) {
            metrics.gatedBlock(player, dropId);
            player.sendActionBar(TextUtils.parse("<bad><b>Needs ⛏ Efficiency " + (density - MiningSpeed.MAX_SHORT)));
            return;
        }
        boolean below = MiningSpeed.belowDensity(efficiency, density);
        Boosters boosters = plugin.getBoosters();
        double fortune = below ? 0 : ItemStats.value(pick, "fortune") + wisps.bonus(player.getUniqueId(), "fortune")
                + boosters.personal(player.getUniqueId(), "fortune");
        List<MenuItem> blockDrops = registry.getBlockDrops(dropId, fortune);
        // A global Fortune booster multiplies what dropped, never below the density
        double dropBoost = boosters.multiplier("fortune");
        if (!below && dropBoost > 1) blockDrops.forEach(drop -> drop.setAmount((int) Math.round(drop.getAmount() * dropBoost)));
        // The Crit Rate perk, on top of Fortune and likewise never below the density
        if (!below && !blockDrops.isEmpty() && perks.rollCrit(player)) {
            blockDrops.forEach(drop -> drop.setAmount(drop.getAmount() * CRIT_MULTIPLIER));
            player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.3f, 1.8f);
        }
        backpackManager.get(player.getUniqueId()).collect(player, blockDrops);
        tutorial.mined(player, blockDrops);

        // Luck is about Coins now (below), Essence's rare roll scales with Essence Boost pets
        Essence.roll(player, 0, wisps.bonus(player.getUniqueId(), "essence_boost") + boosters.personal(player.getUniqueId(), "essence"),
                boosters.multiplier("essence"), players);

        // Only break if it is a block with a drop. Counted towards the reset only
        // once broken, or swinging at a block you can't mine would reset the mine
        if (blockDrops.isEmpty()) return;

        players.addMined(player);
        metrics.mined(player, dropId, blockDrops);
        // XP and Coins come from the block's own xp (not Fortune-inflated drops),
        // scaled by Aurora Storms, Wisp pets and Prestige
        long base = Math.round(registry.getBlockXp(dropId) * plugin.getStorms().multiplier());
        // The wisp's pets boost both by their percent
        int prestige = players.get(player) == null ? 0 : players.get(player).getPrestige();
        // A personal booster adds its % to the pets', a global one multiplies the lot
        long xp = blasted ? 0 : Math.round(base * ((wisps.bonus(player.getUniqueId(), "xp_boost") + boosters.personal(player.getUniqueId(), "xp")) / 100
                + Prestige.xpMultiplier(prestige)) * boosters.multiplier("xp"));
        double coins = base * Prestige.COINS_PER_XP * ((wisps.bonus(player.getUniqueId(), "coin_boost") + boosters.personal(player.getUniqueId(), "coins")) / 100
                + Prestige.coinMultiplier(prestige)) * boosters.multiplier("coins");
        levels.addXp(player, xp);
        players.addCoins(player, coins);
        players.showGain(player, xp, coins, blockDrops);
        wisps.mined(player, dropId, blasted ? 0 : base, 0);
        collections.add(player, blockDrops);
        if (plugin.getQuests() != null) plugin.getQuests().mined(player, dropId);
        if (automine) {
            // A mob it wakes stands on top of it
            miningMobs.rolled(player, dropId, block.getRelative(org.bukkit.block.BlockFace.UP), 0);
            return;
        }
        block.setType(Material.AIR, false);
        manager.handleBlockBreak(block.getLocation());
        miningMobs.rolled(player, dropId, block, 0);
    }

    // A mine block breaks in the time MiningSpeed gives for the tool's Efficiency against
    // its density, whatever block it looks like: the player's break speed is set, when
    // they start on it, to what makes vanilla take that long with this tool
    @EventHandler
    public void onBlockDamage(BlockDamageEvent event) {
        Player player = event.getPlayer();
        Block block = event.getBlock();
        String dropId = manager.getBlockIdAt(block.getLocation());
        ItemStack tool = event.getItemInHand();
        Float toolSpeed = ruleSpeed(tool, block.getType());
        float hardness = block.getType().getHardness();
        // Not a mine block, a bare hand, or a block that breaks at once anyway
        if (dropId == null || !registry.hasBlock(dropId) || toolSpeed == null || toolSpeed <= 0 || hardness <= 0) {
            setBreakSpeed(player, 1.0);
            return;
        }
        if (ToolManager.someoneElses(player, tool)) {
            setBreakSpeed(player, 0.0);
            player.sendActionBar(TextUtils.parse("<bad><b>That isn't your tool"));
            return;
        }
        int density = registry.getDensity(dropId);
        double efficiency = ItemStats.value(tool, "efficiency");
        if (!MiningSpeed.canMine(efficiency, density)) {
            setBreakSpeed(player, 0.0);
            player.sendActionBar(TextUtils.parse("<bad><b>Needs ⛏ Efficiency " + (density - MiningSpeed.MAX_SHORT)));
            return;
        }
        setBreakSpeed(player, MiningSpeed.scale(toolSpeed, hardness, MiningSpeed.ticks(efficiency, density)));
    }

    @EventHandler
    public void onBlockDamageAbort(BlockDamageAbortEvent event) {
        setBreakSpeed(event.getPlayer(), 1.0);
    }

    // The speed is saved with the player, so one who left mid-block starts normal again
    @EventHandler
    public void onJoin(org.bukkit.event.player.PlayerJoinEvent event) {
        setBreakSpeed(event.getPlayer(), 1.0);
    }

    // The speed of the tool's own rule for a block (ItemFactory.setRules), null if none
    private static Float ruleSpeed(ItemStack tool, Material block) {
        if (tool == null || !tool.hasItemMeta()) return null;
        for (org.bukkit.inventory.meta.components.ToolComponent.ToolRule rule : tool.getItemMeta().getTool().getRules()) {
            if (rule.getBlocks().contains(block)) return rule.getSpeed();
        }
        return null;
    }

    private static void setBreakSpeed(Player player, double scale) {
        AttributeInstance attr = player.getAttribute(Attribute.BLOCK_BREAK_SPEED);
        if (attr != null && attr.getBaseValue() != scale) attr.setBaseValue(scale);
    }

    // Whether a tool mines a block at all, for the automine blocks
    public boolean mines(ItemStack tool, Material block) {
        return rightTool(tool, block) || bareHanded(tool, block);
    }

    // Does this tool's own rules cover the block. Read from the registry's copy of
    // the item, so tools made before a rule changed follow the current rules
    private boolean rightTool(ItemStack tool, Material block) {
        String id = DataRegistry.itemId(tool);
        ItemStack template = id == null ? null : registry.getAllItems().get(id);
        ItemStack source = template != null ? template : tool;
        if (source == null || !source.hasItemMeta() || !source.getItemMeta().hasTool()) return false;
        return source.getItemMeta().getTool().getRules().stream()
                .anyMatch(rule -> rule.getBlocks().contains(block));
    }

    // An empty hand on a block for the axe, shovel or hoe, so their first purchase
    // can be paid in blocks punched out
    private static boolean bareHanded(ItemStack hand, Material block) {
        if (hand != null && !hand.getType().isAir()) return false;
        return MiningTool.forBlock(block) != MiningTool.PICKAXE;
    }

    // Leaves in a mine have no logs near them, so they would decay away and drop
    // saplings. Mine leaves stay until they are mined or the mine resets
    @EventHandler(ignoreCancelled = true)
    public void onLeavesDecay(LeavesDecayEvent event) {
        if (manager.getMineAt(event.getBlock().getLocation()) != null) event.setCancelled(true);
    }

    // Every block blast breaks besides the one mined, a patch on the face that was
    // hit, see BlastShape
    private List<Block> blastArea(Player player, Block center, int level) {
        BlockFace face = hitFace(player);
        BlockFace facing = player.getFacing();

        List<Block> area = new ArrayList<>();
        for (int[] offset : BlastShape.offsets(level, face.getModX(), face.getModY(), face.getModZ(),
                facing.getModX(), facing.getModZ())) {
            area.add(center.getRelative(offset[0], offset[1], offset[2]));
        }
        return area;
    }

    // The side of the block the player is looking at. If that can't be traced it is
    // worked out from where they look: steeply down is the top of a block, steeply up
    // the bottom, otherwise the side facing them
    private static BlockFace hitFace(Player player) {
        BlockFace traced = player.getTargetBlockFace(REACH);
        if (traced != null && traced.isCartesian()) return traced;

        float pitch = player.getLocation().getPitch();
        if (pitch > 45) return BlockFace.UP;
        if (pitch < -45) return BlockFace.DOWN;
        return player.getFacing().getOppositeFace();
    }
}
