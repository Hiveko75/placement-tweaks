package io.github.hiveko.placementtweaks.client.feature;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Keep the first placement's half and axis. Never use an interactive support as the repeat click. */
record RepeatTarget(Direction face, SlabType half, Direction.Axis axis, Direction facing) {
    static RepeatTarget from(BlockState first, Direction face) {
        return new RepeatTarget(face, first.getValueOrElse(BlockStateProperties.SLAB_TYPE, null),
                first.getValueOrElse(BlockStateProperties.AXIS, null), facing(first));
    }

    private static Direction facing(BlockState state) {
        return state.getValueOrElse(BlockStateProperties.FACING,
                state.getValueOrElse(BlockStateProperties.HORIZONTAL_FACING, null));
    }

    RepeatTarget upward() {
        if (half == null) return this;
        return new RepeatTarget(Direction.UP, half == SlabType.BOTTOM ? SlabType.DOUBLE : SlabType.BOTTOM, axis, facing);
    }

    // Check once per block class, including inherited interactions. Never invoke
    // a handler to probe it, since even a client-side use can have side effects.
    private static final ClassValue<Boolean> PASSIVE = new ClassValue<>() {
        @Override protected Boolean computeValue(Class<?> type) {
            try {
                for (Class<?> c = type; c != BlockBehaviour.class; c = c.getSuperclass()) {
                    for (var method : c.getDeclaredMethods()) {
                        if (method.getName().equals("useItemOn") || method.getName().equals("useWithoutItem"))
                            return false;
                    }
                }
                return true;
            } catch (LinkageError | SecurityException unavailable) {
                return false;
            }
        }
    };

    static boolean inert(BlockGetter world, BlockPos pos, BlockState support) {
        return !support.hasBlockEntity() && !support.canBeReplaced()
                && (support.getBlock() instanceof SlabBlock || support.isCollisionShapeFullBlock(world, pos))
                && PASSIVE.get(support.getBlock().getClass());
    }

    static BlockHitResult supportHit(BlockPos support, Direction face, SlabType half) {
        double height = face.getAxis().isVertical() ? 0.5
                : half == SlabType.TOP ? 0.75 : half == SlabType.BOTTOM ? 0.25 : 0.5;
        Vec3 point = Vec3.atBottomCenterOf(support).add(0, height, 0).relative(face, 0.5);
        return new BlockHitResult(point, face, support, false);
    }

    BlockHitResult onSupport(BlockGetter world, BlockPos support, Direction side) {
        BlockState state = world.getBlockState(support);
        if (!inert(world, support, state) || axis != null && side.getAxis() != axis) return null;
        SlabType base = state.getValueOrElse(BlockStateProperties.SLAB_TYPE, null);
        if (side.getAxis().isHorizontal()) {
            if ((base == SlabType.TOP || base == SlabType.BOTTOM) && base != half) return null;
        } else {
            if (side == Direction.UP && (base == SlabType.BOTTOM || half == SlabType.TOP)) return null;
            if (side == Direction.DOWN && (base == SlabType.TOP || half == SlabType.BOTTOM)) return null;
        }
        return supportHit(support, side, half);
    }

    BlockHitResult hit(BlockPos destination, Direction step) {
        // Click inside the empty destination, like the fork's horizontal bridge. A slab's height
        // controls the half on a side hit. A pillar uses the original face even after a turn.
        Direction side = axis == null ? step : face;
        if (axis != null && side.getAxis() != axis) side = Direction.fromAxisAndDirection(axis, Direction.AxisDirection.POSITIVE);
        if (half != null && !side.getAxis().isHorizontal()) side = half == SlabType.TOP ? Direction.DOWN : Direction.UP;
        double height = half == null ? 0.5 : half == SlabType.TOP ? 0.75 : 0.25;
        return new BlockHitResult(Vec3.atBottomCenterOf(destination).add(0, height, 0), side, destination, false);
    }

    boolean matches(BlockState state) {
        return state.getValueOrElse(BlockStateProperties.SLAB_TYPE, null) == half
                && state.getValueOrElse(BlockStateProperties.AXIS, null) == axis && facing(state) == facing;
    }

    boolean accepts(BlockPos next, BlockPlaceContext ctx, BlockState predicted) {
        return predicted != null && next.equals(ctx.getClickedPos())
                && matches(predicted);
    }
}
