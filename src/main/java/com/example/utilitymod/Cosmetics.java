package com.example.utilitymod;

import java.util.concurrent.ThreadLocalRandom;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.entity.Entity;

/**
 * Client-side cosmetics: particle trail and hit effects, plus the settings for the hat and wings
 * models (drawn by CosmeticLayer) and the GUI accent color. Only you can see these.
 */
public final class Cosmetics {

    private Cosmetics() { }

    // ---- Names shown in the GUI ----
    public static final String[] TRAIL_NAMES = { "Flame", "Soul Fire", "Hearts", "End Rod", "Notes", "Enchant", "Custom Color" };
    public static final String[] HIT_NAMES = { "Crit", "Hearts", "Flames", "Totem", "Custom Color" };
    public static final String[] HAT_NAMES = { "Halo", "Crown", "Orbit" };
    public static final String[] WING_NAMES = { "Angel", "Bat" };

    public static final String[] PRESET_NAMES = {
            "Orange", "Red", "Pink", "Purple", "Blue", "Cyan", "Green", "Yellow", "White"
    };
    public static final int[] PRESET_RGB = {
            0xFF7A00, 0xE5383B, 0xFF5FA2, 0x9B5DE5, 0x3A86FF, 0x00C2D1, 0x3DDC84, 0xFFD60A, 0xF2F2F4
    };

    // ---- Settings (the cosmetics GUI changes these) ----
    public static boolean trailOn = false;
    public static int trailType = 0;

    public static boolean hitOn = false;
    public static int hitType = 0;
    public static int hitAmount = 10;

    public static boolean hatOn = false;
    public static int hatStyle = 0;

    public static boolean wingsOn = false;
    public static int wingStyle = 0;

    /** Glow for the hat and wings models. */
    public static boolean glowOn = false;
    public static int glowStrength = 60;

    /** Color used by "Custom Color" particles and for tinting the hat and wings (0xRRGGBB). */
    public static int effectRgb = 0xFF7A00;

    /** GUI accent color (0xRRGGBB). */
    public static int accentRgb = 0xFF7A00;

    private static int tickCount = 0;
    private static double trailX = 0;
    private static double trailZ = 0;

    // ---------------------------------------------------------------------
    // GUI colors

    public static int accent() {
        return 0xFF000000 | accentRgb;
    }

    public static int accentLight() {
        return mix(accentRgb, 0xFFFFFF, 0.25F);
    }

    public static int accentDark() {
        return mix(accentRgb, 0x000000, 0.35F);
    }

    /** Text color that stays readable on top of the accent color. */
    public static int onAccent() {
        int r = (accentRgb >> 16) & 255;
        int g = (accentRgb >> 8) & 255;
        int b = accentRgb & 255;
        double luminance = 0.299 * r + 0.587 * g + 0.114 * b;
        return luminance > 150 ? 0xFF1A1A1C : 0xFFFFFFFF;
    }

    private static int mix(int from, int to, float t) {
        int r = Math.round(((from >> 16) & 255) * (1 - t) + ((to >> 16) & 255) * t);
        int g = Math.round(((from >> 8) & 255) * (1 - t) + ((to >> 8) & 255) * t);
        int b = Math.round((from & 255) * (1 - t) + (to & 255) * t);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    public static String presetName(int rgb) {
        for (int i = 0; i < PRESET_RGB.length; i++) {
            if (PRESET_RGB[i] == (rgb & 0xFFFFFF)) {
                return PRESET_NAMES[i];
            }
        }
        return "Custom";
    }

    public static int nextPreset(int rgb) {
        for (int i = 0; i < PRESET_RGB.length; i++) {
            if (PRESET_RGB[i] == (rgb & 0xFFFFFF)) {
                return PRESET_RGB[(i + 1) % PRESET_RGB.length];
            }
        }
        return PRESET_RGB[0];
    }

    // ---------------------------------------------------------------------
    // Particles

    private static ParticleOptions dust(float scale) {
        return new DustParticleOptions(effectRgb & 0xFFFFFF, scale);
    }

    /** Called every client tick while in a world. */
    public static void tick(Minecraft mc, LocalPlayer player) {
        if (mc.level == null) {
            return;
        }
        tickCount++;
        if (trailOn) {
            trail(mc, player);
        }
    }

    private static void trail(Minecraft mc, LocalPlayer player) {
        double dx = player.getX() - trailX;
        double dz = player.getZ() - trailZ;
        trailX = player.getX();
        trailZ = player.getZ();
        boolean moving = dx * dx + dz * dz > 0.0004 || !player.onGround();
        if (!moving) {
            return;
        }

        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        ParticleOptions options;
        switch (trailType) {
            case 0: options = ParticleTypes.FLAME; break;
            case 1: options = ParticleTypes.SOUL_FIRE_FLAME; break;
            case 2: options = ParticleTypes.HEART; break;
            case 3: options = ParticleTypes.END_ROD; break;
            case 4: options = ParticleTypes.NOTE; break;
            case 5: options = ParticleTypes.ENCHANT; break;
            default: options = dust(1.0F); break;
        }
        for (int i = 0; i < 2; i++) {
            double xd = trailType == 4 ? rnd.nextDouble() : 0.0; // notes use this as their color
            mc.level.addParticle(options,
                    player.getX() + (rnd.nextDouble() - 0.5) * 0.3,
                    player.getY() + 0.1 + rnd.nextDouble() * 0.2,
                    player.getZ() + (rnd.nextDouble() - 0.5) * 0.3,
                    xd, 0.01, 0.0);
        }
    }

    /** Called when you hit something. */
    public static void onHit(Entity target) {
        if (!hitOn) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }
        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        ParticleOptions options;
        switch (hitType) {
            case 0: options = ParticleTypes.CRIT; break;
            case 1: options = ParticleTypes.HEART; break;
            case 2: options = ParticleTypes.FLAME; break;
            case 3: options = ParticleTypes.TOTEM_OF_UNDYING; break;
            default: options = dust(1.0F); break;
        }
        double cx = target.getX();
        double cy = target.getY() + target.getBbHeight() * 0.5;
        double cz = target.getZ();
        for (int i = 0; i < hitAmount; i++) {
            mc.level.addParticle(options,
                    cx + (rnd.nextDouble() - 0.5) * 0.5,
                    cy + (rnd.nextDouble() - 0.5) * 0.5,
                    cz + (rnd.nextDouble() - 0.5) * 0.5,
                    (rnd.nextDouble() - 0.5) * 0.8,
                    rnd.nextDouble() * 0.5,
                    (rnd.nextDouble() - 0.5) * 0.8);
        }
    }
}
