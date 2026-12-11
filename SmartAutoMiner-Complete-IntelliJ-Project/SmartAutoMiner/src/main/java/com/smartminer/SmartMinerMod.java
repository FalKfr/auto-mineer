package com.smartminer;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.Identifier;
import org.lwjgl.glfw.GLFW;

public class SmartMinerMod implements ClientModInitializer {
    public static KeyMapping OPEN_KEY;
    public static KeyMapping TOGGLE_KEY;
    public static final Miner MINER = new Miner();

    @Override
    public void onInitializeClient() {
        MinerConfig.load();

        KeyMapping.Category category =
                KeyMapping.Category.register(Identifier.fromNamespaceAndPath("smartminer", "main"));

        OPEN_KEY = KeyBindingHelper.registerKeyBinding(
                new KeyMapping("key.smartminer.open", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_RIGHT_SHIFT, category));
        TOGGLE_KEY = KeyBindingHelper.registerKeyBinding(
                new KeyMapping("key.smartminer.toggle", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_J, category));

        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            while (OPEN_KEY.consumeClick()) {
                if (mc.screen == null && mc.player != null) mc.setScreen(new MinerScreen());
            }
            while (TOGGLE_KEY.consumeClick()) {
                if (mc.player != null) MINER.toggle(mc);
            }
            MINER.tick(mc);
            MINER.updatePreview(mc);
            Visuals.tick(mc);
        });

        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> MINER.running = false);
    }
}
