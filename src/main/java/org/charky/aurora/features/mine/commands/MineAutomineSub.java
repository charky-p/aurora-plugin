package org.charky.aurora.features.mine.commands;

import org.bukkit.block.Block;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.charky.aurora.common.util.TextUtils;
import org.charky.aurora.core.Aurora;
import org.charky.aurora.features.mine.AutoMines;

import java.util.Collections;
import java.util.List;

// /aurora mine automine add <block> | remove: makes the block you look at an automine
// block of a blocks.csv block (it turns into that block's look), or makes it a plain
// block again. See AutoMines
public class MineAutomineSub extends MineSub {
    private static final int REACH = 8;

    private final Aurora plugin;

    public MineAutomineSub(Aurora plugin) {
        super(plugin);
        this.plugin = plugin;
    }

    @Override
    public void execute(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            TextUtils.error(sender, "Look at a block in game to use this");
            return;
        }
        AutoMines autoMines = plugin.getAutoMines();
        Block target = player.getTargetBlockExact(REACH);
        if (args.length < 1 || target == null) {
            TextUtils.usage(sender, getFullUsage() + " <dark_gray>(look at a block)");
            return;
        }
        switch (args[0].toLowerCase()) {
            case "add" -> {
                if (args.length < 2 || !registry.hasBlock(args[1])) {
                    TextUtils.error(sender, "Name a block from blocks.csv, e.g. coal_ore");
                    return;
                }
                autoMines.add(target, args[1].toLowerCase());
                TextUtils.success(sender, "That block is now an automine " + args[1].toLowerCase() + " (" + autoMines.count() + " in all)");
            }
            case "remove" -> {
                if (autoMines.remove(target)) TextUtils.success(sender, "That block is no longer an automine block");
                else TextUtils.error(sender, "That block is not an automine block");
            }
            default -> TextUtils.usage(sender, getFullUsage());
        }
    }

    @Override
    public List<String> tabComplete(Player player, String[] args) {
        if (args.length == 1) return TextUtils.getCompletions(args[0], List.of("add", "remove"));
        if (args.length == 2 && args[0].equalsIgnoreCase("add")) return plugin.getAutoMines().blocks(args[1]);
        return Collections.emptyList();
    }

    @Override
    public String getUsage() {
        return "<add <block>|remove>";
    }

    @Override
    public String getName() {
        return "automine";
    }

    @Override
    public String getDescription() {
        return "Makes the block you look at mine itself while players look at it";
    }
}
