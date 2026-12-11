package com.smartminer;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;

/** Draws the mining area (red) and the current 3x3 drill slab (green) with dust-particle lines. */
public final class Visuals {
    private static int t = 0;
    private static final ParticleOptions RED = new DustParticleOptions(0xFF3030, 1.0f);
    private static final ParticleOptions GREEN = new DustParticleOptions(0x30FF50, 1.0f);
    private static final ParticleOptions YELLOW = new DustParticleOptions(0xFFE030, 1.0f);
    private static final ParticleOptions AQUA = new DustParticleOptions(0x30D0FF, 0.8f);

    private Visuals() {}

    public static void tick(Minecraft mc) {
        if (mc.level == null || mc.player == null) return;
        if (++t % 8 != 0) return;
        MinerConfig c = MinerConfig.get();
        if (!c.hasArea) return;
        if (!c.showLines && !c.showPreview) return;

        int[] b = c.box();
        double x0 = b[0], y0 = b[1], z0 = b[2], x1 = b[3] + 1, y1 = b[4] + 1, z1 = b[5] + 1;

        // 4 edges along each axis
        if (c.showLines) {
        for (double y : new double[]{y0, y1})
            for (double z : new double[]{z0, z1}) line(mc, RED, x0, y, z, x1, y, z);
        for (double x : new double[]{x0, x1})
            for (double z : new double[]{z0, z1}) line(mc, RED, x, y0, z, x, y1, z);
        for (double x : new double[]{x0, x1})
            for (double y : new double[]{y0, y1}) line(mc, RED, x, y, z0, x, y, z1);
        }

        Miner m = SmartMinerMod.MINER;
        java.util.List<BlockPos> r = m.routeForPreview();
        int i0 = m.routeIndex();
        if (c.showPreview && r.size() > i0) {
            // route line through the middle of every tunnel step
            int budget = 450;
            int last = Math.min(r.size(), i0 + 6000);
            for (int i = i0; i < last && budget > 0; i++) {
                BlockPos q = r.get(i);
                double x = q.getX() + 0.5, y = q.getY() + 1.0, z = q.getZ() + 0.5;
                if (mc.player.distanceToSqr(x, y, z) > 40 * 40) continue;
                mc.level.addParticle(AQUA, x, y, z, 0, 0, 0);
                budget--;
            }
            // the next few 3x3 slabs: first one green when mining, the rest yellow
            for (int i = i0; i < Math.min(r.size(), i0 + 5); i++) {
                BlockPos prev = r.get(i - 1), q = r.get(i);
                boolean down = q.getY() < prev.getY();
                Direction.Axis ax = down ? Direction.Axis.Y
                        : (q.getX() != prev.getX() ? Direction.Axis.X : Direction.Axis.Z);
                BlockPos aim = down ? q : q.above();
                slab(mc, (i == i0 && m.running) ? GREEN : YELLOW, aim, ax);
            }
        } else if (m.running && m.currentAim != null && m.currentAxis != null) {
            slab(mc, GREEN, m.currentAim, m.currentAxis);
        }
    }

    /** Outline of the 3x3 square the drill clears around {@code a}, perpendicular to {@code axis}. */
    private static void slab(Minecraft mc, ParticleOptions col, BlockPos a, Direction.Axis axis) {
        double cx = a.getX() + 0.5, cy = a.getY() + 0.5, cz = a.getZ() + 0.5;
        double lo = -1.5, hi = 1.5;
        switch (axis) {
            case X -> {
                line(mc, col, cx, cy + lo, cz + lo, cx, cy + lo, cz + hi);
                line(mc, col, cx, cy + hi, cz + lo, cx, cy + hi, cz + hi);
                line(mc, col, cx, cy + lo, cz + lo, cx, cy + hi, cz + lo);
                line(mc, col, cx, cy + lo, cz + hi, cx, cy + hi, cz + hi);
            }
            case Z -> {
                line(mc, col, cx + lo, cy + lo, cz, cx + hi, cy + lo, cz);
                line(mc, col, cx + lo, cy + hi, cz, cx + hi, cy + hi, cz);
                line(mc, col, cx + lo, cy + lo, cz, cx + lo, cy + hi, cz);
                line(mc, col, cx + hi, cy + lo, cz, cx + hi, cy + hi, cz);
            }
            default -> {
                line(mc, col, cx + lo, cy, cz + lo, cx + hi, cy, cz + lo);
                line(mc, col, cx + lo, cy, cz + hi, cx + hi, cy, cz + hi);
                line(mc, col, cx + lo, cy, cz + lo, cx + lo, cy, cz + hi);
                line(mc, col, cx + hi, cy, cz + lo, cx + hi, cy, cz + hi);
            }
        }
    }

    private static void line(Minecraft mc, ParticleOptions o,
                             double ax, double ay, double az, double bx, double by, double bz) {
        double len = Math.sqrt((bx - ax) * (bx - ax) + (by - ay) * (by - ay) + (bz - az) * (bz - az));
        int n = Math.min(400, Math.max(1, (int) Math.ceil(len / 0.75)));
        for (int i = 0; i <= n; i++) {
            double f = i / (double) n;
            double x = ax + (bx - ax) * f, y = ay + (by - ay) * f, z = az + (bz - az) * f;
            if (mc.player.distanceToSqr(x, y, z) > 48 * 48) continue;
            mc.level.addParticle(o, x, y, z, 0, 0, 0);
        }
    }
}
