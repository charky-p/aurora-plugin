package org.charky.aurora.features.cosmetic;

import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;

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
