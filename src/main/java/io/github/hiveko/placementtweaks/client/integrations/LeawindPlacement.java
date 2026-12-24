package io.github.hiveko.placementtweaks.client.integrations;

import io.github.hiveko.placementtweaks.PlacementTweaks;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.fabricmc.loader.api.FabricLoader;

/** Same refresh as Leawind 3.0.3-beta's MinecraftInteractionMixin before startUseItem. */
public final class LeawindPlacement {
    private static final boolean PRESENT = FabricLoader.getInstance().isModLoaded("leawind_third_person");
    private static MethodHandle event;
    private static boolean failed;
    private LeawindPlacement() {}

    public static boolean prepare() {
        if (!PRESENT) return true;
        if (failed) return false;
        try {
            if (event == null) event = MethodHandles.publicLookup().findStatic(
                    Class.forName("io.github.leawind.thirdperson.internal.bridge.events.BeforeInteractionEvent"),
                    "emit", MethodType.methodType(void.class));
            event.invokeExact();
            return true;
        } catch (Throwable problem) {
            if (problem instanceof Error error && !(error instanceof LinkageError)) throw error;
            failed = true;
            PlacementTweaks.LOGGER.warn("Cannot refresh Leawind interaction. Yielding held placement.", problem);
            return false;
        }
    }
}
