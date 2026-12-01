package org.charky.aurora.features.system.commands;

import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.charky.aurora.common.util.TextUtils;
import org.charky.aurora.core.Aurora;
import org.charky.aurora.features.event.AuroraStorms;

import java.util.List;

/**
 * /aurora storm start|stop: begins an Aurora Storm now, or ends the one on (its Storm
 * bosses come out as it ends), for testing without waiting for the timer
 */
public class StormSub implements AuroraSubCommand {
    private final Aurora plugin;

    public StormSub(Aurora plugin) {
        this.plugin = plugin;
    }

    @Override
    public void execute(CommandSender sender, String[] args) {
        AuroraStorms storms = plugin.getStorms();
        String action = args.length > 0 ? args[0].toLowerCase() : "";
        switch (action) {
            case "start" -> {
                if (storms.active()) {
                    TextUtils.error(sender, "A storm is already on");
                    return;
                }
                storms.begin();
                if (storms.active()) TextUtils.success(sender, "Aurora Storm started");
                else TextUtils.error(sender, "Nobody is online for a storm");
            }
            case "stop" -> {
                if (!storms.active()) {
                    TextUtils.error(sender, "No storm is on");
                    return;
                }
                storms.stop();
                TextUtils.success(sender, "Aurora Storm ended, its Storm bosses are out");
            }
            default -> TextUtils.usage(sender, getFullUsage());
        }
    }

    @Override
    public List<String> tabComplete(Player player, String[] args) {
        return args.length == 1 ? TextUtils.getCompletions(args[0], List.of("start", "stop")) : List.of();
    }

    @Override
    public String getUsage() {
        return "<start|stop>";
    }

    @Override
    public String getName() {
        return "storm";
    }

    @Override
    public String getDescription() {
        return "Start an Aurora Storm now, or end the one on, for testing";
    }
}
