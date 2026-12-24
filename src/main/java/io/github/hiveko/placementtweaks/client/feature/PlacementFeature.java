package io.github.hiveko.placementtweaks.client.feature;

import io.github.hiveko.placementtweaks.PlacementTweaks;
import io.github.hiveko.placementtweaks.client.handler.PlacementRay;
import io.github.hiveko.placementtweaks.client.handler.RayTraceHandler;
import io.github.hiveko.placementtweaks.client.integrations.AxiomPlacement;
import io.github.hiveko.placementtweaks.config.PlacementTweaksConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

public class PlacementFeature {
    private static final Minecraft client = Minecraft.getInstance();
    private static final PlacementTweaksConfig config = PlacementTweaks.getInstance().config;
    public static int ticksDisplayed;
    private static volatile PlacementTarget currentTarget;

    public static PlacementTarget getCurrentTarget() {
        return currentTarget;
    }

    public record PlacementTarget(BlockPos pos, Direction dir, InteractionHand hand, SlabType half, boolean clear) {
        BlockPos support() { return pos.relative(dir.getOpposite()); }
    }

    public static boolean canPlace(LocalPlayer player) {
        PlacementTarget target = currentTarget;
        return player == client.player && target != null && target.clear();
    }

    private static PlacementTarget preview(LocalPlayer player, PlacementTarget target) {
        ItemStack stack = player.getItemInHand(target.hand());
        if (!(stack.getItem() instanceof BlockItem item)) return null;
        var context = new net.minecraft.world.item.context.BlockPlaceContext(player, target.hand(), stack, hit(player, target));
        BlockState state = item.getBlock() instanceof net.minecraft.world.level.block.SlabBlock
                ? item.getBlock().getStateForPlacement(context) : item.getBlock().defaultBlockState();
        SlabType half = state == null ? null : state.getValueOrElse(BlockStateProperties.SLAB_TYPE, null);
        boolean clear = state != null && context.canPlace()
                && player.level().isUnobstructed(state, context.getClickedPos(), CollisionContext.empty());
        return new PlacementTarget(context.getClickedPos().immutable(), target.dir(), target.hand(), half, clear);
    }

    public static boolean isVertical() {
        return currentTarget != null && currentTarget.dir().getAxis() == Direction.Axis.Y;
    }

    public static boolean canReachAround(Minecraft mc) {
        return config.enabled && currentTarget != null && mc.player != null && mc.level != null
                && mc.hitResult != null && mc.hitResult.getType() == HitResult.Type.MISS;
    }

    static boolean withinReach(LocalPlayer player, BlockPos pos) {
        Level world = player.level();
        return !world.isOutsideBuildHeight(pos) && world.getWorldBorder().isWithinBounds(pos)
                && player.isWithinBlockInteractionRange(pos, 0) && world.isLoaded(pos);
    }

    private static PlacementTarget find(LocalPlayer player, InteractionHand hand) {
        if (client.hitResult == null || client.hitResult.getType() != HitResult.Type.MISS
                || player.isSpectator() || client.getCameraEntity() != player
                || !(player.getItemInHand(hand).getItem() instanceof BlockItem)
                || (hand == InteractionHand.OFF_HAND && !config.offhand) || AxiomPlacement.busy()) return null;
        PlacementRay ray = PlacementRay.forPlayer(player, config.cameraAim);
        PlacementTarget target = find(player, hand, ray);
        if (target != null || ray == null || config.axis == 2 || trace(player, ray.start(), ray.delta()) != null) return target;
        // Further along an edge the view goes more along it than across it. Try the other direction too.
        Vec3 view = ray.delta();
        Direction across = ray.facing().getAxis() == Direction.Axis.X
                ? view.z > 0 ? Direction.SOUTH : Direction.NORTH : view.x > 0 ? Direction.EAST : Direction.WEST;
        return shifted(player, hand, ray, across);
    }

    // A horizontal bridge can turn. An upper or lower lip must keep its initial face.
    static PlacementTarget edge(LocalPlayer player, InteractionHand hand, PlacementRay ray, Direction vertical) {
        PlacementTarget candidate = find(player, hand, ray);
        if (candidate == null || candidate.hand() != hand) return null;
        if (vertical == null ? !candidate.dir().getAxis().isHorizontal() : candidate.dir() != vertical) return null;
        PlacementTarget checked = preview(player, candidate);
        return checked != null && checked.clear() && checked.pos().equals(candidate.pos()) ? checked : null;
    }

    private static PlacementTarget find(LocalPlayer player, InteractionHand hand, PlacementRay ray) {
        if (ray == null) return null;
        // A camera mod can report MISS for a real surface beyond interaction range.
        if (trace(player, ray.start(), ray.delta()) != null) return null;
        if (config.axis != 1) {
            Direction dir = ray.delta().y < 0 ? Direction.DOWN : Direction.UP;
            PlacementTarget vertical = shifted(player, hand, ray, dir);
            if (vertical != null) return vertical;
        }
        return config.axis == 2 ? null : shifted(player, hand, ray, ray.facing());
    }

    private static BlockHitResult trace(LocalPlayer player, Vec3 start, Vec3 ray) {
        HitResult result = RayTraceHandler.rayTrace(player, player.level(), start, ray,
                ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE);
        return result instanceof BlockHitResult hit && result.getType() == HitResult.Type.BLOCK ? hit : null;
    }

    private static PlacementTarget shifted(LocalPlayer player, InteractionHand hand, PlacementRay ray, Direction dir) {
        BlockHitResult hit = trace(player, ray.start().relative(dir, -0.5), ray.delta());
        if (hit == null || !withinReach(player, hit.getBlockPos())) return null;
        BlockPos pos = hit.getBlockPos().relative(dir);
        if (dir.getAxis() == Direction.Axis.Y && (pos.getY() - player.getY()) * dir.getStepY() <= 1) return null;
        if (!withinReach(player, pos) || !player.level().getBlockState(pos).canBeReplaced()) return null;
        var candidate = new PlacementTarget(pos, dir, hand, null, false);
        return hit(player, candidate) == null ? null : candidate;
    }

    private static BlockHitResult hit(LocalPlayer player, PlacementTarget target) {
        BlockState support = player.level().getBlockState(target.support());
        SlabType half = support.getValueOrElse(BlockStateProperties.SLAB_TYPE, null);
        Direction dir = target.dir();
        if (dir.getAxis().isHorizontal()) {
            if (RepeatTarget.inert(player.level(), target.support(), support)) return RepeatTarget.supportHit(target.support(), dir,
                    half == SlabType.TOP ? SlabType.TOP : SlabType.BOTTOM);
            if (!client.isLocalServer()) return null;
            Vec3 location = Vec3.atBottomCenterOf(target.pos()).add(0, half == SlabType.TOP ? 0.75 : 0.25, 0);
            return new BlockHitResult(location, dir.getOpposite(), target.pos(), false);
        }
        if (RepeatTarget.inert(player.level(), target.support(), support)) {
            if (dir == Direction.UP && half == SlabType.BOTTOM || dir == Direction.DOWN && half == SlabType.TOP)
                return new BlockHitResult(Vec3.atCenterOf(target.support()), dir, target.support(), false);
            return RepeatTarget.supportHit(target.support(), dir, null);
        }
        return client.isLocalServer() ? new BlockHitResult(Vec3.atCenterOf(target.pos()), dir, target.pos(), false) : null;
    }

    public static void tick(Minecraft mc) {
        ContinuousPlacement.endTick(mc);
        FastPlacement.endTick(mc);
        LocalPlayer player = mc.player;
        PlacementTarget next = null;
        if (config.enabled && player != null && mc.level != null && mc.gui.screen() == null) {
            InteractionHand hand = player.getMainHandItem().getItem() instanceof BlockItem
                    ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
            PlacementTarget raw = find(player, hand);
            if (raw != null) next = preview(player, raw);
        }
        currentTarget = next;
        ticksDisplayed = currentTarget == null ? 0 : Math.min(ticksDisplayed + 1, config.indicatorAnimationDuration);
    }

    public static InteractionResult useItem(Player player, Level world, InteractionHand hand) {
        if (!world.isClientSide() || !config.enabled || InteractionGuard.active()
                || player != client.player || client.gameMode == null)
            return InteractionResult.PASS;
        // Leawind refreshes the pick on interaction. Never apply the previous tick's HUD target.
        PlacementTarget target = find(client.player, hand);
        if (target == null) return InteractionResult.PASS;
        ItemStack stack = player.getItemInHand(hand);
        if (!place(client, hand, stack, hit(client.player, target))) return InteractionResult.PASS;
        ContinuousPlacement.bridge(target);
        return InteractionResult.SUCCESS;
    }

    static boolean place(Minecraft mc, InteractionHand hand, ItemStack stack, BlockHitResult hit) {
        int count = stack.getCount();
        InteractionResult result = mc.gameMode.useItemOn(mc.player, hand, hit);
        if (!result.consumesAction()) return false;
        mc.player.swing(hand, stack.getInteractAnimation(), false);
        if (!stack.isEmpty() && (stack.getCount() != count || mc.player.isCreative())) mc.player.itemUsed(hand);
        return true;
    }

    public static void keybindToggle(Minecraft client) {
        while (PlacementTweaks.getInstance().keyBindingFastBreaking.consumeClick()) {
            config.fastBreaking = !config.fastBreaking;
            announce(client, "placement-tweaks.message.fastBreaking", config.fastBreaking);
        }
        while (PlacementTweaks.getInstance().keyBindingToggle.consumeClick()) {
            config.enabled = !config.enabled;
            announce(client, "placement-tweaks.message", config.enabled);
        }
    }

    // Shown above the hotbar (action bar) instead of in chat
    private static void announce(Minecraft client, String key, boolean on) {
        if (client.player == null) return;
        Component state = Component.translatable(on ? "placement-tweaks.message.on" : "placement-tweaks.message.off")
                .withStyle(on ? ChatFormatting.GREEN : ChatFormatting.RED);
        client.player.sendOverlayMessage(Component.translatable(key, state).withStyle(ChatFormatting.GRAY));
    }

}
