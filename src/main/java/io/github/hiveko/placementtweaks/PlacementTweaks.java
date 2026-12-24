package io.github.hiveko.placementtweaks;

import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.mojang.blaze3d.platform.InputConstants;
import io.github.hiveko.placementtweaks.client.feature.PlacementFeature;
import io.github.hiveko.placementtweaks.client.gui.Hud;
import io.github.hiveko.placementtweaks.client.gui.Overlay;
import io.github.hiveko.placementtweaks.config.PlacementTweaksConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

public class PlacementTweaks implements ClientModInitializer {
    public static final Logger LOGGER = LoggerFactory.getLogger("placement-tweaks");
    private static PlacementTweaks instance;
    public KeyMapping keyBindingToggle;
    public PlacementTweaksConfig config;

    public static PlacementTweaks getInstance() {
        return instance;
    }

    @Override
    public void onInitializeClient() {
        LOGGER.info("Placement Tweaks initializing.");
        loadConfig();
        instance = this;

        Minecraft client = Minecraft.getInstance();
        Hud hud = new Hud(client, this.config);
        Overlay overlay = new Overlay(client, this.config);

        ClientTickEvents.END_CLIENT_TICK.register(PlacementFeature::tick);

        UseItemCallback.EVENT.register(PlacementFeature::useItem);

        HudElementRegistry.attachElementAfter(
                VanillaHudElements.CROSSHAIR,
                Identifier.fromNamespaceAndPath("placement-tweaks", "placement_indicator"),
                hud::extractRenderState
        );

        LevelRenderEvents.COLLECT_SUBMITS.register(overlay::render);

        keyBindingToggle = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "placement-tweaks.keybinding.toggle",
                InputConstants.Type.KEYBOARD,
                InputConstants.UNKNOWN.getValue(),
                new KeyMapping.Category(Identifier.fromNamespaceAndPath("placement-tweaks", "keybinding/category"))
        ));

        ClientTickEvents.END_CLIENT_TICK.register(PlacementFeature::keybindToggle);

        LOGGER.info("Placement Tweaks initialized.");
    }

    public void loadConfig() {
        File file = new File("./config/placement-tweaks.json");
        // The first start takes over the settings of Reacharound, which this mod grew out of.
        boolean takeOver = !file.exists() && new File("./config/reacharound.json").exists();
        if (takeOver) file = new File("./config/reacharound.json");
        Gson gson = new Gson();
        if (file.exists()) {
            try {
                FileReader fileReader = new FileReader(file, StandardCharsets.UTF_8);
                config = gson.fromJson(fileReader, PlacementTweaksConfig.class);
                fileReader.close();
                if (takeOver) saveConfig();
            } catch (IOException e) {
                LOGGER.warn("Could not load the Placement Tweaks settings: {}", e.getLocalizedMessage());
            }
        } else {
            config = new PlacementTweaksConfig();
            saveConfig();
        }
    }

    public void saveConfig() {
        Gson gson = new GsonBuilder().setPrettyPrinting().create();
        File file = new File("./config/placement-tweaks.json");
        if (!file.getParentFile().exists()) {
            if (file.getParentFile().mkdir()) {
                LOGGER.info("Created config directory.");
            } else {
                LOGGER.warn("Could not create config directory.");
            }
        }
        try {
            FileWriter fileWriter = new FileWriter(file, StandardCharsets.UTF_8);
            fileWriter.write(gson.toJson(config));
            fileWriter.close();
        } catch (IOException e) {
            LOGGER.warn("Could not save the Placement Tweaks settings: {}", e.getLocalizedMessage());
        }
    }
}
