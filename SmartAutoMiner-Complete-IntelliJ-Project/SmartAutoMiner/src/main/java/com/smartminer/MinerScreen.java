package com.smartminer;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.Arrays;

public class MinerScreen extends Screen {
    private static final int PW = 330, PH = 296;
    private static final int ACCENT = 0xFF30D0FF, BG = 0xF00D1017, BAR = 0xFF151B28;
    private static final int BORDER = 0xFF232B3B, DIM = 0xFF8A93A6, WHITE = 0xFFFFFFFF, GREEN = 0xFF55FF7F;
    private static final String[] BLUR_NAMES = {"Off", "Low", "Medium", "High"};
    private static final String[] BLUR_INFO = {
            "No motion blur.",
            "Low - a light trail while you turn.",
            "Medium - smooth, cinematic blur.",
            "High - heavy trails, strongest effect."};

    private static int tab = 0; // 0 = Auto Miner, 1 = Motion Blur

    private int px, py;
    private long openedAt;
    private final EditBox[] coords = new EditBox[6];
    private EditBox durabilityBox, stuckBox;
    private Button placeBtn, detectBtn, autoStartBtn, linesBtn, previewBtn, humanBtn,
            openKeyBtn, toggleKeyBtn, startBtn;
    private final Button[] blurBtns = new Button[4];
    private KeyMapping rebinding;

    public MinerScreen() {
        super(Component.literal("Smart Miner"));
        openedAt = System.currentTimeMillis();
    }

    // ------------------------------------------------------------------ layout

    @Override
    protected void init() {
        px = (this.width - PW) / 2;
        py = Math.max(4, (this.height - PH) / 2);
        int left = px + 12;

        addRenderableWidget(Button.builder(Component.literal(tab == 0 ? "§b§lAuto Miner" : "Auto Miner"), b -> switchTab(0))
                .bounds(left, py + 32, 151, 20).build());
        addRenderableWidget(Button.builder(Component.literal(tab == 1 ? "§b§lMotion Blur" : "Motion Blur"), b -> switchTab(1))
                .bounds(left + 155, py + 32, 151, 20).build());

        if (tab == 0) initMiner(left, py + 64); else initBlur(left, py + 64);
    }

    private void switchTab(int t) {
        if (t == tab) return;
        apply();
        tab = t;
        rebuildWidgets();
    }

    private void initMiner(int left, int y0) {
        MinerConfig c = MinerConfig.get();
        int w = 100, gap = 3;

        String[] names = {"X1", "Y1", "Z1", "X2", "Y2", "Z2"};
        int[] vals = {c.x1, c.y1, c.z1, c.x2, c.y2, c.z2};
        for (int i = 0; i < 6; i++) {
            int col = i % 3, row = i / 3;
            EditBox e = new EditBox(this.font, left + col * (w + gap), y0 + 11 + row * 34, w, 18, Component.literal(names[i]));
            e.setMaxLength(9);
            e.setFilter(s -> s.matches("-?\\d*"));
            e.setValue(String.valueOf(vals[i]));
            coords[i] = e;
            addRenderableWidget(e);
        }

        int y = y0 + 70;
        addRenderableWidget(Button.builder(Component.literal("Pos1 = block under me"), b -> setPos(0))
                .bounds(left, y, w, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Pos2 = block under me"), b -> setPos(3))
                .bounds(left + w + gap, y, w, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Use schematic"), b -> useSchematic())
                .bounds(left + 2 * (w + gap), y, w, 20).build());

        y = y0 + 109;
        placeBtn = addRenderableWidget(Button.builder(Component.empty(), b -> { c.placeBlocks = !c.placeBlocks; refresh(); })
                .bounds(left, y, w, 20).build());
        detectBtn = addRenderableWidget(Button.builder(Component.empty(), b -> { c.autoDetect = !c.autoDetect; refresh(); })
                .bounds(left + w + gap, y, w, 20).build());
        autoStartBtn = addRenderableWidget(Button.builder(Component.empty(), b -> { c.autoStart = !c.autoStart; refresh(); })
                .bounds(left + 2 * (w + gap), y, w, 20).build());

        y = y0 + 133;
        linesBtn = addRenderableWidget(Button.builder(Component.empty(), b -> { c.showLines = !c.showLines; refresh(); })
                .bounds(left, y, w, 20).build());
        previewBtn = addRenderableWidget(Button.builder(Component.empty(), b -> { c.showPreview = !c.showPreview; refresh(); })
                .bounds(left + w + gap, y, w, 20).build());
        humanBtn = addRenderableWidget(Button.builder(Component.empty(), b -> {
                    c.humanize = c.humanize >= 100 ? 0 : c.humanize + 10;
                    refresh();
                })
                .bounds(left + 2 * (w + gap), y, w, 20).build());

        y = y0 + 157;
        openKeyBtn = addRenderableWidget(Button.builder(Component.empty(), b -> beginRebind(SmartMinerMod.OPEN_KEY, openKeyBtn))
                .bounds(left, y, w, 20).build());
        toggleKeyBtn = addRenderableWidget(Button.builder(Component.empty(), b -> beginRebind(SmartMinerMod.TOGGLE_KEY, toggleKeyBtn))
                .bounds(left + w + gap, y, w, 20).build());

        y = y0 + 194;
        durabilityBox = new EditBox(this.font, left, y, w, 18, Component.literal("Durability"));
        durabilityBox.setFilter(s -> s.matches("\\d*"));
        durabilityBox.setMaxLength(5);
        durabilityBox.setValue(String.valueOf(c.minDurability));
        addRenderableWidget(durabilityBox);

        stuckBox = new EditBox(this.font, left + w + gap, y, w, 18, Component.literal("Patience"));
        stuckBox.setFilter(s -> s.matches("\\d*\\.?\\d*"));
        stuckBox.setMaxLength(5);
        stuckBox.setValue(String.valueOf(c.stuckSeconds));
        addRenderableWidget(stuckBox);

        startBtn = addRenderableWidget(Button.builder(Component.empty(), b -> startStop())
                .bounds(left + 2 * (w + gap), y - 1, w, 20).build());

        refresh();
    }

    private void initBlur(int left, int y0) {
        Arrays.fill(coords, null);
        durabilityBox = null;
        stuckBox = null;
        MinerConfig c = MinerConfig.get();
        for (int i = 0; i < 4; i++) {
            final int level = i;
            blurBtns[i] = addRenderableWidget(Button.builder(Component.empty(), b -> {
                        c.motionBlur = level;
                        c.save();
                        refreshBlur();
                    })
                    .bounds(left + i * 77, y0 + 32, 74, 22).build());
        }
        refreshBlur();
    }

    private void refresh() {
        if (tab != 0 || placeBtn == null) return;
        MinerConfig c = MinerConfig.get();
        placeBtn.setMessage(Component.literal("Place blocks: " + onOff(c.placeBlocks)));
        detectBtn.setMessage(Component.literal("Auto-detect: " + onOff(c.autoDetect)));
        autoStartBtn.setMessage(Component.literal("Auto-start: " + onOff(c.autoStart)));
        linesBtn.setMessage(Component.literal("Area outline: " + onOff(c.showLines)));
        previewBtn.setMessage(Component.literal("Route preview: " + onOff(c.showPreview)));
        humanBtn.setMessage(Component.literal("Randomness: " + c.humanize + "%"));
        openKeyBtn.setMessage(Component.literal("Menu key: ").append(SmartMinerMod.OPEN_KEY.getTranslatedKeyMessage()));
        toggleKeyBtn.setMessage(Component.literal("Start key: ").append(SmartMinerMod.TOGGLE_KEY.getTranslatedKeyMessage()));
        startBtn.setMessage(Component.literal(SmartMinerMod.MINER.running ? "§c§lSTOP" : "§a§lSTART"));
    }

    private void refreshBlur() {
        int cur = MinerConfig.get().motionBlur;
        for (int i = 0; i < 4; i++) {
            blurBtns[i].setMessage(Component.literal(i == cur ? "§b§l" + BLUR_NAMES[i] : BLUR_NAMES[i]));
        }
    }

    private static String onOff(boolean b) { return b ? "§aON" : "§cOFF"; }

    // ------------------------------------------------------------------ actions

    private void setPos(int offset) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        BlockPos p = mc.player.blockPosition().below();
        coords[offset].setValue(String.valueOf(p.getX()));
        coords[offset + 1].setValue(String.valueOf(p.getY()));
        coords[offset + 2].setValue(String.valueOf(p.getZ()));
    }

    private void useSchematic() {
        Minecraft mc = Minecraft.getInstance();
        int[] b = Litematica.enclosing();
        if (b == null) {
            Miner.msg(mc, Litematica.present()
                    ? "§cNo schematic placement found in Litematica."
                    : "§cLitematica isn't installed - enter coords manually.");
            return;
        }
        for (int i = 0; i < 6; i++) coords[i].setValue(String.valueOf(b[i]));
        Miner.msg(mc, "§aArea set from schematic.");
    }

    private void beginRebind(KeyMapping key, Button btn) {
        rebinding = key;
        btn.setMessage(Component.literal("> press a key <"));
    }

    private void apply() {
        if (coords[0] == null || durabilityBox == null || stuckBox == null) return;
        MinerConfig c = MinerConfig.get();
        c.x1 = parse(coords[0], c.x1); c.y1 = parse(coords[1], c.y1); c.z1 = parse(coords[2], c.z1);
        c.x2 = parse(coords[3], c.x2); c.y2 = parse(coords[4], c.y2); c.z2 = parse(coords[5], c.z2);
        c.hasArea = true;
        c.minDurability = Math.max(0, parse(durabilityBox, c.minDurability));
        try { c.stuckSeconds = Math.max(1.0, Double.parseDouble(stuckBox.getValue())); } catch (Exception ignored) {}
        c.save();
    }

    private static int parse(EditBox b, int def) {
        try { return Integer.parseInt(b.getValue().trim()); } catch (Exception e) { return def; }
    }

    private void startStop() {
        Minecraft mc = Minecraft.getInstance();
        apply();
        if (SmartMinerMod.MINER.running) {
            SmartMinerMod.MINER.stop(mc, "Stopped.");
            refresh();
        } else {
            onClose();
            SmartMinerMod.MINER.start(mc);
        }
    }

    private boolean typing() {
        for (EditBox e : coords) if (e != null && e.isFocused()) return true;
        return (durabilityBox != null && durabilityBox.isFocused()) || (stuckBox != null && stuckBox.isFocused());
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (rebinding != null) {
            Minecraft mc = Minecraft.getInstance();
            InputConstants.Key key = event.key() == GLFW.GLFW_KEY_ESCAPE
                    ? InputConstants.UNKNOWN
                    : InputConstants.Type.KEYSYM.getOrCreate(event.key());
            rebinding.setKey(key);
            KeyMapping.resetMapping();
            mc.options.save();
            rebinding = null;
            refresh();
            return true;
        }
        // right shift closes the menu again (ignore the first moment so key-repeat can't close it)
        if (event.key() == GLFW.GLFW_KEY_RIGHT_SHIFT && !typing()
                && System.currentTimeMillis() - openedAt > 400) {
            onClose();
            return true;
        }
        return super.keyPressed(event);
    }

    // ------------------------------------------------------------------ drawing

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float delta) {
        super.renderBackground(g, mouseX, mouseY, delta);
        g.fill(px - 1, py - 1, px + PW + 1, py + PH + 1, BORDER);
        g.fill(px, py, px + PW, py + PH, BG);
        g.fill(px, py, px + PW, py + 24, BAR);
        g.fill(px, py + 24, px + PW, py + 26, ACCENT);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        super.render(g, mouseX, mouseY, delta);
        int left = px + 12;
        boolean running = SmartMinerMod.MINER.running;

        g.drawString(this.font, "§lSMART MINER", left, py + 8, ACCENT);
        String st = running ? "● MINING" : "● IDLE";
        g.drawString(this.font, st, px + PW - 12 - this.font.width(st), py + 8, running ? GREEN : DIM);

        int ux = tab == 0 ? left : left + 155;
        // Blue underline makes the active top-row section obvious.
        g.fill(ux, py + 54, ux + 151, py + 57, ACCENT);

        int y0 = py + 64;
        if (tab == 0) {
            g.drawString(this.font, "CORNER 1  (X / Y / Z)", left, y0, DIM);
            g.drawString(this.font, "CORNER 2  (X / Y / Z)", left, y0 + 34, DIM);
            g.drawString(this.font, "OPTIONS", left, y0 + 98, ACCENT);
            g.drawString(this.font, "SAFETY", left, y0 + 172, ACCENT);
            g.drawString(this.font, "Stop at durability left", left, y0 + 183, DIM);
            g.drawString(this.font, "Patience (sec)", left + 103, y0 + 183, DIM);
        } else {
            int cur = MinerConfig.get().motionBlur;
            g.drawString(this.font, "MOTION BLUR", left, y0, ACCENT);
            g.drawString(this.font, "Pick a level. Saved automatically.", left, y0 + 14, DIM);
            g.drawString(this.font, BLUR_INFO[cur], left, y0 + 64, WHITE);
            g.drawString(this.font, "3 blue levels: Low  |  Medium  |  High", left, y0 + 84, DIM);
            g.drawString(this.font, "Visual blur is a UI setting only right now.", left, y0 + 112, 0xFFFFC857);
        }

        String hint = SmartMinerMod.OPEN_KEY.getTranslatedKeyMessage().getString() + " menu   |   "
                + SmartMinerMod.TOGGLE_KEY.getTranslatedKeyMessage().getString() + " start/stop   |   ESC close";
        g.drawCenteredString(this.font, hint, px + PW / 2, py + PH - 13, DIM);
    }

    @Override
    public void removed() {
        apply();
    }
}
