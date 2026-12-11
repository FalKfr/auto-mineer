package com.smartminer;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Files;
import java.nio.file.Path;

public class MinerConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static MinerConfig INSTANCE = new MinerConfig();

    public int x1, y1, z1, x2, y2, z2;
    public boolean hasArea = false;

    public boolean placeBlocks = true;   // seal lava/water + fix holes
    public boolean autoDetect = true;    // read area from Litematica placement
    public boolean autoStart = false;    // start mining as soon as a schematic is detected
    public boolean showLines = true;     // draw area + current 3x3 outline
    public boolean showPreview = true;   // draw planned route + upcoming 3x3 slabs
    public int motionBlur = 0;           // 0 = off, 1..3 = low/medium/high
    public int humanize = 40;            // 0-100: how much randomness in turning / reaction time
    public int minDurability = 20;       // stop when pickaxe has this many uses left
    public double stuckSeconds = 4.0;    // block not breaking for this long = stuck

    public static MinerConfig get() { return INSTANCE; }

    private static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("smartminer.json");
    }

    public static void load() {
        try {
            Path f = file();
            if (Files.exists(f)) {
                MinerConfig c = GSON.fromJson(Files.readString(f), MinerConfig.class);
                if (c != null) INSTANCE = c;
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    public void save() {
        try {
            Files.writeString(file(), GSON.toJson(this));
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    public void setArea(int[] b) {
        x1 = b[0]; y1 = b[1]; z1 = b[2];
        x2 = b[3]; y2 = b[4]; z2 = b[5];
        hasArea = true;
    }

    /** {minX, minY, minZ, maxX, maxY, maxZ} */
    public int[] box() {
        return new int[]{
                Math.min(x1, x2), Math.min(y1, y2), Math.min(z1, z2),
                Math.max(x1, x2), Math.max(y1, y2), Math.max(z1, z2)};
    }

    public int stuckTicks() { return Math.max(20, (int) (stuckSeconds * 20)); }
}
