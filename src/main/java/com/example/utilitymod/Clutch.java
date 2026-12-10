package com.example.utilitymod;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * All the Clutch variations.
 *
 * "Placement" clutches (Block, Ladder, Block + Ladder, Cobweb) happen instantly in one tick.
 * "Aimed" clutches (Water, Wind Charge, Pearl) need the server to see where you are looking,
 * so they flick your view for one tick, use the item on the next tick, then restore everything.
 */
public final class Clutch {

    private Clutch() { }

    public static final String[] MODE_NAMES = {
            "Auto", "Water", "Block", "Ladder", "Block + Ladder", "Pearl", "Wind Charge", "Cobweb"
    };
    public static final int AUTO = 0, WATER = 1, BLOCK = 2, LADDER = 3,
            BLOCK_LADDER = 4, PEARL = 5, WIND = 6, COBWEB = 7;

    /** Selected mode (the GUI changes this). */
    public static int mode = AUTO;

    // ---- Settings ----
    private static final double NO_GROUND = -2.0;      // nothing solid within 12 blocks below
    private static final double FLUID = -1.0;          // water or lava below: nothing to do
    private static final double START_DIST = 6.0;      // start preparing water / wind charge
    private static final double WATER_USE_DIST = 2.8;  // bucket raycast reaches 4.5 from your eyes
    private static final double WIND_USE_DIST = 4.5;
    private static final double COBWEB_DIST = 3.5;
    private static final int MAX_PLACEMENTS = 8;

    private static final Direction[] HORIZONTALS = {
            Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST
    };
    private static final Direction[] ALL_SIDES = {
            Direction.DOWN, Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST, Direction.UP
    };

    // ---- State ----
    // stage: 0 idle, 1 aimed item waiting to be used, 2 water waiting to land, 3 restoring
    private static int stage = 0;
    private static int ticks = 0;
    private static int activeMode = 0;
    private static int savedSlot = 0;
    private static float savedPitch = 0;
    private static float savedYaw = 0;
    private static float aimYaw = 0;
    private static float aimPitch = 0;
    private static int cooldown = 0;
    private static int pearlRetry = 0;
    private static int placements = 0;
    private static BlockPos groundPos = null;

    private record Click(BlockPos pos, Direction face) { }

    public static boolean busy() {
        return stage != 0;
    }

    /** Called every tick. Returns true while an aimed clutch is running (rest of the mod pauses). */
    public static boolean tick(Minecraft mc, LocalPlayer player, boolean enabled, boolean falling,
                               double fallen, double vx, double vy, double vz) {
        if (cooldown > 0) {
            cooldown--;
        }
        if (pearlRetry > 0) {
            pearlRetry--;
        }
        if (player.onGround()) {
            placements = 0;
        }

        if (stage != 0) {
            runStage(mc, player);
            return true;
        }

        if (!enabled || !falling || cooldown > 0 || mc.gui.screen() != null
                || UtilityMod.displacementPending()
                || player.isCreative() || player.isSpectator()
                || player.isFallFlying() || player.isInWater() || player.onClimbable()) {
            return false;
        }

        double dist = scanDown(mc, player);
        if (dist == FLUID) {
            return false;
        }
        boolean noGround = dist == NO_GROUND;
        // Only act if the fall would actually hurt
        if (!noGround && fallen + dist < 3.5) {
            return false;
        }

        for (int m : candidates(noGround)) {
            if (attempt(m, mc, player, dist, fallen, vx, vy, vz)) {
                break;
            }
        }
        return stage != 0;
    }

    private static int[] candidates(boolean noGround) {
        if (mode != AUTO) {
            return new int[] { mode };
        }
        if (noGround) {
            return new int[] { BLOCK, LADDER, BLOCK_LADDER, PEARL };
        }
        return new int[] { WATER, COBWEB, WIND, LADDER, BLOCK_LADDER };
    }

    private static boolean attempt(int m, Minecraft mc, LocalPlayer player, double dist,
                                   double fallen, double vx, double vy, double vz) {
        boolean noGround = dist == NO_GROUND;
        switch (m) {
            case WATER: {
                int slot = UtilityMod.findHotbarSlot(player, s -> s.is(Items.WATER_BUCKET));
                if (noGround || dist > START_DIST || slot < 0) {
                    return false;
                }
                return beginAimed(player, WATER, slot, player.getYRot(), 90.0F);
            }
            case WIND: {
                int slot = UtilityMod.findHotbarSlot(player, s -> s.is(Items.WIND_CHARGE));
                if (noGround || dist > START_DIST || slot < 0) {
                    return false;
                }
                return beginAimed(player, WIND, slot, player.getYRot(), 90.0F);
            }
            case COBWEB: {
                int slot = UtilityMod.findHotbarSlot(player, s -> s.is(Items.COBWEB));
                if (noGround || dist > COBWEB_DIST || slot < 0 || groundPos == null) {
                    return false;
                }
                place(mc, player, slot, groundPos, Direction.UP);
                return done();
            }
            case BLOCK: {
                if (!noGround || fallen < 2.0 || placements >= MAX_PLACEMENTS) {
                    return false;
                }
                int slot = UtilityMod.findHotbarSlot(player, Clutch::isPlaceableBlock);
                if (slot < 0) {
                    return false;
                }
                Click c = findClick(mc, player, player.blockPosition().below());
                if (c == null) {
                    return false;
                }
                place(mc, player, slot, c.pos(), c.face());
                return done();
            }
            case LADDER: {
                if (fallen < 1.0 || placements >= MAX_PLACEMENTS) {
                    return false;
                }
                int ladder = UtilityMod.findHotbarSlot(player, s -> s.is(Items.LADDER));
                if (ladder < 0) {
                    return false;
                }
                Click c = ladderClick(mc, player);
                if (c == null) {
                    return false;
                }
                place(mc, player, ladder, c.pos(), c.face());
                return done();
            }
            case BLOCK_LADDER: {
                if (fallen < 1.0 || placements >= MAX_PLACEMENTS) {
                    return false;
                }
                int ladder = UtilityMod.findHotbarSlot(player, s -> s.is(Items.LADDER));
                if (ladder < 0) {
                    return false;
                }
                // A wall is already next to you: just put the ladder on it
                Click direct = ladderClick(mc, player);
                if (direct != null) {
                    place(mc, player, ladder, direct.pos(), direct.face());
                    return done();
                }
                // Otherwise build a wall block beside you, then put the ladder on it
                int block = UtilityMod.findHotbarSlot(player, Clutch::isPlaceableBlock);
                if (block < 0) {
                    return false;
                }
                BlockPos p = player.blockPosition();
                for (Direction d : HORIZONTALS) {
                    if (offsetToward(player, p, d) > 0.0125) {
                        continue; // your body would block the ladder on that side
                    }
                    BlockPos wall = p.relative(d);
                    Click c = findClick(mc, player, wall);
                    if (c == null) {
                        continue;
                    }
                    place(mc, player, block, c.pos(), c.face());
                    place(mc, player, ladder, wall, d.getOpposite());
                    return done();
                }
                return false;
            }
            case PEARL: {
                if (!noGround || fallen < 6.0 || pearlRetry > 0) {
                    return false;
                }
                int slot = UtilityMod.findHotbarSlot(player, s -> s.is(Items.ENDER_PEARL));
                if (slot < 0) {
                    return false;
                }
                float[] aim = pearlAim(mc, player, vx, vy, vz);
                if (aim == null) {
                    pearlRetry = 10;
                    return false;
                }
                return beginAimed(player, PEARL, slot, aim[0], aim[1]);
            }
            default:
                return false;
        }
    }

    private static boolean done() {
        cooldown = 3;
        placements++;
        return true;
    }

    // ---------------------------------------------------------------------
    // Aimed clutches (Water, Wind Charge, Pearl)

    private static boolean beginAimed(LocalPlayer player, int m, int slot, float yaw, float pitch) {
        Inventory inv = player.getInventory();
        activeMode = m;
        savedSlot = inv.getSelectedSlot();
        savedPitch = player.getXRot();
        savedYaw = player.getYRot();
        aimYaw = yaw;
        aimPitch = pitch;
        inv.setSelectedSlot(slot);
        player.setYRot(yaw);
        player.setXRot(pitch);
        stage = 1;
        ticks = 0;
        return true;
    }

    private static void runStage(Minecraft mc, LocalPlayer player) {
        ticks++;
        Inventory inv = player.getInventory();

        if (stage == 1) {
            player.setYRot(aimYaw);
            player.setXRot(aimPitch);
            if (activeMode != PEARL && (player.onGround() || player.isInWater() || ticks > 30)) {
                finish(player);
                return;
            }
            double dist = scanDown(mc, player);
            if (activeMode == WATER && dist >= 0 && dist <= WATER_USE_DIST) {
                useItem(mc, player);
                stage = 2;
                ticks = 0;
            } else if (activeMode == WIND && dist >= 0 && dist <= WIND_USE_DIST) {
                useItem(mc, player);
                stage = 3;
                ticks = 0;
            } else if (activeMode == PEARL && ticks >= 1) {
                useItem(mc, player);
                stage = 3;
                ticks = 0;
            } else if (ticks > 30) {
                finish(player);
            }
            return;
        }

        if (stage == 2) {
            // Water: wait to land, then scoop the water back up
            player.setYRot(aimYaw);
            player.setXRot(aimPitch);
            if (player.onGround() || player.isInWater()) {
                if (inv.getItem(inv.getSelectedSlot()).is(Items.BUCKET)) {
                    useItem(mc, player);
                }
                stage = 3;
                ticks = 0;
            } else if (ticks > 40) {
                finish(player);
            }
            return;
        }

        finish(player);
    }

    private static void useItem(Minecraft mc, LocalPlayer player) {
        mc.gameMode.useItem(player, InteractionHand.MAIN_HAND);
        player.swing(InteractionHand.MAIN_HAND);
    }

    private static void finish(LocalPlayer player) {
        player.getInventory().setSelectedSlot(savedSlot);
        player.setXRot(savedPitch);
        player.setYRot(savedYaw);
        stage = 0;
        ticks = 0;
        cooldown = 10;
    }

    // ---------------------------------------------------------------------
    // Placement helpers

    /** Uses the item in the given hotbar slot on a block face, then puts your slot back. */
    private static void place(Minecraft mc, LocalPlayer player, int slot, BlockPos clicked, Direction face) {
        Inventory inv = player.getInventory();
        int original = inv.getSelectedSlot();
        if (slot != original) {
            inv.setSelectedSlot(slot);
        }
        Vec3 hit = Vec3.atCenterOf(clicked).add(face.getStepX() * 0.5, face.getStepY() * 0.5, face.getStepZ() * 0.5);
        mc.gameMode.useItemOn(player, InteractionHand.MAIN_HAND, new BlockHitResult(hit, face, clicked, false));
        player.swing(InteractionHand.MAIN_HAND);
        if (slot != original) {
            inv.setSelectedSlot(original);
        }
    }

    private static boolean isPlaceableBlock(ItemStack s) {
        if (s.isEmpty() || !(s.getItem() instanceof BlockItem bi)) {
            return false;
        }
        Block b = bi.getBlock();
        if (b instanceof FallingBlock || b instanceof EntityBlock) {
            return false;
        }
        return b.defaultBlockState().isCollisionShapeFullBlock(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
    }

    private static boolean solid(Minecraft mc, BlockPos pos) {
        BlockState s = mc.level.getBlockState(pos);
        return !s.isAir() && s.getFluidState().isEmpty() && s.isCollisionShapeFullBlock(mc.level, pos);
    }

    private static boolean inReach(LocalPlayer player, BlockPos pos) {
        return player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) <= 25.0;
    }

    /** Finds a solid block next to `target` that you can click to place something into `target`. */
    private static Click findClick(Minecraft mc, LocalPlayer player, BlockPos target) {
        if (!mc.level.getBlockState(target).canBeReplaced()) {
            return null;
        }
        for (Direction d : ALL_SIDES) {
            BlockPos n = target.relative(d);
            if (solid(mc, n) && inReach(player, n)) {
                return new Click(n, d.getOpposite());
            }
        }
        return null;
    }

    /** How far your body is shifted toward a side of your block (positive = toward that side). */
    private static double offsetToward(LocalPlayer player, BlockPos cell, Direction d) {
        return (player.getX() - (cell.getX() + 0.5)) * d.getStepX()
                + (player.getZ() - (cell.getZ() + 0.5)) * d.getStepZ();
    }

    /** Finds a wall to hang a ladder on, in your block or the one below it. */
    private static Click ladderClick(Minecraft mc, LocalPlayer player) {
        BlockPos p = player.blockPosition();
        if (mc.level.getBlockState(p).canBeReplaced()) {
            for (Direction d : HORIZONTALS) {
                BlockPos wall = p.relative(d);
                if (solid(mc, wall) && inReach(player, wall) && offsetToward(player, p, d) <= 0.0125) {
                    return new Click(wall, d.getOpposite());
                }
            }
        }
        BlockPos below = p.below();
        if (mc.level.getBlockState(below).canBeReplaced()) {
            for (Direction d : HORIZONTALS) {
                BlockPos wall = below.relative(d);
                if (solid(mc, wall) && inReach(player, wall)) {
                    return new Click(wall, d.getOpposite());
                }
            }
        }
        return null;
    }

    /** Distance from your feet to the ground below, FLUID, or NO_GROUND. Also remembers the ground block. */
    private static double scanDown(Minecraft mc, LocalPlayer player) {
        groundPos = null;
        BlockPos base = player.blockPosition();
        for (int i = 1; i <= 12; i++) {
            BlockPos p = base.below(i);
            BlockState s = mc.level.getBlockState(p);
            if (!s.getFluidState().isEmpty()) {
                return FLUID;
            }
            if (!s.isAir()) {
                groundPos = p;
                return player.getY() - (p.getY() + 1.0);
            }
        }
        return NO_GROUND;
    }

    // ---------------------------------------------------------------------
    // Pearl aiming

    /** Returns {yaw, pitch} that lands a pearl on solid ground nearby, or null if none found. */
    private static float[] pearlAim(Minecraft mc, LocalPlayer player, double vx, double vy, double vz) {
        // Where the pearl will leave you next tick (you keep falling while the flick is sent)
        double ex = player.getX() + vx;
        double ey = player.getEyeY() + vy;
        double ez = player.getZ() + vz;

        BlockPos base = player.blockPosition();
        List<double[]> spots = new ArrayList<>();
        for (int r = 3; r <= 18 && spots.size() < 12; r++) {
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != r) {
                        continue;
                    }
                    int x = base.getX() + dx;
                    int z = base.getZ() + dz;
                    int standY = findStandY(mc, x, z, base.getY() + 3, base.getY() - 40);
                    if (standY != Integer.MIN_VALUE) {
                        spots.add(new double[] { x + 0.5, standY, z + 0.5 });
                    }
                }
            }
        }

        for (double[] s : spots) {
            float yaw = (float) (Math.toDegrees(Math.atan2(s[2] - ez, s[0] - ex)) - 90.0);
            double bestErr = Double.MAX_VALUE;
            float bestPitch = 0;
            for (float pitch = -85.0F; pitch <= 85.0F; pitch += 0.5F) {
                double err = simulatePearl(ex, ey, ez, yaw, pitch, vx, vy, vz, s[0], s[1], s[2]);
                if (err < bestErr) {
                    bestErr = err;
                    bestPitch = pitch;
                }
            }
            if (bestErr < 1.0) {
                return new float[] { yaw, bestPitch };
            }
        }
        return null;
    }

    /** Y a player could stand at in this column (solid block with 2 free blocks above), or MIN_VALUE. */
    private static int findStandY(Minecraft mc, int x, int z, int startY, int endY) {
        for (int y = startY; y >= endY; y--) {
            BlockPos p = new BlockPos(x, y, z);
            if (solid(mc, p)
                    && mc.level.getBlockState(p.above()).isAir()
                    && mc.level.getBlockState(p.above(2)).isAir()) {
                return y + 1;
            }
        }
        return Integer.MIN_VALUE;
    }

    /** Simulates an ender pearl throw and returns how far (horizontally) it lands from the target. */
    private static double simulatePearl(double ex, double ey, double ez, float yaw, float pitch,
                                        double vx, double vy, double vz,
                                        double tx, double ty, double tz) {
        double yr = Math.toRadians(yaw);
        double pr = Math.toRadians(pitch);
        double mx = -Math.sin(yr) * Math.cos(pr) * 1.5 + vx;
        double my = -Math.sin(pr) * 1.5 + vy;
        double mz = Math.cos(yr) * Math.cos(pr) * 1.5 + vz;
        double x = ex;
        double y = ey;
        double z = ez;
        for (int t = 0; t < 150; t++) {
            double prevY = y;
            x += mx;
            y += my;
            z += mz;
            mx *= 0.99;
            my *= 0.99;
            mz *= 0.99;
            my -= 0.03;
            if (prevY > ty && y <= ty) {
                return Math.hypot(x - tx, z - tz);
            }
            if (y < ty - 60.0) {
                break;
            }
        }
        return Double.MAX_VALUE;
    }
}
