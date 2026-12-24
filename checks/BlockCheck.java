package io.github.hiveko.placementtweaks.client.feature;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.PatchedDataComponentMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;

/** Exercise the game's placement rules without a client session or a save, as in the v1 probe. */
public final class BlockCheck {
    private static int count;

    static final class TestWorld extends ClientLevel {
        TestWorld() { super(null, null, null, null, 0, 0, null, 0); }
        BlockState previous;
        BlockState fill = null;
        public BlockState getBlockState(BlockPos p) {
            return p.equals(BlockPos.ZERO) ? previous : fill != null ? fill : Blocks.AIR.defaultBlockState();
        }
        public FluidState getFluidState(BlockPos p) { return getBlockState(p).getFluidState(); }
    }

    static final class Placement extends BlockPlaceContext {
        Placement(TestWorld world, Block block, BlockHitResult hit) {
            super(world, null, InteractionHand.MAIN_HAND, stack(block), hit);
        }
        // This isolated bootstrap has no loaded data packs to bind the normal item components.
        static ItemStack stack(Block block) {
            try {
                var ctor = ItemStack.class.getDeclaredConstructor(Holder.class, int.class, PatchedDataComponentMap.class);
                ctor.setAccessible(true);
                return ctor.newInstance(BuiltInRegistries.ITEM.wrapAsHolder(block.asItem()), 1,
                        new PatchedDataComponentMap(DataComponentMap.EMPTY));
            } catch (ReflectiveOperationException error) {
                throw new AssertionError(error);
            }
        }
        public Direction getHorizontalDirection() { return Direction.NORTH; }
    }

    private static void check(boolean ok, String name) {
        if (!ok) throw new AssertionError(name);
        count++;
    }

    private static void repeat(TestWorld world, BlockState first, Direction face) {
        world.fill = null;
        world.previous = first;
        Block block = first.getBlock();
        check(block.asItem().getClass() == BlockItem.class, "ordinary block item " + block);
        check(!first.hasBlockEntity(), "block entity excluded " + block);
        var target = RepeatTarget.from(first, face);
        if (block == Blocks.LOOM || block == Blocks.NOTE_BLOCK || block == Blocks.CRAFTING_TABLE)
            check(target.onSupport(world, BlockPos.ZERO, Direction.EAST) == null, "never use interactive support");
        for (Direction dir : Direction.values()) {
            var next = BlockPos.ZERO.relative(dir);
            var hit = target.hit(next, dir);
            check(world.getBlockState(hit.getBlockPos()).isAir(), "avoid activating support " + block);
            var ctx = new Placement(world, block, hit);
            check(ctx.canPlace() && ctx.getClickedPos().equals(next), "destination " + block);
            var state = block.getStateForPlacement(ctx);
            check(target.accepts(next, ctx, state), "axis or half " + block + " " + dir);
            check(!target.accepts(BlockPos.ZERO, ctx, state), "refuse wrong cell");
            check(!target.accepts(next, ctx, null), "refuse invalid state");
            if (block == Blocks.STONE_SLAB) {
                check(!target.accepts(next, ctx, state.setValue(BlockStateProperties.SLAB_TYPE, SlabType.DOUBLE)),
                        "no automatic doubles");
            }
        }
    }

    public static void main(String[] args) throws Exception {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        // Allocate a test double with no network or renderer. Only the two reads above are supported.
        var unsafe = Class.forName("sun.misc.Unsafe");
        var field = unsafe.getDeclaredField("theUnsafe");
        field.setAccessible(true);
        var world = (TestWorld) unsafe.getMethod("allocateInstance", Class.class).invoke(field.get(null), TestWorld.class);
        for (var half : new SlabType[]{SlabType.TOP, SlabType.BOTTOM}) {
            repeat(world, Blocks.STONE_SLAB.defaultBlockState().setValue(BlockStateProperties.SLAB_TYPE, half), Direction.NORTH);
        }
        for (Direction face : Direction.values()) {
            repeat(world, Blocks.OAK_LOG.defaultBlockState().setValue(BlockStateProperties.AXIS, face.getAxis()), face);
            repeat(world, Blocks.QUARTZ_PILLAR.defaultBlockState().setValue(BlockStateProperties.AXIS, face.getAxis()), face);
        }
        for (Block block : new Block[]{Blocks.CRAFTING_TABLE, Blocks.LOOM, Blocks.NOTE_BLOCK, Blocks.STONE}) {
            check(block.defaultBlockState().isCollisionShapeFullBlock(world, BlockPos.ZERO), "full cube " + block);
            BlockState first = block.defaultBlockState();
            if (block == Blocks.LOOM) {
                first = first.setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH);
                check(!RepeatTarget.from(first, Direction.UP).matches(first.setValue(
                        BlockStateProperties.HORIZONTAL_FACING, Direction.EAST)), "loom turn rejected");
            }
            repeat(world, first, Direction.UP);
        }
        var stack = Placement.stack(Blocks.STONE);
        var item = (BlockItem) stack.getItem();
        for (var hand : InteractionHand.values()) for (boolean allowed : new boolean[]{true, false}) {
            check(ContinuousPlacement.sameStack(hand, item, stack, 2, 2, allowed)
                    == (allowed || hand == InteractionHand.MAIN_HAND), "keep the hand which succeeded");
            check(!ContinuousPlacement.sameStack(hand, item, stack, 2, 3, allowed), "new slot");
            check(!ContinuousPlacement.sameStack(hand, item, ItemStack.EMPTY, 2, 2, allowed), "exhausted stack");
        }
        for (Block block : new Block[]{Blocks.OBSERVER, Blocks.PISTON, Blocks.GLAZED_TERRACOTTA.white()}) {
            var state = block.defaultBlockState();
            var prop = block == Blocks.GLAZED_TERRACOTTA.white() ? BlockStateProperties.HORIZONTAL_FACING : BlockStateProperties.FACING;
            check(!RepeatTarget.from(state, Direction.UP).matches(state.setValue(prop, state.getValue(prop).getOpposite())),
                    "refuse changed facing " + block);
        }
        for (Block fill : new Block[]{Blocks.WATER, Blocks.SHORT_GRASS, Blocks.AIR}) {
            world.fill = fill.defaultBlockState();
            check(world.fill.canBeReplaced(), "eligible " + fill);
            for (Block block : new Block[]{Blocks.STONE, Blocks.STONE_SLAB}) {
                for (SlabType half : new SlabType[]{SlabType.TOP, SlabType.BOTTOM}) {
                    world.previous = block.defaultBlockState();
                    if (block == Blocks.STONE_SLAB) world.previous = world.previous.setValue(BlockStateProperties.SLAB_TYPE, half);
                    var plan = RepeatTarget.from(world.previous, Direction.NORTH);
                    for (Direction side : Direction.Plane.HORIZONTAL) {
                        var hit = plan.onSupport(world, BlockPos.ZERO, side);
                        check(hit != null && hit.getBlockPos().equals(BlockPos.ZERO), "support click");
                        var ctx = new Placement(world, block, hit);
                        var state = block.getStateForPlacement(ctx);
                        check(ctx.canPlace() && plan.accepts(BlockPos.ZERO.relative(side), ctx, state), "row through " + fill);
                        if (block == Blocks.STONE_SLAB) check(state.getValue(BlockStateProperties.WATERLOGGED)
                                == (fill == Blocks.WATER), "slab waterlogging");
                    }
                }
            }
        }
        world.fill = null;
        for (SlabType half : SlabType.values()) {
            var slab = Blocks.STONE_SLAB;
            world.previous = slab.defaultBlockState().setValue(BlockStateProperties.SLAB_TYPE, half);
            var expected = RepeatTarget.from(world.previous, Direction.UP).upward();
            boolean merge = half == SlabType.BOTTOM;
            var hit = merge ? new BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(BlockPos.ZERO),
                    Direction.UP, BlockPos.ZERO, false) : expected.onSupport(world, BlockPos.ZERO, Direction.UP);
            var ctx = new Placement(world, slab, hit);
            check(ctx.canPlace() && expected.accepts(merge ? BlockPos.ZERO : BlockPos.ZERO.above(),
                    ctx, slab.getStateForPlacement(ctx)), "gapless pillar " + half);
        }
        var kinds = new Block[]{Blocks.GRASS_BLOCK, Blocks.SAND, Blocks.GRAVEL, Blocks.GLASS,
                Blocks.OAK_LEAVES, Blocks.ICE, Blocks.IRON_ORE, Blocks.NETHERRACK, Blocks.COPPER_BLOCK.asList().getFirst()};
        for (Block block : kinds) {
            world.previous = block.defaultBlockState();
            var plan = RepeatTarget.from(Blocks.STONE.defaultBlockState(), Direction.UP);
            for (var dir : Direction.values()) {
                var hit = plan.onSupport(world, BlockPos.ZERO, dir);
                check(hit != null && hit.getBlockPos().equals(BlockPos.ZERO), "support " + block + dir);
                var ctx = new Placement(world, Blocks.STONE, hit);
                check(ctx.canPlace() && plan.accepts(BlockPos.ZERO.relative(dir), ctx,
                        Blocks.STONE.getStateForPlacement(ctx)), "place against " + block + dir);
            }
        }
        for (Block block : new Block[]{Blocks.CHEST, Blocks.BARREL, Blocks.FURNACE, Blocks.CRAFTING_TABLE,
                Blocks.NOTE_BLOCK, Blocks.LOOM, Blocks.LEVER, Blocks.AIR, Blocks.WATER, Blocks.SHORT_GRASS}) {
            world.previous = block.defaultBlockState();
            check(!RepeatTarget.inert(world, BlockPos.ZERO, world.previous), "avoid use " + block);
        }
        for (SlabType half : new SlabType[]{SlabType.BOTTOM, SlabType.TOP, null}) {
            var block = half == null ? Blocks.STONE : Blocks.STONE_SLAB;
            world.previous = half == null ? block.defaultBlockState()
                    : block.defaultBlockState().setValue(BlockStateProperties.SLAB_TYPE, half);
            var direct = new Placement(world, block, new BlockHitResult(
                    net.minecraft.world.phys.Vec3.atCenterOf(BlockPos.ZERO), Direction.UP, BlockPos.ZERO, false));
            if (half == SlabType.BOTTOM)
                check(direct.replacingClickedOnBlock() && direct.getClickedPos().equals(BlockPos.ZERO), "vanilla wants a double");
            var east = BlockPos.ZERO.east();
            var row = new RowPath(east, net.minecraft.world.phys.Vec3.ZERO, net.minecraft.world.phys.Vec3.ZERO);
            var feet = new net.minecraft.world.phys.Vec3(1.1, 0, 0);
            var view = new net.minecraft.world.phys.Vec3(-1, 0, 0);
            var grid = new RowPath.Surface() {
                public boolean inRange(BlockPos p) { return p.distManhattan(east) <= 4; }
                public boolean replaceable(BlockPos p) { return !p.equals(east) && world.getBlockState(p).canBeReplaced(); }
                public boolean step(BlockPos p, Direction side) {
                    check(p.equals(east.east()) && side == Direction.EAST, "no backfill " + half);
                    return true;
                }
            };
            check(!row.trySweep(grid, feet, view, direct.getClickedPos(), Direction.UP,
                    direct.replacingClickedOnBlock(), true), "look back at earlier block " + half);
            row.flight(grid, feet, view, half != null);
            check(row.last.equals(east.east()), "flight continues " + half);
        }
        System.out.println("PASS " + count + " block assertions");
    }
}
