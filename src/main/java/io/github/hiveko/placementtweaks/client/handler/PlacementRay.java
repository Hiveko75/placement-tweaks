package io.github.hiveko.placementtweaks.client.handler;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

// The camera may be several blocks behind the player. Keep only the usable part
// of its actual sightline. A ray from the eyes to a distant miss has parallax.
public record PlacementRay(Vec3 start, Vec3 delta, Direction facing) {
    private static final class Mods {
        static final boolean LEAWIND = FabricLoader.getInstance().isModLoaded("leawind_third_person");
    }

    // A changed hit distance on a detached camera is not a turn, even with camera aim off.
    public Vec3 gestureLook() {
        if (Mods.LEAWIND) {
            Camera camera = Minecraft.getInstance().gameRenderer.mainCamera();
            if (camera.isInitialized() && camera.isDetached()) return new Vec3(camera.forwardVector()).normalize();
        }
        return delta.normalize();
    }

    public static PlacementRay forPlayer(LocalPlayer player, boolean cameraAim) {
        Minecraft client = Minecraft.getInstance();
        Vec3 eye = player.getEyePosition();
        double range = player.blockInteractionRange();
        if (cameraAim && Mods.LEAWIND && client.options.getCameraType() == net.minecraft.client.CameraType.THIRD_PERSON_BACK) {
            Camera camera = client.gameRenderer.mainCamera();
            if (camera.isInitialized() && camera.isDetached()) {
                return cameraRay(eye, camera.position(), new Vec3(camera.forwardVector()).normalize(),
                        range, camera.yRot());
            }
        }
        Vec3 look = RayTraceHandler.aimDirection(player);
        return new PlacementRay(eye.add(look.scale(0.5)), look.scale(range - 0.5), facing(look, player.getYRot()));
    }

    public static PlacementRay cameraRay(Vec3 eye, Vec3 origin, Vec3 look, double range, float yaw) {
        double projection = eye.subtract(origin).dot(look);
        Vec3 closest = origin.add(look.scale(projection));
        double remaining = range * range - closest.distanceToSqr(eye);
        if (remaining <= 0) return null;
        double start = Math.max(0, projection);
        double length = projection + Math.sqrt(remaining) - start;
        if (length <= 0) return null;
        return new PlacementRay(origin.add(look.scale(start)), look.scale(length), facing(look, yaw));
    }

    private static Direction facing(Vec3 look, float fallbackYaw) {
        if (look.horizontalDistanceSqr() < 1e-5) return Direction.fromYRot(fallbackYaw);
        return Math.abs(look.x) > Math.abs(look.z)
                ? (look.x > 0 ? Direction.EAST : Direction.WEST)
                : (look.z > 0 ? Direction.SOUTH : Direction.NORTH);
    }
}
