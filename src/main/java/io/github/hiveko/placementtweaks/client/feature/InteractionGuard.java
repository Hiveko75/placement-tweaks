package io.github.hiveko.placementtweaks.client.feature;

import io.github.hiveko.placementtweaks.PlacementTweaks;
import io.github.hiveko.placementtweaks.client.integrations.AxiomPlacement;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/**
 * Client thread only. When a block reacts to a click (a door opens), the rest of that hold may only click the same
 * block again. Otherwise the held button clicks whatever comes into view behind the door.
 */
public final class InteractionGuard {
    // The first block that reacted to this hold, or null.
    private static BlockPos used;
    // Clicks sent from inside a click, such as the one on the other half of a double door, belong to the first.
    private static int depth;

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
        if (used == null || mc.hitResult == null) return false;
        return switch (mc.hitResult.getType()) {
            case ENTITY -> true; // a villager or an item frame behind the door
            case BLOCK -> !((BlockHitResult) mc.hitResult).getBlockPos().equals(used);
            // Food and rockets may go on. Axiom's Angel Placement would put a block in the open doorway.
            case MISS -> AxiomPlacement.angel() && (mc.player.getMainHandItem().getItem() instanceof BlockItem
                    || mc.player.getOffhandItem().getItem() instanceof BlockItem);
        };
    }

    /**
     * Before a click on a block. Axiom's Fast Place sends several within one call, and the second goes through the door
     * that the first one opened. False means: leave this one out. Otherwise {@link #leaveClick} has to follow.
     */
    public static boolean enterClick(BlockPos pos) {
        if (depth == 0 && used != null && !pos.equals(used)) return false;
        depth++;
        return true;
    }

    public static void leaveClick() {
        depth--;
    }
}
