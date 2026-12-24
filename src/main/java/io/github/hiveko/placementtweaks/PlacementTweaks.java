package io.github.hiveko.placementtweaks;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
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
    public KeyMapping keyBindingFastBreaking;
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

        var category = new KeyMapping.Category(Identifier.fromNamespaceAndPath("placement-tweaks", "keybinding/category"));
        keyBindingToggle = KeyMappingHelper.registerKeyMapping(new KeyMapping("placement-tweaks.keybinding.toggle",
                InputConstants.Type.KEYBOARD, InputConstants.UNKNOWN.getValue(), category));
        keyBindingFastBreaking = KeyMappingHelper.registerKeyMapping(new KeyMapping("placement-tweaks.keybinding.fastBreaking",
                InputConstants.Type.KEYBOARD, InputConstants.UNKNOWN.getValue(), category));

        ClientTickEvents.END_CLIENT_TICK.register(PlacementFeature::keybindToggle);

        LOGGER.info("Placement Tweaks initialized.");
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = Path.of("config", "placement-tweaks.json");
    /** Reacharound, which this mod grew out of. Its settings are taken over at the first start. */
    private static final Path OLD_FILE = Path.of("config", "reacharound.json");

    /**
     * Never leaves the settings empty and never stops the game: a file that is cut off, empty or holds a wrong value is
     * kept under another name and replaced with the defaults.
     */
    public void loadConfig() {
        try {
            boolean first = !Files.exists(FILE);
            config = read(first ? OLD_FILE : FILE);
            if (config != null && !first) return;
            if (!first) {
                Path aside = FILE.resolveSibling(FILE.getFileName() + ".damaged");
                Files.move(FILE, aside, StandardCopyOption.REPLACE_EXISTING);
                LOGGER.warn("The settings file could not be understood. It is kept as {}, and the defaults are used.", aside);
            }
        } catch (IOException e) {
            // The file may be fine and only locked. Leave it alone.
            LOGGER.warn("Could not read the settings, using the defaults for now", e);
            config = new PlacementTweaksConfig();
            return;
        }
        if (config == null) config = new PlacementTweaksConfig();
        saveConfig();
    }

    /** The settings in the file, or null when there is no such file or its content is damaged. */
    private static PlacementTweaksConfig read(Path file) throws IOException {
        if (!Files.isRegularFile(file)) return null;
        String text = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
        try {
            PlacementTweaksConfig read = GSON.fromJson(text, PlacementTweaksConfig.class);
            if (read != null) read.fillGaps();
            return read;
        } catch (JsonParseException e) {
            LOGGER.warn("Damaged settings in {}: {}", file, e.getMessage());
            return null;
        }
    }

    /** Writes a new file first and then swaps it in, so a crash while saving cannot leave half a file. */
    public void saveConfig() {
        Path part = FILE.resolveSibling(FILE.getFileName() + ".new");
        try {
            Files.createDirectories(FILE.getParent());
            Files.writeString(part, GSON.toJson(config), StandardCharsets.UTF_8);
            try {
                Files.move(part, FILE, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(part, FILE, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            LOGGER.warn("Could not save the settings", e);
        }
    }
}
