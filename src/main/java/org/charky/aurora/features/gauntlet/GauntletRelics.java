package org.charky.aurora.features.gauntlet;

import org.charky.aurora.features.metrics.Metrics;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;
import org.charky.aurora.common.util.TextUtils;
import org.charky.aurora.features.gauntlet.GauntletExtras.Relic;
import org.charky.aurora.features.gauntlet.GauntletRun.Member;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

// Boss relics (relics.csv): a boss drops its relic the first time a player beats it;
// a relic they have already found turns into a Core instead, relic_drop_chance percent
// of the time. Equipped in the Relics menu (relic_slots, one more from prestige
// relic_slots_prestige), a relic works in runs only: most add to a run stat through
// GauntletManager.extra, the rest act here (orb, refund, knock, lastbreath)
final class GauntletRelics implements Listener {
    // A Rot King's Crown heal, in health points
    private static final double ORB_HEAL = 2;
    // Ironhorn's Horn: 1 hit in this many stuns
    private static final int STUN_ONE_IN = 7;

    private final GauntletManager manager;
    private final GauntletRuns runs;

    GauntletRelics(GauntletManager manager, GauntletRuns runs) {
        this.manager = manager;
        this.runs = runs;
        manager.addBonusSource(this::bonus);
    }

    private GauntletData data() {
        return manager.data();
    }

    // What the equipped relics add to a stat. Only runs ask (and banking a run, just
    // after the player has left it), so it is not checked here
    private double bonus(Player player, String stat) {
        double total = 0;
        for (Relic relic : equipped(player)) if (relic.stat().equals(stat)) total += relic.amount();
        return total;
    }

    List<Relic> equipped(Player player) {
        List<Relic> relics = new ArrayList<>();
        for (String id : manager.profile(player).equippedRelics()) {
            Relic relic = data().extras().relics().get(id);
            if (relic != null) relics.add(relic);
        }
        return relics;
    }

    private double amount(Player player, String stat) {
        double total = 0;
        for (Relic relic : equipped(player)) if (relic.stat().equals(stat)) total += relic.amount();
        return total;
    }

    int slots(Player player) {
        int slots = (int) data().setting("relic_slots", 1);
        int prestige = manager.profile(player).stat(GauntletPrestige.STAT);
        if (prestige >= (int) data().setting("relic_slots_prestige", 3)) slots++;
        return slots;
    }

    // A boss beaten: its relic for each player of the run who has not found it
    void bossKilled(GauntletRun run, String bossId) {
        for (Relic relic : data().extras().relics().values()) {
            if (!relic.boss().equals(bossId)) continue;
            for (Player player : run.online()) {
                GauntletProfile profile = manager.profile(player);
                if (!profile.relics.contains(relic.id())) {
                    manager.saveOwned(player.getUniqueId(), GauntletProfile.RELIC, relic.id(), 1);
                    Metrics.event(player, "gauntlet_relic_found", "gauntlet", Metrics.kv("relic", relic.id(), "floor", run.floor));
                    player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.8f, 1.0f);
                    TextUtils.send(player, "<gold><b>RELIC FOUND</b> <yellow>" + relic.name() + " <gray>" + relic.description()
                            + " <dark_gray>(equip it in Relics)");
                } else if (ThreadLocalRandom.current().nextDouble(100) < data().setting("relic_drop_chance", 5)) {
                    run.members.get(player.getUniqueId()).cores++;
                    TextUtils.send(player, "<light_purple>The " + relic.name() + " echoes: <white>+1 Core");
                }
            }
        }
    }

    // Equips or takes off a relic. Null if it worked, otherwise why not
    String toggle(Player player, String relicId) {
        if (runs.inRun(player)) return "Relics can't be changed during a run";
        GauntletProfile profile = manager.profile(player);
        if (!profile.relics.contains(relicId)) return "You have not found that relic yet";
        String key = GauntletProfile.RELIC + ":" + relicId;
        if (profile.equipped.contains(key)) {
            manager.removeOwned(player.getUniqueId(), GauntletProfile.EQUIPPED, key);
            return null;
        }
        if (profile.equippedRelics().size() >= slots(player)) return "Take a relic off first (" + slots(player) + " slot"
                + (slots(player) == 1 ? "" : "s") + ")";
        manager.saveOwned(player.getUniqueId(), GauntletProfile.EQUIPPED, key, 1);
        player.playSound(player.getLocation(), Sound.ITEM_ARMOR_EQUIP_GOLD, 0.8f, 1.2f);
        return null;
    }

    // ---- What the relics do in a run ----

    // Rot King's Crown: a heart back on some kills
    void onKill(Player killer) {
        double chance = amount(killer, "orb");
        if (chance <= 0 || ThreadLocalRandom.current().nextDouble(100) >= chance) return;
        GauntletPlayers.heal(killer, ORB_HEAL);
        killer.getWorld().spawnParticle(Particle.HEART, killer.getLocation().add(0, 2, 0), 3, 0.3, 0.2, 0.3, 0);
    }

    // Ironhorn's Horn: melee hits knock harder, and now and then stun
    void afterMelee(Player attacker, LivingEntity victim) {
        double knock = amount(attacker, "knock");
        if (knock <= 0) return;
        Vector away = victim.getLocation().toVector().subtract(attacker.getLocation().toVector()).setY(0);
        if (away.lengthSquared() > 0) victim.setVelocity(victim.getVelocity().add(away.normalize().multiply(0.4 * knock / 30).setY(0.1)));
        if (ThreadLocalRandom.current().nextInt(STUN_ONE_IN) == 0) {
            victim.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 20, 9, true, false));
            victim.getWorld().spawnParticle(Particle.CRIT, victim.getLocation().add(0, victim.getHeight(), 0), 8, 0.3, 0.2, 0.3, 0);
        }
    }

    // Deep One's Heart: once a floor a killing blow leaves 1 heart. True if it saved them
    boolean lastBreath(Player player, GauntletRun run, Member member) {
        if (amount(player, "lastbreath") <= 0 || member.lastBreathFloor == run.floor) return false;
        member.lastBreathFloor = run.floor;
        player.setHealth(Math.min(2, GauntletPlayers.maxHealth(player)));
        player.playSound(player.getLocation(), Sound.ENTITY_ELDER_GUARDIAN_CURSE, 0.5f, 1.6f);
        player.getWorld().spawnParticle(Particle.NAUTILUS, player.getLocation().add(0, 1, 0), 40, 0.5, 0.8, 0.5, 0.5);
        TextUtils.send(player, "<dark_aqua><b>DEEP ONE'S HEART</b> <gray>You hold on with a heart");
        return true;
    }

    // Bone Tyrant's Quiver: a bow or crossbow hit on a run's mob may give the arrow back
    @EventHandler
    public void onArrowHit(ProjectileHitEvent event) {
        if (!(event.getEntity() instanceof AbstractArrow arrow) || !(arrow.getShooter() instanceof Player player)) return;
        if (!(event.getHitEntity() instanceof LivingEntity hit)) return;
        GauntletRun run = runs.runOf(player);
        if (run == null || !run.mobs.contains(hit.getUniqueId())) return;
        double chance = amount(player, "refund");
        if (chance <= 0 || ThreadLocalRandom.current().nextDouble(100) >= chance) return;
        ItemStack back = new ItemStack(Material.ARROW);
        GauntletGear.markRunItem(back);
        player.getInventory().addItem(back);
    }
}
