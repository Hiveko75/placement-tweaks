package io.github.hiveko.placementtweaks.client.integrations;

import io.github.hiveko.placementtweaks.PlacementTweaks;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.fabricmc.loader.api.FabricLoader;

/** Optional Axiom 6.2.1 integration. Resolve once, query live capabilities including server permissions. */
public final class AxiomPlacement {
    private static final String PACKAGE = "com.moulberry.axiom.capabilities.";
    private static final String[] MODES = {"FAST_PLACE", "ANGEL_PLACEMENT", "REPLACE_MODE", "TINKER", "FORCE_PLACE", "INFINITE_REACH"};
    private static final boolean PRESENT = FabricLoader.getInstance().isModLoaded("axiom");
    private static MethodHandle[] checks;
    private static MethodHandle menu;
    private static boolean failed;

    private AxiomPlacement() {}

    private static MethodHandle[] resolve() throws ReflectiveOperationException {
        var lookup = MethodHandles.publicLookup();
        var bool = MethodType.methodType(boolean.class);
        Class<?> capability = Class.forName(PACKAGE + "Capability");
        var enabled = lookup.findVirtual(capability, "isEnabled", bool);
        var handles = new MethodHandle[MODES.length + 1];
        for (int i = 0; i < MODES.length; i++) {
            handles[i] = enabled.bindTo(capability.getField(MODES[i]).get(null));
        }
        handles[MODES.length] = lookup.findStatic(Class.forName(PACKAGE + "BuildSymmetry"), "isActive", bool);
        return handles;
    }

    // This overlay is independent of Gui.screen(). Toggle Use ignores the
    // setDown(false) that Axiom sends when opening it.
    public static boolean menuOpen() {
        if (!PRESENT || failed) return false;
        try {
            if (menu == null) {
                var lookup = MethodHandles.publicLookup();
                var type = Class.forName("com.moulberry.axiom.ContextMenuManager");
                var instance = lookup.findStatic(type, "getInstance", MethodType.methodType(type)).invoke();
                menu = lookup.findVirtual(type, "isActive", MethodType.methodType(boolean.class)).bindTo(instance);
            }
            return (boolean) menu.invokeExact();
        } catch (Throwable problem) {
            report(problem);
            return false;
        }
    }

    /** Client thread only. If Axiom changes its API, yield to it and report once. */
    public static boolean busy() {
        if (!PRESENT) return false;
        if (menuOpen() || failed) return true;
        try {
            if (checks == null) checks = resolve();
            for (var check : checks) if ((boolean) check.invokeExact()) return true;
            return false;
        } catch (Throwable problem) {
            report(problem);
            return true;
        }
    }

    private static void report(Throwable problem) {
        if (problem instanceof Error error && !(error instanceof LinkageError)) throw error;
        failed = true;
        PlacementTweaks.LOGGER.warn("Cannot read Axiom placement modes. Suspending placement.", problem);
    }
}
