package org.charky.aurora.features.cosmetic;

import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.inventory.ItemStack;

// What each kill effect looks and sounds like, played where the mob fell. All of
// it is for show, the lightning is the effect only and hurts nothing
final class KillEffects {
    private KillEffects() {
    }

    static void play(String effect, Location at) {
        World world = at.getWorld();
        if (world == null) return;
        Location centre = at.clone().add(0, 1, 0);

        switch (effect) {
            case "flames" -> {
                world.spawnParticle(Particle.FLAME, centre, 40, 0.3, 0.5, 0.3, 0.05);
                world.playSound(centre, Sound.ENTITY_BLAZE_SHOOT, 0.5f, 1.2f);
            }
            case "hearts" -> {
                world.spawnParticle(Particle.HEART, centre, 10, 0.4, 0.5, 0.4, 0);
                world.playSound(centre, Sound.ENTITY_CHICKEN_EGG, 0.6f, 1.6f);
            }
            case "soul" -> {
                world.spawnParticle(Particle.SOUL, centre, 25, 0.3, 0.6, 0.3, 0.04);
                world.playSound(centre, Sound.PARTICLE_SOUL_ESCAPE, 1f, 1f);
            }
            case "firework" -> {
                world.spawnParticle(Particle.FIREWORK, centre, 60, 0.2, 0.2, 0.2, 0.15);
                world.playSound(centre, Sound.ENTITY_FIREWORK_ROCKET_BLAST, 0.6f, 1f);
            }
            case "explosion" -> {
                world.spawnParticle(Particle.EXPLOSION, centre, 3, 0.3, 0.3, 0.3, 0);
                world.playSound(centre, Sound.ENTITY_GENERIC_EXPLODE, 0.4f, 1.3f);
            }
            case "lightning" -> world.strikeLightningEffect(at);
            case "confetti" -> {
                for (Color colour : new Color[]{Color.RED, Color.YELLOW, Color.LIME, Color.AQUA, Color.FUCHSIA}) {
                    world.spawnParticle(Particle.DUST, centre, 10, 0.4, 0.5, 0.4, 0, new Particle.DustOptions(colour, 1.2f));
                }
                world.playSound(centre, Sound.ENTITY_FIREWORK_ROCKET_TWINKLE, 0.6f, 1.4f);
            }
            case "ink" -> {
                world.spawnParticle(Particle.SQUID_INK, centre, 30, 0.3, 0.4, 0.3, 0.05);
                world.playSound(centre, Sound.ENTITY_SQUID_SQUIRT, 0.7f, 1f);
            }
            case "frost" -> {
                world.spawnParticle(Particle.SNOWFLAKE, centre, 30, 0.4, 0.5, 0.4, 0.05);
                world.spawnParticle(Particle.BLOCK, centre, 25, 0.3, 0.4, 0.3, Material.BLUE_ICE.createBlockData());
                world.playSound(centre, Sound.BLOCK_GLASS_BREAK, 0.7f, 1.4f);
            }
            case "blaze" -> {
                world.spawnParticle(Particle.FLAME, centre, 30, 0.3, 0.5, 0.3, 0.08);
                world.spawnParticle(Particle.LAVA, centre, 6, 0.3, 0.3, 0.3, 0);
                world.playSound(centre, Sound.ITEM_FIRECHARGE_USE, 0.6f, 1f);
            }
            case "tremor" -> {
                world.spawnParticle(Particle.BLOCK, at, 40, 0.8, 0.1, 0.8, Material.COARSE_DIRT.createBlockData());
                world.spawnParticle(Particle.POOF, at, 10, 0.6, 0.1, 0.6, 0.02);
                world.playSound(centre, Sound.ENTITY_IRON_GOLEM_DAMAGE, 0.6f, 0.5f);
            }
            case "gust" -> {
                world.spawnParticle(Particle.GUST, centre, 2, 0.2, 0.2, 0.2, 0);
                world.playSound(centre, Sound.ENTITY_BREEZE_WIND_BURST, 0.6f, 1.2f);
            }
            case "cataclysm" -> {
                world.strikeLightningEffect(at);
                world.spawnParticle(Particle.FLAME, centre, 30, 0.4, 0.6, 0.4, 0.06);
                world.spawnParticle(Particle.SNOWFLAKE, centre, 30, 0.4, 0.6, 0.4, 0.06);
                world.spawnParticle(Particle.GUST, centre, 1, 0, 0, 0, 0);
            }
            case "bone_rain" -> {
                world.spawnParticle(Particle.ITEM, centre.clone().add(0, 1.5, 0), 25, 0.5, 0.3, 0.5, 0.05, new ItemStack(Material.BONE));
                world.playSound(centre, Sound.ENTITY_SKELETON_DEATH, 0.5f, 1.2f);
            }
            case "shard_burst" -> {
                world.spawnParticle(Particle.ITEM, centre, 30, 0.2, 0.3, 0.2, 0.15, new ItemStack(Material.AMETHYST_SHARD));
                world.playSound(centre, Sound.BLOCK_AMETHYST_CLUSTER_BREAK, 0.8f, 1.2f);
            }
            case "warhorn" -> {
                world.spawnParticle(Particle.SONIC_BOOM, centre, 1, 0, 0, 0, 0);
                world.playSound(centre, Sound.EVENT_RAID_HORN, 0.4f, 1.4f);
            }
            case "blackhole" -> {
                world.spawnParticle(Particle.REVERSE_PORTAL, centre, 60, 0.8, 0.8, 0.8, 0.02);
                world.spawnParticle(Particle.SQUID_INK, centre, 10, 0.1, 0.1, 0.1, 0.01);
                world.playSound(centre, Sound.ENTITY_ENDERMAN_TELEPORT, 0.6f, 0.5f);
            }
            case "starburst" -> {
                world.spawnParticle(Particle.FIREWORK, centre, 40, 0.1, 0.1, 0.1, 0.2);
                world.spawnParticle(Particle.END_ROD, centre, 15, 0.1, 0.1, 0.1, 0.15);
                world.playSound(centre, Sound.ENTITY_FIREWORK_ROCKET_TWINKLE, 0.6f, 1.6f);
            }
            case "supernova" -> {
                world.spawnParticle(Particle.FLASH, centre, 1, 0, 0, 0, 0, Color.WHITE);
                world.spawnParticle(Particle.FLAME, centre, 60, 0.1, 0.1, 0.1, 0.25);
                world.spawnParticle(Particle.EXPLOSION, centre, 2, 0.3, 0.3, 0.3, 0);
                world.playSound(centre, Sound.ENTITY_GENERIC_EXPLODE, 0.5f, 1.6f);
            }
            case "big_bang" -> {
                world.spawnParticle(Particle.FLASH, centre, 1, 0, 0, 0, 0, Color.WHITE);
                world.spawnParticle(Particle.EXPLOSION_EMITTER, centre, 1, 0, 0, 0, 0);
                world.spawnParticle(Particle.END_ROD, centre, 50, 0.1, 0.1, 0.1, 0.3);
                world.spawnParticle(Particle.FIREWORK, centre, 50, 0.1, 0.1, 0.1, 0.3);
                world.playSound(centre, Sound.ENTITY_GENERIC_EXPLODE, 0.6f, 0.6f);
                world.playSound(centre, Sound.BLOCK_BEACON_POWER_SELECT, 0.6f, 2f);
            }
            case "feathers" -> {
                world.spawnParticle(Particle.ITEM, centre, 20, 0.3, 0.4, 0.3, 0.05, new ItemStack(Material.FEATHER));
                world.playSound(centre, Sound.ENTITY_CHICKEN_HURT, 0.6f, 1.4f);
            }
            case "pop" -> {
                world.spawnParticle(Particle.BUBBLE_POP, centre, 30, 0.4, 0.5, 0.4, 0.05);
                world.playSound(centre, Sound.ENTITY_PUFFER_FISH_BLOW_UP, 0.7f, 1.4f);
            }
            case "party" -> {
                world.spawnParticle(Particle.NOTE, centre, 12, 0.6, 0.5, 0.6, 1);
                world.spawnParticle(Particle.FIREWORK, centre, 20, 0.2, 0.3, 0.2, 0.1);
                world.playSound(centre, Sound.BLOCK_NOTE_BLOCK_BELL, 0.8f, 1.6f);
            }
            case "celestial" -> {
                world.spawnParticle(Particle.END_ROD, centre, 30, 0.2, 0.6, 0.2, 0.08);
                world.spawnParticle(Particle.ELECTRIC_SPARK, centre, 20, 0.4, 0.6, 0.4, 0.05);
                world.playSound(centre, Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1f, 1.2f);
                world.playSound(centre, Sound.BLOCK_BEACON_ACTIVATE, 0.4f, 2f);
            }
            default -> { }
        }
    }
}
