package org.charky.aurora.features.gauntlet;

import org.charky.aurora.features.metrics.Metrics;
import com.destroystokyo.paper.entity.ai.VanillaGoal;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.AbstractSkeleton;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Wolf;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;
import org.bukkit.NamespacedKey;
import org.charky.aurora.common.util.TextUtils;
import org.charky.aurora.features.gauntlet.GauntletExtras.Pet;
import org.charky.aurora.features.gauntlet.GauntletRun.Member;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

// Pets (pets.csv): one pet out at a time follows its player through a run. It can't
// be hurt, doesn't fight and isn't there in PvP, duels or the lobby. Every kill in a
// run is a point of experience (Pet Trainer adds a chance of another), and a level
// takes pet_xp_per_level times the level reached, up to pet_max_level. Its bonus
// (base at level 1, per_level more a level) is a run stat through
// GauntletManager.extra (shards, damage, crit) or acts here: petregen heals every 5
// seconds, clearheal heals when a floor is cleared, rerollchance may give a free
// reroll at each boon pick. Some are sold for Shards, the rest drop from a boss
final class GauntletPets {
    private static final NamespacedKey PET_KEY = new NamespacedKey("aurora", "gauntlet_pet");
    private static final long FOLLOW_TICKS = 2;
    private static final int REGEN_EVERY = 50;

    private final Plugin plugin;
    private final GauntletManager manager;
    private final GauntletRuns runs;
    // Each player's pet out in a run
    private final Map<UUID, UUID> out = new HashMap<>();
    // Skeletons that no longer run from a wolf pet
    private final Set<UUID> calmed = new HashSet<>();
    private BukkitTask task;
    private int ticks;

    GauntletPets(Plugin plugin, GauntletManager manager, GauntletRuns runs) {
        this.plugin = plugin;
        this.manager = manager;
        this.runs = runs;
        manager.addBonusSource(this::bonus);
    }

    void start() {
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::follow, FOLLOW_TICKS, FOLLOW_TICKS);
    }

    void shutdown() {
        if (task != null) task.cancel();
        for (UUID id : out.values()) {
            Entity pet = Bukkit.getEntity(id);
            if (pet != null) pet.remove();
        }
        out.clear();
    }

    private GauntletData data() {
        return manager.data();
    }

    Pet active(Player player) {
        String id = manager.profile(player).activePet();
        return id == null ? null : data().extras().pets().get(id);
    }

    int level(GauntletProfile profile, String petId) {
        int xp = profile.pets.getOrDefault(petId, 0);
        int max = (int) data().setting("pet_max_level", 25);
        int perLevel = Math.max(1, (int) data().setting("pet_xp_per_level", 20));
        int level = 1;
        while (level < max && xp >= perLevel * level) {
            xp -= perLevel * level;
            level++;
        }
        return level;
    }

    // Experience into the current level and what the next one needs, 0/0 at the top
    int[] progress(GauntletProfile profile, String petId) {
        int xp = profile.pets.getOrDefault(petId, 0);
        int max = (int) data().setting("pet_max_level", 25);
        int perLevel = Math.max(1, (int) data().setting("pet_xp_per_level", 20));
        int level = 1;
        while (level < max && xp >= perLevel * level) {
            xp -= perLevel * level;
            level++;
        }
        return level >= max ? new int[]{0, 0} : new int[]{xp, perLevel * level};
    }

    // Only runs ask (and banking a run, just after the player has left it)
    private double bonus(Player player, String stat) {
        Pet pet = active(player);
        if (pet == null || !pet.stat().equals(stat)) return 0;
        return pet.bonus(level(manager.profile(player), pet.id()));
    }

    private double own(Player player, String stat) {
        Pet pet = active(player);
        if (pet == null || !pet.stat().equals(stat)) return 0;
        return pet.bonus(level(manager.profile(player), pet.id()));
    }

    // ---- In a run ----

    void spawn(Player player) {
        despawn(player);
        Pet pet = active(player);
        if (pet == null) return;
        EntityType type;
        try {
            type = EntityType.valueOf(pet.entity().toUpperCase());
        } catch (IllegalArgumentException e) {
            return;
        }
        Location at = behind(player);
        Entity entity = player.getWorld().spawnEntity(at, type);
        entity.setPersistent(false);
        entity.setInvulnerable(true);
        entity.setSilent(true);
        entity.setGravity(false);
        entity.getPersistentDataContainer().set(PET_KEY, PersistentDataType.STRING, player.getUniqueId().toString());
        entity.customName(TextUtils.parse("<white>" + player.getName() + "'s " + pet.name() + " <gray>Lv "
                + level(manager.profile(player), pet.id())));
        entity.setCustomNameVisible(true);
        if (entity instanceof LivingEntity living) {
            living.setCollidable(false);
            living.setRemoveWhenFarAway(false);
        }
        if (entity instanceof Mob mob) mob.setAI(false);
        out.put(player.getUniqueId(), entity.getUniqueId());
    }

    void despawn(Player player) {
        UUID id = out.remove(player.getUniqueId());
        Entity pet = id == null ? null : Bukkit.getEntity(id);
        if (pet != null) pet.remove();
    }

    // A pet of ours, never a run's mob
    static boolean isPet(Entity entity) {
        return entity.getPersistentDataContainer().has(PET_KEY, PersistentDataType.STRING);
    }

    private static Location behind(Player player) {
        Vector back = player.getLocation().getDirection().setY(0);
        if (back.lengthSquared() == 0) back = new Vector(1, 0, 0);
        Location at = player.getLocation().subtract(back.normalize().multiply(1.5)).add(0, 0.2, 0);
        at.setYaw(player.getLocation().getYaw());
        at.setPitch(0);
        return at;
    }

    // Every few ticks: pets keep up with their players, the Allay heals now and then,
    // and skeletons near a wolf pet stop running from it
    private void follow() {
        ticks++;
        for (Map.Entry<UUID, UUID> entry : new HashMap<>(out).entrySet()) {
            Player player = Bukkit.getPlayer(entry.getKey());
            Entity pet = Bukkit.getEntity(entry.getValue());
            if (player == null || pet == null || !runs.inRun(player)) {
                if (pet != null) pet.remove();
                out.remove(entry.getKey());
                continue;
            }
            if (!pet.getWorld().equals(player.getWorld()) || pet.getLocation().distanceSquared(player.getLocation()) > 4) {
                pet.teleport(behind(player));
            }
            Member member = runs.memberOf(player);
            if (ticks % REGEN_EVERY == 0 && member != null && !member.down) {
                double heal = own(player, "petregen");
                if (heal > 0) GauntletPlayers.heal(player, heal);
            }
            if (pet instanceof Wolf && ticks % 5 == 0) calmSkeletons(player, pet);
        }
    }

    private void calmSkeletons(Player player, Entity wolf) {
        GauntletRun run = runs.runOf(player);
        if (run == null) return;
        for (Entity near : wolf.getNearbyEntities(24, 12, 24)) {
            if (near instanceof AbstractSkeleton skeleton && run.mobs.contains(skeleton.getUniqueId()) && calmed.add(skeleton.getUniqueId())) {
                Bukkit.getMobGoals().removeGoal(skeleton, VanillaGoal.AVOID_ENTITY);
            }
        }
        if (calmed.size() > 2000) calmed.clear();
    }

    // A kill: experience for the pet out, kept with the profile
    void onKill(Player killer) {
        Pet pet = active(killer);
        if (pet == null) return;
        GauntletProfile profile = manager.profile(killer);
        int before = level(profile, pet.id());
        int xp = 1;
        double trainer = manager.extra(killer, "petxp");
        if (trainer > 0 && ThreadLocalRandom.current().nextDouble(100) < trainer) xp++;
        int total = profile.pets.getOrDefault(pet.id(), 0) + xp;
        profile.pets.put(pet.id(), total);
        int after = level(profile, pet.id());
        if (after > before) {
            Metrics.event(killer, "gauntlet_pet_level", "gauntlet", Metrics.kv("pet", pet.id(), "level", after));
            killer.playSound(killer.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.5f, 1.8f);
            TextUtils.send(killer, "<green>Your " + pet.name() + " reached level <white>" + after);
            UUID id = out.get(killer.getUniqueId());
            Entity entity = id == null ? null : Bukkit.getEntity(id);
            if (entity != null) {
                entity.customName(TextUtils.parse("<white>" + killer.getName() + "'s " + pet.name() + " <gray>Lv " + after));
                entity.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, entity.getLocation().add(0, 0.5, 0), 10, 0.3, 0.3, 0.3, 0);
            }
        }
    }

    // The run is over for the player: the pet goes, its experience is saved
    void endRun(Player player) {
        despawn(player);
        Pet pet = active(player);
        if (pet == null) return;
        GauntletProfile profile = manager.profile(player);
        manager.saveOwned(player.getUniqueId(), GauntletProfile.PET, pet.id(), profile.pets.getOrDefault(pet.id(), 0));
    }

    // The Axolotl heals its player when a floor is cleared
    void floorCleared(GauntletRun run) {
        for (Player player : run.standing()) {
            double heal = own(player, "clearheal");
            if (heal > 0) GauntletPlayers.heal(player, heal);
        }
    }

    // The Bee may give a free reroll at a boon pick
    void boonOffered(Player player, Member member) {
        double chance = own(player, "rerollchance");
        if (chance <= 0 || ThreadLocalRandom.current().nextDouble(100) >= chance) return;
        member.rerolls++;
        TextUtils.send(player, "<yellow>Your Bee found a free reroll");
    }

    // A boss beaten: each pet it can drop, at its chance, for each player who lacks it
    void bossKilled(GauntletRun run, String bossId) {
        for (Pet pet : data().extras().pets().values()) {
            if (!pet.boss().equals(bossId)) continue;
            for (Player player : run.online()) {
                if (manager.profile(player).pets.containsKey(pet.id())) continue;
                if (ThreadLocalRandom.current().nextDouble(100) >= pet.chance()) continue;
                manager.saveOwned(player.getUniqueId(), GauntletProfile.PET, pet.id(), 0);
                Metrics.event(player, "gauntlet_pet_found", "gauntlet", Metrics.kv("pet", pet.id(), "floor", run.floor));
                player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.8f, 1.4f);
                TextUtils.send(player, "<gold><b>PET FOUND</b> <yellow>" + pet.name() + " <gray>" + pet.description()
                        + " <dark_gray>(take it out in Pets)");
                manager.announce("<gold>★ <white>" + player.getName() + " <gray>found the <yellow>" + pet.name() + "</yellow> pet");
            }
        }
    }

    // ---- The Pets menu ----

    // Buys a pet sold for Shards. Null if it worked, otherwise why not
    String buy(Player player, String petId) {
        Pet pet = data().extras().pets().get(petId);
        if (pet == null) return "There is no such pet";
        GauntletProfile profile = manager.profile(player);
        if (profile.pets.containsKey(petId)) return "You have it already";
        if (pet.shards() <= 0) return "It can't be bought, a boss drops it";
        String unpaid = profile.pay(pet.shards(), 0);
        if (unpaid != null) return unpaid;
        manager.saveOwned(player.getUniqueId(), GauntletProfile.PET, petId, 0);
        manager.save(player.getUniqueId());
        Metrics.event(player, "gauntlet_pet_buy", "gauntlet", Metrics.kv("pet", petId, "price", pet.shards()));
        if (profile.activePet() == null) choose(player, petId);
        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.6f, 1.4f);
        TextUtils.send(player, "<green>The " + pet.name() + " is yours");
        return null;
    }

    // Takes a pet out, or puts it away when it is the one out. Null if it worked
    String choose(Player player, String petId) {
        if (runs.inRun(player)) return "Pets can't be changed during a run";
        GauntletProfile profile = manager.profile(player);
        if (!profile.pets.containsKey(petId)) return "You don't have that pet";
        String current = profile.activePet();
        UUID uuid = player.getUniqueId();
        if (current != null) manager.removeOwned(uuid, GauntletProfile.EQUIPPED, GauntletProfile.PET + ":" + current);
        if (!petId.equals(current)) manager.saveOwned(uuid, GauntletProfile.EQUIPPED, GauntletProfile.PET + ":" + petId, 1);
        return null;
    }
}
