package com.example.utilitymod;

import java.util.List;
import java.util.function.Predicate;

import org.lwjgl.glfw.GLFW;

import com.mojang.blaze3d.platform.InputConstants;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

public class UtilityMod implements ClientModInitializer {

    public static final String MOD_ID = "utilitymod";

    // ---- Module toggles (the GUI flips these) ----
    public static boolean killaura = false;
    public static boolean reach = false;
    public static boolean aimbot = false;
    public static boolean crits = false;
    public static boolean shieldBreaker = false;
    public static boolean autoMace = false;
    public static boolean stunSlam = false;
    public static boolean clutch = false;
    public static boolean displacement = false;

    /**
     * Knockback Displacement angle in degrees, -180 to 180.
     * 180 = enemy is pulled toward you, 90 = knocked to your right,
     * -90 = knocked to your left, 0 = normal knockback.
     */
    public static int displaceAngle = 180;

    // ---- Settings ----
    private static final double NORMAL_RANGE = 3.0;
    private static final double REACH_RANGE = 5.0;   // used when Reach is ON
    private static final double AIM_RANGE = 6.0;     // how far the aimbot looks for targets
    private static final double MACE_MIN_FALL = 1.5; // mace smash needs more than 1.5 blocks of fall

    private static KeyMapping openGuiKey;

    // ---- State ----
    private static double lastX = 0;
    private static double lastY = 0;
    private static double lastZ = 0;
    private static double highestY = 0;
    private static boolean jumpHeldByMod = false;
    private static boolean reachApplied = false;

    // Knockback Displacement: flick one tick, hit the next tick, flick back
    private static LivingEntity pendingTarget = null;
    private static int pendingSlot = -1;
    private static int pendingAngle = 0;
    private static boolean internalAttack = false;

    @Override
    public void onInitializeClient() {
        KeyMapping.Category category = KeyMapping.Category.register(
                Identifier.fromNamespaceAndPath(MOD_ID, "main"));

        openGuiKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.utilitymod.open_gui",
                InputConstants.Type.KEYSYM,
                GLFW.GLFW_KEY_RIGHT_SHIFT,
                category));

        ClientTickEvents.END_CLIENT_TICK.register(UtilityMod::onTick);
        CosmeticLayer.register();

        // Manual hits: cancel the normal hit and run it through Knockback Displacement instead
        AttackEntityCallback.EVENT.register((player, level, hand, entity, hitResult) -> {
            if (displacement && displaceAngle != 0 && !internalAttack && !Clutch.busy()
                    && player instanceof LocalPlayer self
                    && entity instanceof LivingEntity target) {
                beginDisplacement(self, target, -1);
                return InteractionResult.FAIL;
            }
            Cosmetics.onHit(entity);
            return InteractionResult.PASS;
        });
    }

    private static void onTick(Minecraft mc) {
        // Open the GUI
        while (openGuiKey.consumeClick()) {
            if (mc.gui.screen() == null) {
                mc.gui.setScreen(new ModScreen());
            }
        }

        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || mc.gameMode == null) {
            pendingTarget = null;
            return;
        }

        applyReach(player);
        Cosmetics.tick(mc, player);

        // Track falling (used by Crits, Auto Mace, Stunslam and Clutch)
        boolean onGround = player.onGround();
        double y = player.getY();
        if (onGround || player.onClimbable() || player.isInWater()) {
            highestY = y;
        } else if (y > highestY) {
            highestY = y;
        }
        double fallen = highestY - y;
        boolean falling = !onGround && y < lastY;
        double vx = player.getX() - lastX;
        double vy = y - lastY;
        double vz = player.getZ() - lastZ;
        lastX = player.getX();
        lastY = y;
        lastZ = player.getZ();

        // Clutch has priority over everything else while an aimed clutch is running
        if (Clutch.tick(mc, player, clutch, falling, fallen, vx, vy, vz)) {
            return;
        }

        // Knockback Displacement, second half: hit now, then flick back
        if (pendingTarget != null) {
            LivingEntity t = pendingTarget;
            int slot = pendingSlot;
            pendingTarget = null;
            double maxDist = (reach ? REACH_RANGE : NORMAL_RANGE) + 1.5;
            if (t.isAlive() && player.distanceTo(t) <= maxDist) {
                performAttack(mc, player, t, slot);
            }
            player.setYRot(player.getYRot() - pendingAngle);
            return;
        }

        // Do nothing while a menu is open
        if (mc.gui.screen() != null) {
            releaseJump(mc);
            return;
        }

        double range = reach ? REACH_RANGE : NORMAL_RANGE;
        LivingEntity target = null;
        if (killaura || aimbot || autoMace || stunSlam) {
            target = findTarget(mc, player, Math.max(range, AIM_RANGE));
        }

        // Aimbot: aims while you hold left click (or always while Killaura is on)
        if (aimbot && target != null && (killaura || mc.options.keyAttack.isDown())) {
            aimAt(player, target);
        }

        // Crits: auto-jump so Killaura can hit while falling
        boolean wantJump = killaura && crits && target != null && onGround
                && player.distanceTo(target) <= range + 1.0;
        if (wantJump) {
            mc.options.keyJump.setDown(true);
            jumpHeldByMod = true;
        } else {
            releaseJump(mc);
        }

        if (target == null || player.distanceTo(target) > range) {
            return;
        }
        if (player.getAttackStrengthScale(0.5F) < 1.0F) {
            return; // weapon still on cooldown
        }

        // Auto Stunslam: while falling, axe the target's shield, then smash with the mace
        if (stunSlam && fallen >= MACE_MIN_FALL && target.isBlocking()) {
            int axe = findHotbarSlot(player, s -> s.is(ItemTags.AXES));
            int mace = findHotbarSlot(player, s -> s.is(Items.MACE));
            if (axe >= 0 && mace >= 0) {
                performAttack(mc, player, target, axe);
                performAttack(mc, player, target, mace);
                return;
            }
        }

        // Auto Mace: swap to a mace and smash when falling far enough
        if (autoMace && fallen >= MACE_MIN_FALL) {
            int mace = findHotbarSlot(player, s -> s.is(Items.MACE));
            if (mace >= 0) {
                attack(mc, player, target, mace);
                return;
            }
        }

        // Killaura
        if (killaura) {
            boolean critOk = !crits
                    || (falling && !player.isInWater() && !player.onClimbable() && !player.isPassenger());
            if (critOk) {
                int slot = -1;
                // Shield Breaker: use an axe if the target is blocking
                if (shieldBreaker && target.isBlocking()) {
                    slot = findHotbarSlot(player, s -> s.is(ItemTags.AXES));
                }
                attack(mc, player, target, slot);
            }
        }
    }

    // ---------------------------------------------------------------------

    static boolean displacementPending() {
        return pendingTarget != null;
    }

    private static void releaseJump(Minecraft mc) {
        if (jumpHeldByMod) {
            mc.options.keyJump.setDown(false);
            jumpHeldByMod = false;
        }
    }

    private static void applyReach(LocalPlayer player) {
        AttributeInstance range = player.getAttribute(Attributes.ENTITY_INTERACTION_RANGE);
        if (range == null) {
            return;
        }
        if (reach) {
            if (range.getBaseValue() != REACH_RANGE) {
                range.setBaseValue(REACH_RANGE);
            }
            reachApplied = true;
        } else if (reachApplied) {
            range.setBaseValue(NORMAL_RANGE);
            reachApplied = false;
        }
    }

    private static boolean isValidTarget(Entity e, LocalPlayer self) {
        return e instanceof LivingEntity le
                && le != self
                && le.isAlive()
                && !le.isSpectator()
                && (le instanceof Player || le instanceof Enemy);
    }

    private static LivingEntity findTarget(Minecraft mc, LocalPlayer player, double range) {
        List<Entity> nearby = mc.level.getEntities(
                player, player.getBoundingBox().inflate(range), e -> isValidTarget(e, player));
        LivingEntity best = null;
        double bestDist = Double.MAX_VALUE;
        for (Entity e : nearby) {
            double d = player.distanceTo(e);
            if (d <= range && d < bestDist) {
                bestDist = d;
                best = (LivingEntity) e;
            }
        }
        return best;
    }

    static int findHotbarSlot(LocalPlayer player, Predicate<ItemStack> test) {
        Inventory inv = player.getInventory();
        for (int i = 0; i < 9; i++) {
            if (test.test(inv.getItem(i))) {
                return i;
            }
        }
        return -1;
    }

    /** Killaura / Auto Mace attack. Goes through Knockback Displacement when it is on. */
    private static void attack(Minecraft mc, LocalPlayer player, LivingEntity target, int slot) {
        if (displacement && displaceAngle != 0) {
            beginDisplacement(player, target, slot);
        } else {
            performAttack(mc, player, target, slot);
        }
    }

    /** Knockback Displacement, first half: flick the camera now, the hit happens next tick. */
    private static void beginDisplacement(LocalPlayer player, LivingEntity target, int slot) {
        if (pendingTarget != null) {
            return;
        }
        pendingTarget = target;
        pendingSlot = slot;
        pendingAngle = displaceAngle;
        player.setYRot(player.getYRot() + pendingAngle);
    }

    /** The real hit. If slot >= 0, swaps to that hotbar slot for the hit and back. */
    private static void performAttack(Minecraft mc, LocalPlayer player, LivingEntity target, int slot) {
        Inventory inv = player.getInventory();
        int original = inv.getSelectedSlot();
        boolean swap = slot >= 0 && slot != original;
        internalAttack = true;
        try {
            if (swap) {
                inv.setSelectedSlot(slot);
            }
            mc.gameMode.attack(player, target);
            player.swing(InteractionHand.MAIN_HAND);
        } finally {
            if (swap) {
                inv.setSelectedSlot(original);
            }
            internalAttack = false;
        }
    }

    private static void aimAt(LocalPlayer player, LivingEntity target) {
        double dx = target.getX() - player.getX();
        double dy = (target.getY() + target.getBbHeight() * 0.6) - player.getEyeY();
        double dz = target.getZ() - player.getZ();
        double horizontal = Math.sqrt(dx * dx + dz * dz);

        float targetYaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
        float targetPitch = (float) -Math.toDegrees(Math.atan2(dy, horizontal));

        float newYaw = player.getYRot() + Mth.wrapDegrees(targetYaw - player.getYRot()) * 0.6F;
        float newPitch = Mth.clamp(player.getXRot() + (targetPitch - player.getXRot()) * 0.6F, -90.0F, 90.0F);

        player.setYRot(newYaw);
        player.setXRot(newPitch);
    }
}
