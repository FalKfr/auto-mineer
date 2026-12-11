package com.smartminer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Set;

/**
 * Snake-pattern 3x3 tunnel miner.
 *
 * Plan: rows of 3 layers (top to bottom) -> lanes 3 wide -> straight tunnels. Each step the player
 * looks at the centre block of the next 3x3 slab; the 3x3 pickaxe clears the whole slab, we walk in.
 */
public class Miner {
    private static final Set<String> FILLERS = Set.of(
            "cobblestone", "cobbled_deepslate", "netherrack", "dirt", "stone", "deepslate",
            "andesite", "diorite", "granite", "tuff", "blackstone", "basalt");

    public boolean running = false;
    public BlockPos currentAim;
    public Direction.Axis currentAxis;

    private final List<BlockPos> path = new ArrayList<>();
    private int idx = 1;
    private int pickSlot;

    // per-step watchdogs
    private int mineTicks, walkTicks, escalation, ghostCount, walkStalls, fluidTicks, pauseTicks;
    private int restarts, statusTimer, detectTimer;
    private boolean sawAir;
    private BlockPos lastMined;
    private BlockState lastObservedState;
    private final java.util.Random rng = new java.util.Random();
    private float yawErr, pitchErr;
    private int reactionTicks, aimWait, releaseTicks, expectedTicks;
    private int[] lastDetected;

    // preview (planned route shown before / while mining)
    private final List<BlockPos> preview = new ArrayList<>();
    private int[] previewKey;
    private int previewTimer;

    public List<BlockPos> routeForPreview() { return running ? path : preview; }
    public int routeIndex() { return running ? idx : 1; }

    /** Rebuilds the planned route while idle (only when the area or your position changed). */
    public void updatePreview(Minecraft mc) {
        if (running || mc.player == null) return;
        MinerConfig c = MinerConfig.get();
        if (!c.hasArea || !c.showPreview) { preview.clear(); previewKey = null; return; }
        if (++previewTimer < 10) return;
        previewTimer = 0;
        int[] b = c.box();
        BlockPos pp = mc.player.blockPosition();
        int[] key = {b[0], b[1], b[2], b[3], b[4], b[5], pp.getX(), pp.getY(), pp.getZ()};
        if (Arrays.equals(key, previewKey)) return;
        previewKey = key;
        preview.clear();
        long sx = b[3] - b[0] + 1, sy = b[4] - b[1] + 1, sz = b[5] - b[2] + 1;
        if (sx < 3 || sy < 3 || sz < 3 || sx * sy * sz > 4_000_000L) return;
        if (!buildPath(preview, pp, b)) preview.clear();
    }

    // ------------------------------------------------------------------ control

    public void toggle(Minecraft mc) {
        if (running) stop(mc, "Stopped."); else start(mc);
    }

    public void start(Minecraft mc) {
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null) return;
        MinerConfig c = MinerConfig.get();
        if (!c.hasArea) { msg(mc, "§cSet an area first (open the menu, enter coords or use a schematic)."); return; }

        int[] b = c.box();
        if (b[3] - b[0] < 2 || b[4] - b[1] < 2 || b[5] - b[2] < 2) {
            msg(mc, "§cArea must be at least 3x3x3 (the drill is 3x3).");
            return;
        }
        Inventory inv = p.getInventory();
        pickSlot = inv.getSelectedSlot();
        if (inv.getItem(pickSlot).isEmpty()) { msg(mc, "§cHold your 3x3 pickaxe first."); return; }

        if (!buildPath(path, p.blockPosition(), b)) {
            msg(mc, "§cStand at or above the top of the area (you are below it).");
            return;
        }
        idx = 1; restarts = 0;
        resetStep();
        running = true;
        msg(mc, "§aStarted: " + (path.size() - 1) + " steps. Press your toggle key to stop.");
    }

    public void stop(Minecraft mc, String reason) {
        running = false;
        currentAim = null;
        if (mc.player != null) {
            releaseMove(mc);
            if (mc.gameMode != null) mc.gameMode.stopDestroyBlock();
            msg(mc, reason);
        }
    }

    private void resetStep() {
        mineTicks = 0; walkTicks = 0; escalation = 0; ghostCount = 0;
        walkStalls = 0; fluidTicks = 0; pauseTicks = 0;
        sawAir = false; lastMined = null; lastObservedState = null; reactionTicks = 0; aimWait = 0; releaseTicks = 0;
    }

    // ------------------------------------------------------------------ planning

    private static BlockPos make(boolean alongX, int a, int lane, int y) {
        return alongX ? new BlockPos(a, y, lane) : new BlockPos(lane, y, a);
    }

    private boolean buildPath(List<BlockPos> path, BlockPos start, int[] b) {
        path.clear();
        path.add(start);
        int minX = b[0], minY = b[1], minZ = b[2], maxX = b[3], maxY = b[4], maxZ = b[5];
        boolean alongX = (maxX - minX) >= (maxZ - minZ);
        int minA = alongX ? minX : minZ, maxA = alongX ? maxX : maxZ;
        int minL = alongX ? minZ : minX, maxL = alongX ? maxZ : maxX;

        List<Integer> lanes = new ArrayList<>();
        for (int l = minL + 1; ; l += 3) {
            int cc = Math.min(l, maxL - 1);
            lanes.add(cc);
            if (cc >= maxL - 1) break;
        }
        List<Integer> rows = new ArrayList<>();
        for (int y = maxY - 2; ; y -= 3) {
            int f = Math.max(y, minY);
            rows.add(f);
            if (f <= minY) break;
        }
        int startA = minA + 1, endA = maxA - 1;
        int firstFy = rows.get(0);
        if (start.getY() < firstFy) return false;

        BlockPos first = make(alongX, startA, lanes.get(0), firstFy);
        BlockPos cur = start;
        while (cur.getX() != first.getX()) { cur = cur.offset(Integer.signum(first.getX() - cur.getX()), 0, 0); path.add(cur); }
        while (cur.getZ() != first.getZ()) { cur = cur.offset(0, 0, Integer.signum(first.getZ() - cur.getZ())); path.add(cur); }
        while (cur.getY() > firstFy) { cur = cur.below(); path.add(cur); }

        int a = startA, dirA = 1, curL = lanes.get(0);
        List<Integer> reversed = new ArrayList<>(lanes);
        Collections.reverse(reversed);

        for (int r = 0; r < rows.size(); r++) {
            int fy = rows.get(r);
            if (r > 0) {
                int prev = rows.get(r - 1);
                for (int y = prev - 1; y >= fy; y--) path.add(make(alongX, a, curL, y));
            }
            List<Integer> ls = (r % 2 == 0) ? lanes : reversed;
            for (int li = 0; li < ls.size(); li++) {
                int lane = ls.get(li);
                if (li > 0) {
                    int s = Integer.signum(lane - curL);
                    while (curL != lane) { curL += s; path.add(make(alongX, a, curL, fy)); }
                }
                int target = dirA > 0 ? endA : startA;
                while (a != target) { a += dirA; path.add(make(alongX, a, curL, fy)); }
                dirA = -dirA;
            }
        }
        return path.size() > 1;
    }

    // ------------------------------------------------------------------ tick

    public void tick(Minecraft mc) {
        if (mc.player == null || mc.level == null || mc.gameMode == null) { running = false; return; }
        if (running) tickRun(mc); else autoDetect(mc);
    }

    private void autoDetect(Minecraft mc) {
        MinerConfig c = MinerConfig.get();
        if (!c.autoDetect || ++detectTimer < 20) return;
        detectTimer = 0;
        int[] b = Litematica.enclosing();
        if (b == null) { lastDetected = null; return; }
        if (Arrays.equals(b, lastDetected)) return;
        lastDetected = b;
        c.setArea(b);
        c.save();
        msg(mc, "§aSchematic detected: area " + b[0] + "," + b[1] + "," + b[2] + " -> " + b[3] + "," + b[4] + "," + b[5]);
        if (c.autoStart) start(mc);
    }

    private void tickRun(Minecraft mc) {
        LocalPlayer p = mc.player;
        ClientLevel lv = mc.level;
        MinerConfig c = MinerConfig.get();
        Inventory inv = p.getInventory();

        if (!p.isAlive()) { stop(mc, "§cYou died - stopped."); return; }
        if (pauseTicks > 0) {
            if (--pauseTicks == 0) inv.setSelectedSlot(pickSlot);
            return;
        }

        // --- pickaxe safety
        ItemStack pick = inv.getItem(pickSlot);
        if (pick.isEmpty()) { stop(mc, "§cPickaxe missing from its slot - stopped."); return; }
        if (pick.isDamageableItem()) {
            int left = pick.getMaxDamage() - pick.getDamageValue();
            if (left <= c.minDurability) {
                stop(mc, "§ePickaxe about to break (" + left + " uses left) - stopped. Swap it and press start again.");
                return;
            }
        }
        if (idx >= path.size()) { stop(mc, "§aArea finished!"); return; }

        BlockPos cur = path.get(idx - 1), nxt = path.get(idx);
        boolean down = nxt.getY() < cur.getY();
        Direction dir = down ? Direction.DOWN
                : (nxt.getX() > cur.getX() ? Direction.EAST
                : nxt.getX() < cur.getX() ? Direction.WEST
                : nxt.getZ() > cur.getZ() ? Direction.SOUTH
                : nxt.getZ() < cur.getZ() ? Direction.NORTH : null);
        if (dir == null) { idx++; return; }

        BlockPos pp = p.blockPosition();
        if (Math.abs(p.getY() - nxt.getY()) > 4) { stop(mc, "§cLost track of position - stopped."); return; }
        if (reached(p, pp, nxt, down)) { idx++; resetStep(); return; }

        BlockPos center = down ? nxt : nxt.above();
        Direction.Axis axis = down ? Direction.Axis.Y : dir.getAxis();
        currentAim = center;
        currentAxis = axis;
        status(mc);

        // --- lava / water
        if (handleFluids(mc, center, axis)) return;
        fluidTicks = 0;

        // --- ghost block detection: a block we broke came back
        if (lastMined != null) {
            if (!solid(lv, lastMined)) sawAir = true;
            else if (sawAir) {
                sawAir = false;
                if (++ghostCount >= 2) { ghostCount = 0; escalate(mc, lastMined); return; }
            }
        }

        // --- what needs breaking?
        BlockPos target = null;
        Direction face = Direction.UP;
        Vec3 look = null;
        if (down) {
            if (solid(lv, nxt)) { target = nxt; look = topCenter(nxt); }
        } else if (solid(lv, nxt.above())) {
            target = nxt.above(); face = dir.getOpposite(); look = Vec3.atCenterOf(target);
        } else if (solid(lv, nxt)) {
            target = nxt; look = topCenter(nxt); // top-face hit = flat slab, never digs below the area
        }

        if (target != null) {
            mineTarget(mc, target, face, look);
            return;
        }

        // --- clear: move
        mineTicks = 0;
        lastMined = null;
        if (down) {
            releaseMove(mc);
            if (++walkTicks > 60) walkStallFix(mc, nxt);
        } else {
            walk(mc, nxt);
        }
    }

    private boolean reached(LocalPlayer p, BlockPos pp, BlockPos nxt, boolean down) {
        if (down) {
            return p.onGround() && pp.getY() <= nxt.getY()
                    && Math.abs(p.getX() - (nxt.getX() + 0.5)) < 1.2
                    && Math.abs(p.getZ() - (nxt.getZ() + 0.5)) < 1.2;
        }
        return pp.getX() == nxt.getX() && pp.getZ() == nxt.getZ();
    }

    // ------------------------------------------------------------------ actions

    private void mineTarget(Minecraft mc, BlockPos target, Direction face, Vec3 look) {
        LocalPlayer p = mc.player;
        ClientLevel lv = mc.level;
        mc.options.keyUp.setDown(false);
        mc.options.keyJump.setDown(false);
        BlockState bs = lv.getBlockState(target);
        if (bs.getDestroySpeed(lv, target) < 0f) {
            mc.options.keyAttack.setDown(false);
            stop(mc, "§cUnbreakable block at " + target.toShortString() + " - stopped.");
            return;
        }
        p.getInventory().setSelectedSlot(pickSlot);
        if (!target.equals(lastMined)) {
            // New target: give the player a short reaction pause and estimate normal break time.
            reactionTicks = rng.nextInt(1 + Math.round(humanF() * 5));
            float perTick = bs.getDestroyProgress(p, lv, target);
            expectedTicks = perTick <= 0f ? 200 : Math.min(600, (int) Math.ceil(1f / perTick));
            mineTicks = 0;
            lastObservedState = bs;
        } else if (lastObservedState != null && !lastObservedState.equals(bs)) {
            // The server/client state changed while mining. Treat that as progress and
            // restart the watchdog rather than falsely declaring a slow block stuck.
            mineTicks = 0;
            lastObservedState = bs;
            float perTick = bs.getDestroyProgress(p, lv, target);
            expectedTicks = perTick <= 0f ? 200 : Math.min(600, (int) Math.ceil(1f / perTick));
        }
        lastMined = target;

        boolean onTarget = aim(p, look);
        if (releaseTicks > 0) { // waiting a moment before clicking again
            releaseTicks--;
            mc.options.keyAttack.setDown(false);
            return;
        }
        if (reactionTicks > 0) { reactionTicks--; mc.options.keyAttack.setDown(false); return; }

        // like a real player: only hold left-click while the crosshair is really on the block
        boolean crosshair = mc.hitResult instanceof BlockHitResult bhr
                && bhr.getType() == HitResult.Type.BLOCK
                && bhr.getBlockPos().equals(target);
        if (!onTarget || !crosshair) {
            mc.options.keyAttack.setDown(false);
            if (++aimWait > 60) { aimWait = 0; escalate(mc, target); }
            return;
        }
        aimWait = 0;
        mc.options.keyAttack.setDown(true); // vanilla code does the breaking + arm swing

        // Watchdog: only count ticks when the crosshair is on the block and attack is held.
        // If the block stays unchanged beyond its estimated break time plus the configured
        // patience window, release the click and retry instead of holding forever.
        int limit = expectedTicks + MinerConfig.get().stuckTicks();
        if (++mineTicks > limit) escalate(mc, target);
    }

    private void walk(Minecraft mc, BlockPos nxt) {
        LocalPlayer p = mc.player;
        p.getInventory().setSelectedSlot(pickSlot);
        mc.options.keyAttack.setDown(false);
        aim(p, new Vec3(nxt.getX() + 0.5, p.getEyeY(), nxt.getZ() + 0.5));
        boolean facing = Math.abs(yawErr) < 25f;   // turn first, then walk
        mc.options.keyUp.setDown(facing);
        mc.options.keyJump.setDown(facing && p.horizontalCollision);
        if (facing && ++walkTicks > 40) walkStallFix(mc, nxt);
    }

    /** Walking isn't getting us anywhere: usually a ghost block (client says air, server says block). */
    private void walkStallFix(Minecraft mc, BlockPos nxt) {
        walkTicks = 0;
        releaseMove(mc);
        walkStalls++;
        if (MinerConfig.get().placeBlocks && equipFiller(mc)) {
            ClientLevel lv = mc.level;
            // placing into a ghost cell makes the server answer with the real block state
            if (!solid(lv, nxt)) placeAt(mc, nxt);
            if (!solid(lv, nxt.above())) placeAt(mc, nxt.above());
            msg(mc, "§eStuck - re-syncing blocks with the server...");
        }
        if (walkStalls >= 3) {
            walkStalls = 0;
            if (++restarts > 5) { stop(mc, "§cKeeps getting stuck (lag/anticheat?) - stopped."); return; }
            idx = Math.max(1, idx - 2);
            msg(mc, "§eStepping back and retrying.");
        }
    }

    /** The block we are aiming at is not breaking. Be patient first, like a real player would. */
    private void escalate(Minecraft mc, BlockPos pos) {
        mineTicks = 0;
        escalation++;
        LocalPlayer p = mc.player;
        switch (escalation) {
            case 1, 2 -> {
                // notice nothing happened, let go for a moment, then click again
                mc.options.keyAttack.setDown(false);
                mc.gameMode.stopDestroyBlock();
                int base = escalation == 1 ? 8 : 20;
                releaseTicks = base + rng.nextInt(1 + Math.round(humanF() * 14));
                note(mc, "Block not breaking - waiting a moment, then retrying...");
            }
            case 3 -> {
                mc.options.keyAttack.setDown(false);
                mc.gameMode.stopDestroyBlock();
                p.getInventory().setSelectedSlot((pickSlot + 1) % 9);
                pauseTicks = 6; // swap away and back to reset the mining state
                note(mc, "Re-syncing with the server...");
            }
            case 4 -> {
                if (++restarts > 5) { stop(mc, "§cKeeps getting stuck (lag/anticheat?) - stopped."); return; }
                idx = Math.max(1, idx - 2);
                note(mc, "Stepping back and retrying.");
            }
            default -> stop(mc, "§cBlock at " + pos.toShortString() + " won't break (protected/lag) - stopped.");
        }
    }

    // ------------------------------------------------------------------ lava / water

    /** @return true if we spent this tick dealing with fluids */
    private boolean handleFluids(Minecraft mc, BlockPos aim, Direction.Axis axis) {
        LocalPlayer p = mc.player;
        ClientLevel lv = mc.level;
        BlockPos found = null;
        double best = Double.MAX_VALUE;
        Vec3 eye = p.getEyePosition();

        for (int a = -1; a <= 1; a++) {
            for (int b = -1; b <= 1; b++) {
                BlockPos s = switch (axis) {
                    case X -> aim.offset(0, a, b);
                    case Y -> aim.offset(a, 0, b);
                    default -> aim.offset(a, b, 0);
                };
                for (int k = -1; k < 6; k++) {
                    BlockPos q = k < 0 ? s : s.relative(Direction.values()[k]);
                    if (lv.getBlockState(q).getBlock() instanceof LiquidBlock) {
                        double d = eye.distanceToSqr(Vec3.atCenterOf(q));
                        if (d < best) { best = d; found = q; }
                    }
                }
            }
        }
        if (found == null) return false;

        MinerConfig c = MinerConfig.get();
        releaseMove(mc);
        if (!c.placeBlocks) { stop(mc, "§cLava/water next to the mining area - enable 'Place blocks' or clear it."); return true; }
        if (++fluidTicks > 400) { stop(mc, "§cCouldn't seal the fluid - stopped for safety."); return true; }
        double reach = p.blockInteractionRange();
        if (best > reach * reach) { stop(mc, "§cFluid is out of reach of the drill - stopped for safety."); return true; }
        if (!equipFiller(mc)) {
            stop(mc, "§cNo filler blocks (cobblestone/dirt/netherrack/...) to seal lava/water - stopped.");
            return true;
        }
        if (aim(p, Vec3.atCenterOf(found))) placeAt(mc, found);
        return true;
    }

    private boolean placeAt(Minecraft mc, BlockPos pos) {
        BlockHitResult hr = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
        InteractionResult r = mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, hr);
        if (r.consumesAction()) mc.player.swing(InteractionHand.MAIN_HAND);
        return r.consumesAction();
    }

    private boolean isFiller(ItemStack s) {
        return !s.isEmpty() && s.getItem() instanceof BlockItem
                && FILLERS.contains(BuiltInRegistries.ITEM.getKey(s.getItem()).getPath());
    }

    private boolean equipFiller(Minecraft mc) {
        LocalPlayer p = mc.player;
        Inventory inv = p.getInventory();
        for (int i = 0; i < 9; i++) {
            if (i != pickSlot && isFiller(inv.getItem(i))) { inv.setSelectedSlot(i); return true; }
        }
        for (int i = 9; i < 36; i++) {
            if (isFiller(inv.getItem(i))) {
                int spare = (pickSlot == 8) ? 7 : 8;
                mc.gameMode.handleInventoryMouseClick(p.inventoryMenu.containerId, i, spare, ClickType.SWAP, p);
                inv.setSelectedSlot(spare);
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------ helpers

    private boolean solid(ClientLevel lv, BlockPos pos) {
        return !lv.getBlockState(pos).getCollisionShape(lv, pos).isEmpty();
    }

    private Vec3 topCenter(BlockPos p) {
        return new Vec3(p.getX() + 0.5, p.getY() + 0.98, p.getZ() + 0.5);
    }

    private float humanF() { return Mth.clamp(MinerConfig.get().humanize, 0, 100) / 100f; }

    /**
     * Turns the player smoothly toward a point (eased, like moving a mouse) instead of snapping.
     * Randomness % varies the turn speed, adds tiny hand jitter and (elsewhere) reaction delays.
     * @return true when the crosshair is close enough to the point
     */
    private boolean aim(LocalPlayer p, Vec3 t) {
        Vec3 eye = p.getEyePosition();
        double dx = t.x - eye.x, dy = t.y - eye.y, dz = t.z - eye.z;
        double h = Math.sqrt(dx * dx + dz * dz);
        float ty = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
        float tp = (float) -Math.toDegrees(Math.atan2(dy, h));

        float r = humanF();
        float dyaw = Mth.wrapDegrees(ty - p.getYRot());
        float dpit = tp - p.getXRot();

        float frac = Mth.clamp(0.30f + r * 0.18f * (rng.nextFloat() * 2f - 1f), 0.10f, 0.55f);
        float maxStep = 30f * (1f - 0.4f * r * rng.nextFloat());
        float sy = Mth.clamp(dyaw * frac, -maxStep, maxStep);
        float sp = Mth.clamp(dpit * frac, -maxStep, maxStep);
        if (Math.abs(dyaw) < 0.25f) sy = dyaw;
        if (Math.abs(dpit) < 0.25f) sp = dpit;
        if (r > 0f) { // tiny hand shake
            sy += (rng.nextFloat() - 0.5f) * 0.5f * r;
            sp += (rng.nextFloat() - 0.5f) * 0.5f * r;
        }
        p.setYRot(p.getYRot() + sy);
        p.setXRot(Mth.clamp(p.getXRot() + sp, -90f, 90f));

        yawErr = Mth.wrapDegrees(ty - p.getYRot());
        pitchErr = tp - p.getXRot();
        return Math.abs(yawErr) < 4f && Math.abs(pitchErr) < 4f;
    }

    private void releaseMove(Minecraft mc) {
        mc.options.keyUp.setDown(false);
        mc.options.keyJump.setDown(false);
        mc.options.keyAttack.setDown(false);
    }

    private void status(Minecraft mc) {
        if (++statusTimer % 40 != 0) return;
        int pct = (int) (100.0 * idx / Math.max(1, path.size()));
        mc.player.displayClientMessage(Component.literal("§bSmart Miner: " + pct + "%"), true);
    }

    private static void note(Minecraft mc, String text) {
        if (mc.player != null) mc.player.displayClientMessage(Component.literal("§e" + text), true);
    }

    public static void msg(Minecraft mc, String text) {
        if (mc.player != null) mc.player.displayClientMessage(Component.literal("§b[SmartMiner] §f" + text), false);
    }
}
