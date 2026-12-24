package io.github.hiveko.placementtweaks.client.integrations;

import io.github.hiveko.placementtweaks.PlacementTweaks;
import java.lang.reflect.Field;
import net.fabricmc.loader.api.FabricLoader;

/** ABP Reborn 1.4.11 resets its use suppression when its placement switch is off. */
public final class AccuratePlacement {
    private static final boolean PRESENT = FabricLoader.getInstance().isModLoaded("accurateblockplacement");
    private static Field enabled;
    private static boolean failed;

    private AccuratePlacement() {}

    public static boolean busy() {
        if (!PRESENT) return false;
        if (failed) return true;
        try {
            if (enabled == null) {
                enabled = Class.forName("net.clayborn.accurateblockplacement.AccurateBlockPlacementMod")
                        .getField("isAccurateBlockPlacementEnabled");
            }
            return enabled.getBoolean(null);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError problem) {
            failed = true;
            PlacementTweaks.LOGGER.warn("Cannot read Accurate Block Placement mode. Suspending held rows.", problem);
            return true;
        }
    }
}
