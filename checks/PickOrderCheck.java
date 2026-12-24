package io.github.hiveko.placementtweaks.client.mixin;

import com.llamalad7.mixinextras.MixinExtrasBootstrap;
import java.io.*;
import java.nio.file.Path;
import java.util.*;
import java.util.jar.Manifest;
import net.fabricmc.api.EnvType;
import net.fabricmc.loader.impl.launch.FabricLauncherBase;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.*;
import org.spongepowered.asm.launch.MixinBootstrap;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.transformer.IMixinTransformer;

/** Source-file test. Supply the two real mixins to Fabric's Mixin service.
 * Inspect the transformed bytes only. Never define or execute the transformed class. */
public final class PickOrderCheck extends FabricLauncherBase {
    private static final String MC = "net.minecraft.client.Minecraft";
    public EnvType getEnvironmentType() { return EnvType.CLIENT; }
    public String getEntrypoint() { return MC; }
    public boolean isClassLoaded(String name) { return false; }
    public List<Path> getClassPath() { return List.of(); }
    public ClassLoader getTargetClassLoader() { return PickOrderCheck.class.getClassLoader(); }
    public InputStream getResourceAsStream(String name) { return getTargetClassLoader().getResourceAsStream(name); }
    public byte[] getClassByteArray(String name, boolean transform) throws IOException {
        try (InputStream in = getResourceAsStream(name.replace('.', '/') + ".class")) {
            return in == null ? null : in.readAllBytes();
        }
    }
    public Class<?> loadIntoTarget(String name) throws ClassNotFoundException {
        return Class.forName(name, false, getTargetClassLoader());
    }
    public Manifest getManifest(Path path) { return null; }
    public void addToClassPath(Path path, String... prefixes) { throw new UnsupportedOperationException(); }
    public void setAllowedPrefixes(Path path, String... prefixes) { throw new UnsupportedOperationException(); }
    public void setValidParentClassPath(Collection<Path> paths) { throw new UnsupportedOperationException(); }

    public static void main(String[] args) throws Exception {
        PickOrderCheck env = new PickOrderCheck();
        setProperties(new HashMap<>());
        // Request the source launcher's in-memory copy before Mixin scans it.
        if (env.getClassByteArray(HeldUseMixin.class.getName(), false) == null)
            throw new AssertionError("Missing source hook");
        MixinBootstrap.init();
        MixinExtrasBootstrap.init();
        boolean oursFirst = args[0].equals("ours");
        Mixins.addConfiguration(oursFirst ? "ours.json" : "other.json");
        Mixins.addConfiguration(oursFirst ? "other.json" : "ours.json");
        finishMixinBootstrapping();
        var transformer = (IMixinTransformer) MixinEnvironment.getCurrentEnvironment().getActiveTransformer();
        var out = new ClassNode();
        new ClassReader(transformer.transformClassBytes(MC, MC, env.getClassByteArray(MC, false))).accept(out, 0);
        MethodNode pick = out.methods.stream().filter(m -> m.name.equals("pick") && m.desc.equals("(F)V"))
                .findFirst().orElseThrow();
        List<String> calls = new ArrayList<>();
        int exits = 0;
        for (var insn : pick.instructions) {
            if (insn instanceof MethodInsnNode call) {
                if (call.name.contains("afterVanillaPick")) calls.add("Leawind");
                if (call.name.contains("placementtweaks$sample")) calls.add("Placement Tweaks");
            }
            if (insn.getOpcode() == org.objectweb.asm.Opcodes.RETURN) {
                if (!calls.equals(List.of("Leawind", "Placement Tweaks")))
                    throw new AssertionError("pick exit " + exits + " order " + calls);
                calls.clear();
                exits++;
            }
        }
        if (exits != 3 || !calls.isEmpty()) throw new AssertionError("Unexpected pick exits " + exits);
        System.out.println("PASS Leawind before Placement Tweaks at all three returns, " + args[0] + " registered first");
    }
}
