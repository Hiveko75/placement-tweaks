package io.github.hiveko.placementtweaks.client.feature;

import io.github.hiveko.placementtweaks.PlacementTweaks;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/**
 * Client thread only. When a block reacts to a click (a door opens), the rest of that hold may only click the same
 * block again. Otherwise the held button clicks whatever comes into view behind the door.
 */
public final class InteractionGuard {
    // The first block that reacted to this hold, or null.
    private static BlockPos used;

    private InteractionGuard() {}

    /** Before each pick. A released key or a click not yet handled ends the old hold. */
    public static void beforePick(boolean down, int clicks) {
        if (!down || clicks > 0) used = null;
    }

    /** The block itself reacted, not the held item. */
    public static void interacted(BlockPos pos) {
        if (!PlacementTweaks.getInstance().config.enabled) return;
        // Another mod may click a second door within the same call. Keep the first.
        if (used == null) used = pos.immutable();
    }

    public static boolean active() {
        return used != null;
    }

    /** The game may still repeat on the same block, for example a held lever. */
    public static boolean blocks(Minecraft mc) {
        return used != null && mc.hitResult instanceof BlockHitResult hit
                && hit.getType() == HitResult.Type.BLOCK && !hit.getBlockPos().equals(used);
    }
}
