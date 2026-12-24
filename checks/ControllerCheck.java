package io.github.hiveko.placementtweaks.client.feature;

import java.util.HashMap;
import net.minecraft.client.*;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Abilities;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

/** Drive the real held-input controller in a disposable JVM. No window, save, packets or game loop. */
public final class ControllerCheck {
    private static final InteractionHand MAIN = InteractionHand.MAIN_HAND;
    private static final BlockPos ORIGIN = BlockPos.ZERO;
    private static final Vec3 START = new Vec3(.5, 1, .5);
    private static int checks;
    private static Client client;
    private static Rider rider;
    private static World world;
    private static int clicks;
    private static BlockPos lastClicked;
    private static final java.util.List<BlockPos> order = new java.util.ArrayList<>();

    private static <T> T blank(Class<T> type) throws Exception {
        Class<?> unsafe = Class.forName("sun.misc.Unsafe");
        var field = unsafe.getDeclaredField("theUnsafe");
        field.setAccessible(true);
        return type.cast(unsafe.getMethod("allocateInstance", Class.class).invoke(field.get(null), type));
    }

    private static void set(Class<?> owner, Object instance, String name, Object value) throws Exception {
        var field = owner.getDeclaredField(name);
        field.setAccessible(true);
        field.set(instance, value);
    }

    private static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
        checks++;
    }

    static final class Client extends Minecraft {
        Client() { super(null); }
        public boolean isWindowActive() { return true; }
        public boolean isPaused() { return false; }
        boolean remote;
        public boolean isLocalServer() { return !remote; }
        public Entity getCameraEntity() { return player; }
    }

    static final class World extends ClientLevel implements PredictionSource {
        public int placementtweaks$currentSequence() { return clicks; }
        World() { super(null, null, null, null, 0, 0, null, 0); }
        HashMap<BlockPos, BlockState> cells;
        WorldBorder border;
        BlockPos edge;
        BlockPos lip;
        public boolean isOutsideBuildHeight(BlockPos pos) { return false; }
        public WorldBorder getWorldBorder() { return border; }
        public boolean isLoaded(BlockPos pos) { return true; }
        boolean checkBody;
        BlockPos obstructed;
        int collisions;
        public boolean isUnobstructed(BlockState state, BlockPos pos, CollisionContext ctx) {
            if (pos.equals(obstructed)) return false;
            if (!checkBody) return true;
            Vec3 feet = rider.position();
            var body = new AABB(feet.x - .3, feet.y, feet.z - .3, feet.x + .3, feet.y + 1.8, feet.z + .3);
            for (AABB box : state.getCollisionShape(this, pos, ctx).toAabbs()) {
                if (body.intersects(box.move(pos))) {
                    collisions++;
                    return false;
                }
            }
            return true;
        }
        public BlockState getBlockState(BlockPos pos) { return cells.getOrDefault(pos, Blocks.AIR.defaultBlockState()); }
        public FluidState getFluidState(BlockPos pos) { return getBlockState(pos).getFluidState(); }
        public BlockHitResult clip(ClipContext ctx) {
            if (lip != null && ctx.getFrom().y < rider.getEyePosition().y - .1)
                return new BlockHitResult(Vec3.atCenterOf(lip), Direction.NORTH, lip, false);
            // The unshifted ray misses. Only the half-block westward probe sees the east edge.
            if (edge != null && ctx.getFrom().x < rider.getX() - .05)
                return new BlockHitResult(Vec3.atCenterOf(edge), Direction.UP, edge, false);
            return BlockHitResult.miss(ctx.getTo(), Direction.EAST, BlockPos.containing(ctx.getTo()));
        }
    }

    static final class Rider extends LocalPlayer {
        Rider() { super(null, null, null, null, null, null, false, null, null); }
        boolean sneak;
        Inventory bag;
        ItemStack stack;
        Abilities abilities;
        public Inventory getInventory() { return bag; }
        public Abilities getAbilities() { return abilities; }
        public net.minecraft.world.entity.Pose getPose() { return net.minecraft.world.entity.Pose.STANDING; }
        public Level level() { return world; }
        public boolean isShiftKeyDown() { return sneak; }
        public boolean isUsingItem() { return false; }
        public boolean isHandsBusy() { return false; }
        public boolean isAlive() { return true; }
        public boolean isSpectator() { return false; }
        boolean creative;
        public boolean isCreative() { return creative; }
        public boolean hasInfiniteMaterials() { return creative; }
        public void itemUsed(InteractionHand hand) {}
        public boolean isDescending() { return sneak; }
        public ItemStack getItemInHand(InteractionHand h) { return h == MAIN ? stack : ItemStack.EMPTY; }
        public ItemStack getMainHandItem() { return stack; }
        public boolean mayUseItemAt(BlockPos p, Direction d, ItemStack s) { return true; }
        public boolean isWithinBlockInteractionRange(BlockPos p, double extra) {
            return Vec3.atCenterOf(p).distanceTo(position()) <= 5;
        }
        public double blockInteractionRange() { return 5; }
        Vec3 velocity;
        public Vec3 getDeltaMovement() { return velocity; }
        public boolean onGround() { return !abilities.flying && velocity.y == 0; }
        public BlockPos blockPosition() { return BlockPos.containing(position()); }
        public boolean swing(InteractionHand h, SwingAnimation a, boolean local) { return true; }
    }

    static final class Mode extends MultiPlayerGameMode {
        Mode() { super(null, null); }
        public InteractionResult useItemOn(LocalPlayer player, InteractionHand hand, BlockHitResult hit) {
            var context = new BlockPlaceContext(player, hand, rider.stack, hit);
            var item = (BlockItem) rider.stack.getItem();
            BlockPos pos = context.getClickedPos();
            BlockState before = world.getBlockState(pos);
            BlockState after = item.getBlock().getStateForPlacement(context);
            check(before.canBeReplaced() || context.replacingClickedOnBlock() && before.is(item.getBlock())
                    && before.getValueOrElse(BlockStateProperties.SLAB_TYPE, null) == SlabType.BOTTOM
                    && after.getValueOrElse(BlockStateProperties.SLAB_TYPE, null) == SlabType.DOUBLE,
                    "only merge a lower slab while pillaring");
            lastClicked = hit.getBlockPos();
            clicks++;
            order.add(pos);
            world.cells.put(pos, after);
            return InteractionResult.SUCCESS;
        }
    }

    private static void move(Vec3 feet) throws Exception {
        set(Entity.class, rider, "position", feet);
        rider.mainSupportingBlockPos = java.util.Optional.of(BlockPos.containing(feet.add(0, -.001, 0)));
        client.hitResult = BlockHitResult.miss(feet.add(2, -.5, 0), Direction.EAST, ORIGIN);
    }

    private static void start(Block block, Direction face) throws Exception {
        start(block, face, START);
    }

    private static void start(Block block, Direction face, Vec3 feet) throws Exception {
        start(block, face, feet, false);
    }

    private static void start(Block block, Direction face, Vec3 feet, boolean flying) throws Exception {
        start(block, face, feet, flying, false, false);
    }

    private static void start(Block block, Direction face, Vec3 feet, boolean flying,
                              boolean airborne, boolean upper) throws Exception {
        start(block, face, feet, flying, airborne, upper, false);
    }

    private static void start(Block block, Direction face, Vec3 feet, boolean flying,
                              boolean airborne, boolean upper, boolean ground) throws Exception {
        client.options.keyUse.setDown(false);
        ContinuousPlacement.endTick(client);
        client.options.keyUse.setDown(true);
        rider.sneak = false;
        rider.abilities.flying = flying;
        rider.velocity = airborne ? new Vec3(0, -.1, 0) : Vec3.ZERO;
        world.checkBody = false;
        world.obstructed = null;
        world.collisions = 0;
        world.cells.clear();
        if (ground) world.cells.put(ORIGIN.below(), Blocks.STONE.defaultBlockState());
        world.edge = null;
        world.lip = null;
        clicks = 0;
        lastClicked = null;
        order.clear();
        move(feet);
        rider.stack = BlockCheck.Placement.stack(block);
        BlockPos base = ORIGIN.relative(face.getOpposite());
        if (block instanceof net.minecraft.world.level.block.FallingBlock) base = ORIGIN;
        else world.cells.put(base, Blocks.GLASS.defaultBlockState());
        var hit = new BlockHitResult(Vec3.atCenterOf(base).relative(face, .5), face, base, false);
        var ctx = new BlockPlaceContext(rider, MAIN, rider.stack, hit);
        ContinuousPlacement.beginClick();
        BlockState first = block.defaultBlockState();
        if (upper) first = first.setValue(BlockStateProperties.SLAB_TYPE, SlabType.TOP);
        if (first.hasProperty(BlockStateProperties.AXIS)) first = first.setValue(BlockStateProperties.AXIS, face.getAxis());
        world.cells.put(ORIGIN, first);
        ContinuousPlacement.placed(ctx, (BlockItem) rider.stack.getItem());
    }

    private static boolean tick() {
        rider.tickCount++;
        boolean held = ContinuousPlacement.repeat(client);
        ContinuousPlacement.endTick(client);
        return held;
    }

    private static void sweepFloor(BlockPos cell) {
        BlockPos base = cell.below();
        world.cells.put(base, Blocks.GRASS_BLOCK.defaultBlockState());
        client.hitResult = new BlockHitResult(Vec3.atCenterOf(base), Direction.UP, base, false);
        check(tick() && world.getBlockState(cell).is(((BlockItem) rider.stack.getItem()).getBlock()),
                "sweep onto the selected floor cell");
    }

    private static void distantEdge() throws Exception {
        for (Block block : new Block[]{Blocks.STONE_SLAB, Blocks.STONE}) {
            start(block, Direction.UP);
            double height = block == Blocks.STONE ? 1 : .5;
            move(new Vec3(.5, height, .5));
            sweepFloor(ORIGIN.south());
            // The player is still on the platform. Only the shifted ray reaches its far lip.
            world.edge = ORIGIN.east(2);
            world.cells.put(ORIGIN.east(), block.defaultBlockState());
            world.cells.put(world.edge, block.defaultBlockState());
            move(new Vec3(.7, height, .5));
            check(tick() && clicks == 1 && world.getBlockState(ORIGIN.east(3)).isAir(),
                    "a distant miss must not turn a sweep into a bridge");
            world.edge = null;
            sweepFloor(ORIGIN.south(2));
            check(clicks == 2, "resume sweeping without releasing Use");
        }
    }

    private static void descendInFlight() throws Exception {
        for (Block block : new Block[]{Blocks.STONE_SLAB, Blocks.STONE}) {
            start(block, Direction.UP);
            rider.abilities.flying = true;
            rider.sneak = true;
            for (int i = 1; i <= 8; i++) {
                move(START.add(i * .5, -i * .25, 0));
                check(tick() && clicks == 0, "no clicks while descending with Shift");
            }
            rider.sneak = false;
            check(tick() && clicks == 3, "resume horizontal flight within the three-step budget");
            check(tick() && clicks == 4, "finish the reachable distance after descent");
            for (int i = 1; i <= 4; i++)
                check(world.getBlockState(ORIGIN.east(i)).is(block), "row stays level after descent");
            check(tick() && clicks == 4, "no deferred downward placement");
            move(START.add(5, -2, 0));
            check(tick() && clicks == 5 && world.getBlockState(ORIGIN.east(5)).is(block), "continue flying");
        }
    }

    private static void distantFlight() throws Exception {
        start(Blocks.STONE_SLAB, Direction.UP);
        rider.abilities.flying = rider.sneak = true;
        move(START.add(8, -1, 0));
        check(tick() && clicks == 0, "Shift pauses even a long flight");
        rider.sneak = false;
        check(tick() && clicks == 0, "catch-up cannot place out of reach");
        move(START.add(2, -1, 0));
        check(tick() && clicks == 2, "resume from current position when back in reach");
    }

    private static void takeoffWithPendingRequests() throws Exception {
        start(Blocks.STONE, Direction.UP);
        sweepFloor(ORIGIN.south());
        sweepFloor(ORIGIN.south(2));
        for (int i = 1; i <= 3; i++) {
            world.cells.put(ORIGIN.east(i), Blocks.STONE.defaultBlockState());
            move(START.add(i, 0, 0));
            check(tick() && clicks == 2, "walk while the initial three requests are pending");
        }
        ContinuousPlacement.acknowledge(world, clicks);
        rider.abilities.flying = true;
        check(tick() && clicks == 2, "takeoff after a late acknowledgement must ignore walked distance");
        move(START.add(4, 0, 0));
        check(tick() && clicks == 3 && world.getBlockState(ORIGIN.south(2).east()).is(Blocks.STONE),
                "remote flight starts from the last sweep");
    }

    private static void takeoff() throws Exception {
        for (Block block : new Block[]{Blocks.STONE, Blocks.STONE_SLAB}) {
            start(block, Direction.UP);
            sweepFloor(ORIGIN.south());
            for (int i = 1; i <= 4; i++) world.cells.put(ORIGIN.east(i), Blocks.STONE.defaultBlockState());
            for (int i = 1; i <= 12; i++) {
                move(START.add(i * .25, 0, 0));
                check(tick() && clicks == 1, "walk across existing blocks");
            }
            rider.abilities.flying = true;
            check(tick() && clicks == 1, "takeoff must not spend walking distance");
            move(START.add(3.75, 0, 0));
            check(tick() && clicks == 1, "less than one block flown");
            move(START.add(4, 0, 0));
            check(tick() && clicks == 2 && world.getBlockState(ORIGIN.south().east()).is(block),
                    "first flight step uses only distance flown");
        }
    }

    private static void point(BlockPos support, Direction face) {
        client.hitResult = new BlockHitResult(Vec3.atCenterOf(support).relative(face, .5), face, support, false);
        ContinuousPlacement.sample(client);
    }

    private static void sampleCell(BlockPos dest, Direction face) {
        BlockPos support = dest.relative(face.getOpposite());
        world.cells.putIfAbsent(support, Blocks.GLASS.defaultBlockState());
        point(support, face);
    }

    private static void corners() throws Exception {
        for (Direction face : Direction.values()) for (boolean flight : new boolean[]{false, true}) {
            // On the ground a hold draws straight lines (FastCheck.lines).
            if (face == Direction.UP) continue;
            Direction tangent = face.getAxis() == Direction.Axis.X ? Direction.NORTH : Direction.EAST;
            Direction turn = face.getAxis().isVertical() ? Direction.SOUTH : Direction.UP;
            Vec3 feet = START.relative(face, 2);
            start(Blocks.STONE, face, feet);
            rider.abilities.flying = flight;
            BlockPos a = ORIGIN.relative(tangent), b = a.relative(turn), c = b.relative(tangent.getOpposite());
            sampleCell(a, face);
            for (int i = 0; i < 80; i++) ContinuousPlacement.sample(client);
            sampleCell(b, face);
            sampleCell(c, face);
            check(clicks == 0, "frame picks cannot place");
            check(tick() && order.equals(java.util.List.of(a, b, c)), "one-tick corner and reversal " + face);
            check(tick() && clicks == 3, "stationary duplicate");
            // Catch a side of an earlier block. Its neighbour lies outside the lock,
            // even though there is a second face backing that neighbour.
            world.cells.put(a.relative(face).relative(turn), Blocks.STONE.defaultBlockState());
            point(a.relative(face).relative(turn), turn.getOpposite());
            check(tick() && clicks == 3, "no protrusion at a changed face " + face);
            sampleCell(c.relative(turn), face);
            check(tick() && clicks == 4, "continue after off-plane pick");
            for (BlockPos pos : order) check(pos.get(face.getAxis()) == 0, "all cells stay on plane");
        }
    }

    private static void changeSurface() throws Exception {
        Vec3 feet = START.add(0, 0, -2);
        start(Blocks.STONE, Direction.UP, feet);
        sampleCell(ORIGIN.east(), Direction.NORTH);
        check(tick() && clicks == 0, "a side face without a floor cannot extend a top row");
        sampleCell(ORIGIN.east().above(), Direction.NORTH);
        check(tick() && clicks == 0, "no second floor layer");
        sampleCell(ORIGIN.east(), Direction.UP);
        check(tick() && clicks == 1, "floor resumes");
        start(Blocks.STONE, Direction.NORTH, feet);
        sampleCell(ORIGIN.east().above(), Direction.NORTH);
        check(tick() && clicks == 1, "release and click establishes the wall");
        point(ORIGIN, Direction.NORTH);
        check(tick() && clicks == 1 && world.getBlockState(ORIGIN.north()).isAir(), "no front layer");

        // Repeat the reacharound above a two-block wall while the crosshair misses the top.
        feet = new Vec3(.5, -2, -2);
        start(Blocks.STONE, Direction.UP, feet);
        ContinuousPlacement.bridge(new PlacementFeature.PlacementTarget(ORIGIN, Direction.UP, MAIN, null, true));
        point(ORIGIN, Direction.NORTH);
        check(tick() && clicks == 0, "vertical reacharound retains held-use guard");
        world.lip = ORIGIN.east().below();
        world.cells.put(world.lip, Blocks.STONE.defaultBlockState());
        client.hitResult = BlockHitResult.miss(feet.add(1, 2, 2), Direction.UP, ORIGIN);
        check(tick() && order.equals(java.util.List.of(ORIGIN.east())), "continue along upper lip");
        world.lip = null;
        point(ORIGIN, Direction.NORTH);
        check(tick() && clicks == 1, "no unsupported front block after crossing the wall");
        rider.abilities.flying = true;
        move(feet.add(0, 0, -1));
        point(ORIGIN, Direction.NORTH);
        check(tick() && clicks == 1, "backing away in flight cannot extrude an upper lip");
    }

    private static void samplingGuards() throws Exception {
        BlockPos a = ORIGIN.east(), b = ORIGIN.south();
        start(Blocks.STONE, Direction.UP);
        sampleCell(a, Direction.UP);
        world.cells.put(a.below(), Blocks.STONE.defaultBlockState());
        check(tick() && clicks == 0, "support changed since pick, including live duplicate");
        sampleCell(a, Direction.UP);
        world.cells.put(a, Blocks.GLASS.defaultBlockState());
        check(tick() && clicks == 0 && world.getBlockState(a).is(Blocks.GLASS), "destination filled since pick");
        sampleCell(b, Direction.UP);
        move(START.add(12, 0, 0));
        check(tick() && clicks == 0, "revalidate reach");
        move(START);
        check(tick() && clicks == 0, "no delayed replay");
        sampleCell(b, Direction.UP);
        client.options.keyAttack.setDown(true);
        ContinuousPlacement.sample(client);
        client.options.keyAttack.setDown(false);
        move(START);
        check(tick() && clicks == 0, "attack invalidates old picks");
        sampleCell(b, Direction.UP);
        rider.sneak = true;
        check(tick() && clicks == 0, "sneak clears samples");
        rider.sneak = false;
        move(START);
        check(tick() && clicks == 0, "no stale pick after sneak");
        sampleCell(b, Direction.UP);
        ContinuousPlacement.endTick(client);
        move(START);
        check(tick() && clicks == 0, "skipped input tick expires picks");
        sampleCell(b, Direction.UP);
        client.options.keyUse.setDown(false);
        ContinuousPlacement.sample(client);
        client.options.keyUse.setDown(true);
        check(!tick() && clicks == 0, "release between ticks cancels queue");
        start(Blocks.STONE, Direction.UP);
        sampleCell(a, Direction.UP);
        rider.stack = BlockCheck.Placement.stack(Blocks.GLASS);
        ContinuousPlacement.sample(client);
        rider.stack = BlockCheck.Placement.stack(Blocks.STONE);
        check(tick() && clicks == 0, "item changed and restored between ticks ends the gesture");
        start(Blocks.STONE, Direction.UP);
        sampleCell(a, Direction.UP);
        client.hitResult = new net.minecraft.world.phys.EntityHitResult(rider, START);
        ContinuousPlacement.sample(client);
        move(START);
        check(tick() && clicks == 0, "a mob crossing the aim clears surface samples");
        start(Blocks.STONE, Direction.UP);
        sampleCell(a, Direction.UP);
        var config = io.github.hiveko.placementtweaks.PlacementTweaks.getInstance().config;
        config.continuousPlacement = false;
        check(!tick() && clicks == 0, "disabling held rows discards queued samples");
        config.continuousPlacement = true;
        check(!tick() && clicks == 0, "reenabling needs a fresh click");
        start(Blocks.STONE_SLAB, Direction.UP);
        sampleCell(a, Direction.UP);
        sampleCell(a.east(), Direction.UP);
        check(tick() && clicks == 2, "sampled slab row");
        point(ORIGIN, Direction.UP);
        check(tick() && clicks == 2, "no double slabs looking back at the start");
        start(Blocks.STONE, Direction.UP);
        sampleCell(b, Direction.UP);
        move(START);
        check(tick() && clicks == 1, "intermediate hit retained when final ray misses");
        start(Blocks.STONE, Direction.UP);
        for (int i = 1; i <= 4; i++) sampleCell(ORIGIN.east(i), Direction.UP);
        check(tick() && clicks == 3, "combined frame and tick limit");
        check(tick() && clicks == 4, "live target can continue on next tick");
        start(Blocks.STONE, Direction.UP);
        sampleCell(b, Direction.UP);
        for (int i = 0; i < 40; i++) sampleCell(i % 2 == 0 ? a : a.east(), Direction.UP);
        check(tick() && clicks == 2 && !order.contains(b), "bounded queue discards oldest");
        client.remote = true;
        start(Blocks.STONE, Direction.UP);
        for (int i = 1; i <= 4; i++) sampleCell(ORIGIN.east(i), Direction.UP);
        check(tick() && clicks == 2, "server window includes initial click");
        world.cells.remove(a);
        ContinuousPlacement.acknowledge(world, 1);
        sampleCell(b, Direction.UP);
        check(tick() && clicks == 2, "refusal blocks queued hits");
        client.remote = false;
    }

    private static void logFlights() throws Exception {
        Vec3 feet = new Vec3(.5, 1.3, .5);
        for (boolean remote : new boolean[]{false, true}) for (Direction way : Direction.Plane.HORIZONTAL)
            for (Direction face : new Direction[]{Direction.UP, way, way.getClockWise()}) {
                client.remote = remote;
                start(Blocks.OAK_LOG, face, feet, true);
                boolean aligned = face.getAxis() == way.getAxis();
                for (int i = 1; i <= 3; i++) {
                    if (remote) ContinuousPlacement.acknowledge(world, clicks);
                    move(feet.relative(way, i));
                    check(tick(), "log flight held");
                    if (remote && !aligned) {
                        check(clicks == 0, "no remote log without a matching support face");
                        continue;
                    }
                    BlockPos next = ORIGIN.relative(way, i);
                    check(clicks == i && world.getBlockState(next).getValue(BlockStateProperties.AXIS) == face.getAxis(),
                            "preserve log axis " + face + " flying " + way + " step " + i);
                    check(lastClicked.equals(aligned ? next.relative(way.getOpposite()) : next), "log hit " + lastClicked);
                }
            }
        client.remote = false;
        // Move from a floor across one open cell and back onto a floor.
        start(Blocks.OAK_LOG, Direction.UP, feet, true);
        world.cells.put(ORIGIN.east().below(), Blocks.STONE.defaultBlockState());
        world.cells.put(ORIGIN.east(3).below(), Blocks.STONE.defaultBlockState());
        for (int i = 1; i <= 3; i++) {
            BlockPos next = ORIGIN.east(i);
            move(feet.relative(Direction.EAST, i));
            check(tick() && clicks == i && world.getBlockState(next).getValue(BlockStateProperties.AXIS) == Direction.Axis.Y,
                    "upright from ground across air and back");
            check(lastClicked.equals(i == 2 ? next : next.below()), "prefer the floor when available");
        }

        // A pre-existing log in the way is not a step placed during this hold.
        start(Blocks.OAK_LOG, Direction.UP, feet, true);
        world.cells.put(ORIGIN.east(), Blocks.OAK_LOG.defaultBlockState());
        move(feet.relative(Direction.EAST, 2));
        check(tick() && clicks == 0, "no local axis fallback from an unrelated log");
    }

    private static void sideFlights() throws Exception {
        for (Direction side : Direction.Plane.HORIZONTAL) for (double y : new double[]{1, 3})
            for (Block block : new Block[]{Blocks.STONE, Blocks.STONE_SLAB}) {
                Vec3 feet = new Vec3(.5, y, .5);
                start(block, side, feet, true);
                move(feet.relative(side, .99));
                check(tick() && clicks == 0, "no early " + side + " placement");
                for (int i = 1; i <= 4; i++) {
                    move(feet.relative(side, i));
                    point(ORIGIN, Direction.UP);
                    check(tick() && clicks == i && world.getBlockState(ORIGIN.relative(side, i)).is(block),
                            "free row " + side + " y=" + y + " " + block + " step " + i);
                }
                BlockPos end = ORIGIN.relative(side, 4);
                sampleCell(end.relative(side.getClockWise()), side);
                check(tick() && clicks == 4, "a face beside the crosshair does not bend a flown row " + side);
                move(feet.relative(side, 5));
                check(tick() && clicks == 5 && world.getBlockState(ORIGIN.relative(side, 5)).is(block), "the flown row goes on " + side);
            }
    }

    private static void returnSweep() throws Exception {
        for (Direction face : Direction.values()) for (boolean flying : new boolean[]{true, false}) {
            Direction tangent = face.getAxis() == Direction.Axis.X ? Direction.NORTH : Direction.EAST;
            Direction side = face.getAxis().isVertical() ? Direction.SOUTH : Direction.UP;
            start(Blocks.STONE, face, START.relative(face, 2), flying);
            BlockPos a = ORIGIN.relative(tangent), b = a.relative(tangent);
            sampleCell(a, face);
            sampleCell(b, face);
            check(tick() && clicks == 2, "outbound sweep " + face);
            for (BlockPos earlier : new BlockPos[]{a, ORIGIN}) {
                BlockPos extra = earlier.relative(side);
                world.cells.put(extra.relative(face.getOpposite()), Blocks.GLASS.defaultBlockState());
                if (earlier.equals(a)) point(earlier, side);
                else client.hitResult = new BlockHitResult(Vec3.atCenterOf(earlier).relative(side, .5), side, earlier, false);
                check(tick() && clicks == 2 && world.getBlockState(extra).isAir(),
                        "ignore own side " + face + " flying=" + flying + " " + earlier);
            }
            BlockPos beyond = ORIGIN.relative(tangent.getOpposite());
            start(Blocks.STONE, face, START.relative(face, 2), flying);
            sampleCell(a, face);
            sampleCell(b, face);
            check(tick() && clicks == 2, "begin clean reversal");
            sampleCell(beyond, face);
            check(tick() && order.equals(java.util.List.of(a, b, beyond)), "return past own cells " + face + " flying=" + flying);
        }
    }

    private static void hover() throws Exception {
        for (double y : new double[]{.9, 1, 1.3}) for (boolean flying : new boolean[]{true, false}) {
            Vec3 feet = new Vec3(1.5, y, .5);
            start(Blocks.STONE, Direction.EAST, feet, flying);
            sampleCell(ORIGIN.north(), Direction.EAST);
            check(tick() && clicks == 1, "wall near feet y=" + y + " flying=" + flying);
            move(feet.add(1, 0, 0));
            check(tick() && clicks == 1, "back away without extruding wall");
        }
        start(Blocks.STONE, Direction.EAST, START.add(-1, 0, 0), true);
        sampleCell(ORIGIN.north(), Direction.EAST);
        check(tick() && clicks == 1, "hovering above the clicked support is not walking");
        start(Blocks.STONE, Direction.EAST, START.add(-1, 0, 0));
        move(START.add(.25, 0, 0));
        check(tick() && order.equals(java.util.List.of(ORIGIN.east())), "walk from clicked support");
    }

    private static void predictionWhileAiming() throws Exception {
        for (String hit : new String[]{"own", "chest", "entity"}) {
            Vec3 feet = START.add(0, 2, 0);
            start(Blocks.STONE, Direction.UP, feet, true);
            sampleCell(ORIGIN.east(), Direction.UP);
            check(tick() && clicks == 1, "start flight sweep");
            move(feet.add(0, 0, -1));
            if (hit.equals("own")) point(ORIGIN.east(), Direction.UP);
            else if (hit.equals("entity")) client.hitResult = new net.minecraft.world.phys.EntityHitResult(rider, feet);
            else {
                world.cells.put(ORIGIN.west(), Blocks.CHEST.defaultBlockState());
                point(ORIGIN.west(), Direction.UP);
            }
            check(tick() && clicks == 1, "no extra flight placement on " + hit);
            move(feet.add(0, 0, -1));
            check(tick() && clicks == 1, "no deferred movement after " + hit);
            move(feet.add(0, 0, -2));
            check(tick() && order.equals(java.util.List.of(ORIGIN.east())), "flying across does not bend the line " + order);
            move(feet.add(1, 0, -2));
            check(tick() && order.equals(java.util.List.of(ORIGIN.east(), ORIGIN.east(2))), "flying along it goes on " + order);
        }
    }

    private static void interruptedSweep() throws Exception {
        Vec3 feet = START.add(0, 1, 0);
        BlockPos a = ORIGIN.east(), b = a.east();
        start(Blocks.STONE, Direction.UP, feet, true);
        world.obstructed = a;
        sampleCell(a, Direction.UP);
        check(tick() && clicks == 0, "failed sweep does not lock the plane");
        move(feet.add(0, 1, 0));
        check(tick() && order.equals(java.util.List.of(ORIGIN.above())), "free flight after blocked sweep");

        start(Blocks.STONE, Direction.UP, feet, true);
        sampleCell(a, Direction.UP);
        sampleCell(b, Direction.UP);
        check(tick() && clicks == 2, "previous gesture owns first three cells");
        start(Blocks.STONE, Direction.UP, feet, true);
        world.cells.put(a, Blocks.STONE.defaultBlockState());
        world.cells.put(a.south().below(), Blocks.GLASS.defaultBlockState());
        point(a, Direction.SOUTH);
        check(tick() && order.equals(java.util.List.of(a.south())), "same material from earlier hold is a valid support");

        client.remote = true;
        start(Blocks.STONE, Direction.UP, feet, true);
        sampleCell(a, Direction.UP);
        sampleCell(b, Direction.UP);
        check(tick() && clicks == 2, "server window full");
        move(feet);
        point(a, Direction.SOUTH);
        check(tick() && clicks == 2, "unconfirmed sweep cannot start another row");
        ContinuousPlacement.acknowledge(world, clicks);
        move(feet);
        check(tick() && clicks == 2, "no delayed prediction after acknowledgement");
        sampleCell(ORIGIN.west(), Direction.UP);
        check(tick() && clicks == 3 && order.getLast().equals(ORIGIN.west()), "cross confirmed blocks on server");
        world.cells.remove(ORIGIN.west());
        ContinuousPlacement.acknowledge(world, clicks);
        sampleCell(ORIGIN.west(2), Direction.UP);
        check(tick() && clicks == 3, "refused return sweep stops the hold");
        client.remote = false;

        for (boolean fly : new boolean[]{true, false}) {
            start(Blocks.STONE, Direction.EAST, START.add(-1, 0, 0), fly);
            ContinuousPlacement.bridge(new PlacementFeature.PlacementTarget(ORIGIN, Direction.EAST, MAIN, null, true));
            sampleCell(ORIGIN.north(), Direction.EAST);
            check(tick() && clicks == (fly ? 1 : 0), "shifted horizontal start respects flight");
        }
    }

    private static void approachLip() throws Exception {
        for (boolean remote : new boolean[]{false, true})
        for (boolean shifted : new boolean[]{false, true})
        for (boolean airborne : new boolean[]{false, true})
        for (Direction side : Direction.Plane.HORIZONTAL) {
            client.remote = remote;
            Direction back = side.getOpposite();
            Vec3 from = START.relative(back, 1.8);
            start(Blocks.STONE, side, airborne ? from.add(0, .35, 0) : from, false, airborne, false);
            world.cells.put(ORIGIN.relative(back, 2), Blocks.GLASS.defaultBlockState());
            if (shifted) ContinuousPlacement.bridge(new PlacementFeature.PlacementTarget(ORIGIN, side, MAIN, null, true));
            check(tick() && clicks == 0, "approach waits for support");
            rider.velocity = Vec3.ZERO;
            for (int i = 1; i <= 23; i++) {
                move(from.relative(side, i * .1));
                check(tick(), "held through approach");
            }
            check(order.equals(java.util.List.of(ORIGIN.relative(side))), "bridge from behind lip " + side + order);
        }
        client.remote = false;
        start(Blocks.STONE, Direction.EAST, START.add(-2, 0, 0));
        sampleCell(ORIGIN.north(), Direction.EAST);
        check(tick() && clicks == 1, "wall takes priority while approaching");
        move(START.add(-1, 0, 0));
        tick();
        move(START.add(.4, 0, 0));
        check(tick() && clicks == 1, "successful sweep cancels bridge candidate");
    }

    private static void recoverLip() throws Exception {
        for (boolean remote : new boolean[]{false, true})
        for (String reason : new String[]{"sneak", "attack", "along lip"}) {
            client.remote = remote;
            start(Blocks.STONE, Direction.UP, new Vec3(.9, 1, .5));
            if (remote) {
                sweepFloor(ORIGIN.north());
                sweepFloor(ORIGIN.north(2));
            }
            int initial = clicks;
            rider.sneak = reason.equals("sneak") || !remote;
            move(new Vec3(1.05, 1, .5));
            check(tick() && clicks == initial, "wait on lip");
            BlockPos base = ORIGIN;
            if (reason.equals("along lip")) {
                for (int i = 1; i <= 2; i++) world.cells.put(ORIGIN.south(i), Blocks.STONE.defaultBlockState());
                base = ORIGIN.south(2);
                for (int i = 1; i <= 10; i++) {
                    move(new Vec3(1.05, 1, .5 + i * .2));
                    check(tick() && clicks == initial, "traverse edge without a slot");
                }
            }
            rider.sneak = reason.equals("sneak") || (!remote && reason.equals("along lip"));
            client.options.keyAttack.setDown(reason.equals("attack"));
            move(new Vec3(1.25, 1, base.getZ() + .5));
            rider.mainSupportingBlockPos = java.util.Optional.of(base);
            check(tick() && clicks == initial, "no early recovery " + remote + "/" + reason);
            rider.sneak = false;
            client.options.keyAttack.setDown(false);
            if (remote) ContinuousPlacement.acknowledge(world, clicks);
            if (!reason.equals("along lip")) check(tick() && clicks == initial, "release alone is idle");
            move(new Vec3(1.28, 1, base.getZ() + .5));
            rider.mainSupportingBlockPos = java.util.Optional.of(base);
            check(tick() && clicks == initial + 1 && order.getLast().equals(base.east()), "resume " + reason + order);
        }
        client.remote = false;
    }

    private static void activeBridge() throws Exception {
        client.remote = true;
        for (boolean upper : new boolean[]{true, false}) {
            double y = upper ? 1 : .5;
            start(Blocks.STONE_SLAB, Direction.EAST, new Vec3(-.5, 1.25, .5), false, true, upper);
            check(tick() && clicks == 0, "falling onto first slab");
            rider.velocity = Vec3.ZERO;
            move(new Vec3(.5, y, .5));
            rider.sneak = true;
            tick();
            move(new Vec3(.95, y, .95));
            tick();
            rider.sneak = false;
            check(tick() && clicks == 0, "land on first slab before turning");
            move(new Vec3(1.05, y, 1.05));
            check(tick() && clicks == 2, "resume from slab after airborne start");
            for (BlockPos pos : order)
                check(world.getBlockState(pos).getValue(BlockStateProperties.SLAB_TYPE)
                        == (upper ? SlabType.TOP : SlabType.BOTTOM), "preserve half on diagonal");
        }
        for (boolean wait : new boolean[]{false, true}) {
            start(Blocks.STONE, Direction.EAST, START.add(-1, 0, 0));
            if (wait) {
                move(START.add(-.4, 0, 0));
                check(tick() && clicks == 0, "walk onto first placed block");
                for (int i = 1; i <= 2; i++) {
                    move(START.add(i - .7, 0, 0));
                    check(tick() && clicks == i, "predict bridge cell");
                    move(START.add(i - .3, 0, 0));
                    check(tick() && clicks == i, "fill bridge window");
                }
            }
            int dx = wait ? 2 : 0;
            rider.sneak = true;
            move(new Vec3(dx + .95, 1, .95));
            tick();
            rider.sneak = false;
            check(tick() && clicks == dx, "stop at corner");
            move(new Vec3(dx + 1.05, 1, 1.05));
            tick();
            if (wait) {
                check(clicks == dx, "diagonal waits on bridge");
                ContinuousPlacement.acknowledge(world, clicks);
                tick();
            }
            BlockPos bend = ORIGIN.east(dx + 1);
            check(clicks == dx + 2 && order.get(dx).equals(bend) && order.getLast().equals(bend.south()),
                    "diagonal during bridge " + order);
        }
        start(Blocks.STONE, Direction.EAST, START.add(-1, 0, 0));
        move(START.add(.4, 0, 0));
        check(tick() && clicks == 1, "forward before retreat");
        move(START);
        tick();
        move(START.add(0, 0, .4));
        check(tick() && order.equals(java.util.List.of(ORIGIN.east(), ORIGIN.south())), "step aside after retreat");
        client.remote = false;
    }

    private static void groundedApproach() throws Exception {
        for (boolean remote : new boolean[]{false, true})
        for (Direction side : Direction.Plane.HORIZONTAL)
        for (boolean shifted : new boolean[]{false, true})
        for (String ground : new String[]{"solid", "filled later", "removed later"}) {
            client.remote = remote;
            BlockPos ahead = ORIGIN.relative(side);
            start(Blocks.STONE, side, START.relative(side, 1.5).add(0, -1, 0), false, false, false,
                    !ground.equals("filled later"));
            if (shifted) ContinuousPlacement.bridge(new PlacementFeature.PlacementTarget(ORIGIN, side, MAIN, null, true));
            world.cells.put(ahead.below(), Blocks.STONE.defaultBlockState());
            world.checkBody = true;
            rider.velocity = new Vec3(0, .1, 0);
            move(START.relative(side, .55).add(0, .12, 0));
            check(tick() && clicks == 0, "jump to side placement");
            if (ground.equals("filled later")) world.cells.put(ORIGIN.below(), Blocks.STONE.defaultBlockState());
            if (ground.equals("removed later")) world.cells.remove(ORIGIN.below());
            rider.velocity = Vec3.ZERO;
            move(START);
            check(tick() && clicks == 0, "land on first block");
            move(START.relative(side, .38));
            check(tick() && clicks == 0, "side click cannot start a bridge over ground " + ground);
            BlockPos wall = ORIGIN.relative(side.getClockWise());
            sampleCell(wall, side);
            check(tick() && order.equals(java.util.List.of(wall)), "wall sweep after hop " + order);
        }
        // Starting from a real bridge must still let the held row reach land.
        for (boolean remote : new boolean[]{false, true}) {
            client.remote = remote;
            start(Blocks.STONE, Direction.EAST, START.add(-1, 0, 0));
            world.cells.put(ORIGIN.east().below(), Blocks.STONE.defaultBlockState());
            move(START.add(.4, 0, 0));
            check(tick() && order.equals(java.util.List.of(ORIGIN.east())), "existing bridge reaches land");
            // With a distant click the placed block can be in reach while the air below is not.
            start(Blocks.STONE, Direction.EAST, START.add(-4.85, 0, 0));
            for (int i = 2; i <= 5; i++) world.cells.put(ORIGIN.west(i), Blocks.GLASS.defaultBlockState());
            for (int i = 1; i <= 21; i++) {
                move(START.add(-4.85 + .25 * i, 0, 0));
                tick();
            }
            check(order.equals(java.util.List.of(ORIGIN.east())), "approach at reach limit");
        }
        client.remote = false;
    }

    private static void straightSupports() throws Exception {
        client.remote = true;
        for (Direction dir : Direction.Plane.HORIZONTAL)
        for (Direction side : new Direction[]{dir.getClockWise(), dir.getCounterClockWise()})
        for (boolean predict : new boolean[]{false, true})
        for (boolean usable : new boolean[]{false, true}) {
            BlockPos table = ORIGIN.relative(dir), goal = table.relative(dir);
            start(Blocks.STONE, Direction.UP, START.relative(dir, 1.32));
            world.cells.put(table, Blocks.CRAFTING_TABLE.defaultBlockState());
            BlockPos support = goal.relative(side);
            world.cells.put(support, (usable ? Blocks.STONE : Blocks.CHEST).defaultBlockState());
            move(START.relative(dir, predict ? 1.44 : 1.55));
            check(tick(), "straight hold");
            check(usable ? order.equals(java.util.List.of(goal)) && support.equals(lastClicked)
                    : clicks == 0, "reuse safe adjacent face " + dir + " " + order);
            if (!usable) {
                world.cells.put(support, Blocks.STONE.defaultBlockState());
                move(START.relative(dir, 1.6));
                check(tick() && clicks == 1 && support.equals(lastClicked), "recover on safe face");
            }
        }
        client.remote = false;
    }

    private static void uprightCorners() throws Exception {
        for (boolean remote : new boolean[]{false, true})
        for (Direction x : new Direction[]{Direction.EAST, Direction.WEST})
        for (Direction z : new Direction[]{Direction.NORTH, Direction.SOUTH})
        for (String existing : new String[]{"X", "Z", "neither", "both", "table"}) {
            client.remote = remote;
            start(Blocks.OAK_LOG, Direction.UP, START.relative(x, .44).relative(z, .44));
            if (existing.equals("table"))
                world.cells.put(ORIGIN.relative(x), Blocks.CRAFTING_TABLE.defaultBlockState());
            if (existing.equals("X") || existing.equals("both"))
                world.cells.put(ORIGIN.relative(x), Blocks.STONE.defaultBlockState());
            if (existing.equals("Z") || existing.equals("both"))
                world.cells.put(ORIGIN.relative(z), Blocks.OAK_LOG.defaultBlockState());
            move(START.relative(x, .55).relative(z, .55));
            check(tick(), "hold upright corner");
            BlockPos goal = ORIGIN.relative(x).relative(z);
            if (remote) check(clicks == 0, "server requires vertical support for upright log");
            else {
                check(order.equals(existing.equals("neither") ? java.util.List.of(ORIGIN.relative(x), goal)
                        : java.util.List.of(goal)), "upright log corner " + existing + " " + order);
                check(goal.equals(lastClicked), "vertical hit in destination, never the side block");
                for (BlockPos pos : order) check(world.getBlockState(pos).getValue(BlockStateProperties.AXIS)
                        == Direction.Axis.Y, "upright axis");
            }
        }
        client.remote = false;
    }

    private static void delayedSlabPillar() throws Exception {
        for (String pause : new String[]{"none", "sneak", "attack", "sneak across", "attack across"})
            delayedSlabPillar(pause);
    }

    private static void delayedSlabPillar(String pause) throws Exception {
        client.remote = true;
        start(Blocks.STONE_SLAB, Direction.UP, new Vec3(.5, .82, .5));
        world.checkBody = true;
        ContinuousPlacement.acknowledge(world, 0);
        rider.velocity = new Vec3(0, .2, 0);
        move(new Vec3(.5, 1.08, .5));
        point(ORIGIN, Direction.UP);
        check(tick() && clicks == 1 && world.getBlockState(ORIGIN).getValue(BlockStateProperties.SLAB_TYPE)
                == SlabType.DOUBLE, "complete slab pillar");
        rider.velocity = Vec3.ZERO;
        move(START);
        check(tick() && clicks == 1, "land on double");
        // The lower slab must be confirmed before merging it. Hold the
        // destination back with a collision after the bend succeeds.
        world.obstructed = ORIGIN.east().south();
        move(new Vec3(.76, 1, .76));
        check(tick() && clicks == 2 && order.getLast().equals(ORIGIN.east()), "only the lower bend fits");
        if (!pause.equals("none")) {
            if (pause.endsWith("across")) move(new Vec3(1.02, 1, 1.02));
            rider.sneak = pause.startsWith("sneak");
            client.options.keyAttack.setDown(pause.startsWith("attack"));
            check(tick() && clicks == 2, "pause after bend");
            world.obstructed = null;
            rider.sneak = false;
            client.options.keyAttack.setDown(false);
            check(tick() && clicks == 2, "no click on stationary release");
            world.obstructed = ORIGIN.east().south();
        }
        move(new Vec3(1.05, 1, 1.05));
        check(tick() && clicks == 2, "wait at original landing height");
        ContinuousPlacement.acknowledge(world, clicks);
        world.obstructed = null;
        check(tick() && clicks == 3 && order.getLast().equals(ORIGIN.east().south()), "finish slab exit at double height");
        for (int i = 1; i <= 2; i++) check(world.getBlockState(order.get(i)).getValue(BlockStateProperties.SLAB_TYPE)
                == SlabType.BOTTOM, "keep lower halves");
        client.remote = false;
    }

    private static void fixedAim() throws Exception {
        client.remote = true;
        start(Blocks.STONE, Direction.UP, START);
        for (int i = 1; i <= 2; i++) sampleCell(ORIGIN.south(i), Direction.UP);
        check(tick() && clicks == 2, "fill window before fixed-aim replay");
        // Translate the eye and the picked cell equally so both picks have the same direction.
        for (int i = 1; i <= 2; i++) {
            world.cells.put(ORIGIN.offset(i, 0, i - 1), Blocks.STONE.defaultBlockState());
            move(START.add(i, 0, i - 1));
            sampleCell(ORIGIN.offset(i, 0, i + 2), Direction.UP);
            check(tick() && clicks == 2, "defer fixed aim");
        }
        ContinuousPlacement.acknowledge(world, 2);
        // Keep a third, distinct live target so it cannot hide a missing sample.
        sampleCell(ORIGIN.offset(3, 0, 4), Direction.UP);
        check(tick() && order.subList(2, order.size()).equals(java.util.List.of(
                ORIGIN.offset(1, 0, 3), ORIGIN.offset(2, 0, 4), ORIGIN.offset(3, 0, 4))),
                "both delayed diagonal cells with unchanged aim " + order);
        client.remote = false;
    }

    private static void verticalAim() throws Exception {
        Vec3 from = START.add(0, 0, -2);
        start(Blocks.STONE, Direction.NORTH, from, true);
        sampleCell(ORIGIN.east(), Direction.NORTH);
        check(tick() && clicks == 1, "start wall sweep");
        for (int i = 1; i <= 3; i++) {
            move(from.add(0, i, 0));
            sampleCell(ORIGIN.east().above(i), Direction.NORTH);
            check(tick() && order.getLast().equals(ORIGIN.east().above(i)), "vertical sweep with still mouse");
        }
    }

    private static void alternateBends() throws Exception {
        client.remote = true;
        for (String obstacle : new String[]{"blocked", "chest", "torch", "slab", "both"}) {
            start(Blocks.STONE, Direction.UP, new Vec3(.94, 1, .94));
            switch (obstacle) {
                case "blocked" -> world.obstructed = ORIGIN.east();
                case "chest" -> world.cells.put(ORIGIN.east(), Blocks.CHEST.defaultBlockState());
                case "torch" -> world.cells.put(ORIGIN.east(), Blocks.TORCH.defaultBlockState());
                case "slab" -> world.cells.put(ORIGIN.east(), Blocks.STONE_SLAB.defaultBlockState());
                case "both" -> {
                    world.obstructed = ORIGIN.south();
                    world.cells.put(ORIGIN.east(), Blocks.CHEST.defaultBlockState());
                }
            }
            move(new Vec3(1.05, 1, 1.05));
            check(tick(), "hold during alternate bend");
            check(obstacle.equals("both") ? clicks == 0 :
                    order.equals(java.util.List.of(ORIGIN.south(), ORIGIN.east().south())),
                    "alternate bend " + obstacle + " " + order);
        }
        client.remote = false;
    }

    private static void levelRay() throws Exception {
        Vec3 beside = START.add(1, 0, -1);
        start(Blocks.STONE_SLAB, Direction.UP, beside);
        world.cells.put(ORIGIN.east().north(), Blocks.STONE.defaultBlockState());
        world.edge = ORIGIN;
        move(beside.add(.05, 0, 0));
        check(tick() && clicks == 0, "grounded above lower slab row ignores shifted ray");
        for (Block block : new Block[]{Blocks.STONE, Blocks.STONE_SLAB}) {
            double top = block == Blocks.STONE ? 1 : .5;
            start(block, Direction.UP, new Vec3(.75, top, .5));
            world.cells.put(ORIGIN.east().below(), Blocks.STONE.defaultBlockState());
            for (double x : new double[]{.9, 1.05, 1.20}) {
                move(new Vec3(x, top, .5));
                check(tick() && clicks == 0, "no automatic bridge over solid ground");
            }
        }
    }

    private static void floorExits() throws Exception {
        // Cross both boundaries before the first prediction, from every corner.
        for (boolean remote : new boolean[]{false, true})
        for (Direction x : new Direction[]{Direction.EAST, Direction.WEST})
        for (Direction z : new Direction[]{Direction.NORTH, Direction.SOUTH})
        for (Block block : new Block[]{Blocks.STONE, Blocks.STONE_SLAB}) {
            client.remote = remote;
            Vec3 centre = new Vec3(.5, block == Blocks.STONE ? 1 : .5, .5);
            start(block, Direction.UP, centre.relative(x, .44).relative(z, .44));
            world.checkBody = true;
            BlockPos bend = ORIGIN.relative(x), goal = bend.relative(z);
            move(centre.relative(x, .55).relative(z, .55));
            check(tick() && order.equals(java.util.List.of(bend, goal)),
                    "diagonal floor exit " + remote + "/" + x + "/" + z + "/" + block + " " + order);
            if (block == Blocks.STONE_SLAB) for (BlockPos cell : order)
                check(world.getBlockState(cell).getValue(BlockStateProperties.SLAB_TYPE) == SlabType.BOTTOM,
                        "lower half through bend");
            check(tick() && clicks == 2, "no repeat when stationary");
            ContinuousPlacement.acknowledge(world, clicks);
            move(centre.relative(x, .55).relative(z, 1.1));
            check(tick() && clicks == 3 && order.getLast().equals(goal.relative(z)), "continue after diagonal exit");
        }

        client.remote = true;
        for (Block block : new Block[]{Blocks.STONE, Blocks.STONE_SLAB})
        for (boolean diagonal : new boolean[]{false, true})
        for (boolean partial : new boolean[]{false, true})
        for (boolean pause : new boolean[]{false, true}) {
            double y = block == Blocks.STONE ? 1 : .5;
            start(block, Direction.UP, new Vec3(.75, y, diagonal ? .75 : .5));
            world.checkBody = true;
            sweepFloor(ORIGIN.north());
            sweepFloor(ORIGIN.north(2));
            for (double p : new double[]{.90, 1.05}) {
                move(new Vec3(p, y, diagonal ? p : .5));
                check(tick() && clicks == 2, "wait for one of three requests");
            }
            ContinuousPlacement.acknowledge(world, partial ? 0 : clicks);
            if (!pause) move(new Vec3(1.20, y, diagonal ? 1.20 : .5));
            check(tick() && clicks == (partial || !diagonal ? 3 : 4) && order.get(2).equals(ORIGIN.east()),
                    "exit from earlier cell after wait " + block + "/" + diagonal + "/" + partial + "/" + pause + " " + order);
            if (partial && diagonal) {
                check(tick() && clicks == 3, "one slot permits only the bend");
                ContinuousPlacement.acknowledge(world, 1);
                check(tick() && clicks == 4, "finish diagonal after second reply");
            }
            BlockPos goal = diagonal ? ORIGIN.east().south() : ORIGIN.east();
            check(order.getLast().equals(goal), "foot has support after reply");
            ContinuousPlacement.acknowledge(world, clicks);
            move(new Vec3(1.35, y, diagonal ? 1.35 : .5));
            check(tick() && clicks == (diagonal ? 4 : 3), "no replay after recovery");
        }
        client.remote = false;
    }

    private static void predictedBend() throws Exception {
        client.remote = true;
        start(Blocks.STONE, Direction.UP, new Vec3(.75, 1, .75));
        sweepFloor(ORIGIN.north());
        sweepFloor(ORIGIN.north(2));
        ContinuousPlacement.acknowledge(world, 0);
        move(new Vec3(.9, 1, .9));
        check(tick() && clicks == 3 && order.getLast().equals(ORIGIN.east()), "predict only bend with one slot");
        move(new Vec3(1.05, 1, 1.05));
        check(tick() && clicks == 3, "cross while bend is pending");
        ContinuousPlacement.acknowledge(world, 1);
        check(tick() && clicks == 4 && order.getLast().equals(ORIGIN.east().south()),
                "support current foot after predicted bend");
        client.remote = false;
    }

    private static void interruptedExits() throws Exception {
        client.remote = true;
        for (String interruption : new String[]{"return", "release", "sneak", "refused", "filled", "backed",
                "obstruction", "lost support", "beyond lip", "attack", "refused bend"}) {
            boolean diagonal = interruption.equals("refused bend");
            start(Blocks.STONE, Direction.UP, new Vec3(.94, 1, diagonal ? .94 : .5));
            sweepFloor(ORIGIN.north());
            sweepFloor(ORIGIN.north(2));
            move(new Vec3(1.05, 1, diagonal ? 1.05 : .5));
            check(tick() && clicks == 2, "exit waiting before " + interruption);
            switch (interruption) {
                case "return" -> move(new Vec3(.95, 1, .5));
                case "release" -> client.options.keyUse.setDown(false);
                case "sneak" -> rider.sneak = true;
                case "attack" -> client.options.keyAttack.setDown(true);
                case "refused" -> world.cells.remove(ORIGIN.north());
                case "filled" -> world.cells.put(ORIGIN.east(), Blocks.GLASS.defaultBlockState());
                case "backed" -> world.cells.put(ORIGIN.east().below(), Blocks.STONE.defaultBlockState());
                case "obstruction" -> world.obstructed = ORIGIN.east();
                case "lost support" -> world.cells.remove(ORIGIN);
                case "beyond lip" -> move(new Vec3(2.1, 1, .5));
                case "refused bend" -> {
                    ContinuousPlacement.acknowledge(world, 0);
                    check(tick() && clicks == 3 && order.getLast().equals(ORIGIN.east()), "bend used last slot");
                    world.cells.remove(ORIGIN.east());
                }
            }
            ContinuousPlacement.acknowledge(world, clicks);
            tick();
            int expected = diagonal ? 3 : 2;
            check(clicks == expected, "no stale exit on " + interruption);
            rider.sneak = false;
            client.options.keyAttack.setDown(false);
            tick();
            check(clicks == expected, "no replay after " + interruption);
        }
        client.remote = false;
    }

    private static void walkedCorners() throws Exception {
        start(Blocks.STONE, Direction.UP);
        world.edge = ORIGIN;
        move(START.add(.05, 0, 0));
        check(tick() && clicks == 0, "shifted east ray cannot force a premature step off a floor");
        move(START.add(.05, 0, .35));
        check(tick() && order.equals(java.util.List.of(ORIGIN.south())), "step south despite east ray");

        start(Blocks.STONE, Direction.UP, START.add(.43, 0, 0));
        move(START.add(.54, 0, 0));
        check(tick() && order.equals(java.util.List.of(ORIGIN.east())), "first stride crosses lip");

        for (boolean remote : new boolean[]{false, true})
        for (Block block : new Block[]{Blocks.STONE, Blocks.STONE_SLAB})
        for (Direction side : new Direction[]{Direction.NORTH, Direction.SOUTH}) {
            client.remote = remote;
            double y = block == Blocks.STONE ? 1 : .5;
            Vec3 from = new Vec3(-.5, y, .5);
            start(block, Direction.EAST, from);
            world.checkBody = true;
            ContinuousPlacement.bridge(new PlacementFeature.PlacementTarget(ORIGIN, Direction.EAST, MAIN, null, true));
            for (int i = 1; i <= 30; i++) {
                move(from.add(i * .1, 0, 0));
                check(tick(), "hold to corner");
                // Fill the three-request window, then wait until the centre
                // of the corner to retire it. That wait is not one long stride.
                if (remote && i == 29) ContinuousPlacement.acknowledge(world, clicks);
            }
            check(order.equals(java.util.List.of(ORIGIN.east(), ORIGIN.east(2))),
                    "no straight click before turn " + block + "/" + remote + " " + order);
            for (int i = 1; i <= 10; i++) {
                move(from.add(3, 0, 0).relative(side, i * .1));
                check(tick(), "keep holding through turn");
            }
            check(clicks == 3 && order.getLast().equals(ORIGIN.east(2).relative(side)),
                    "first click after turn " + side + " " + order);
        }
        client.remote = false;
    }

    private static void jumpToBridge() throws Exception {
        for (Block block : new Block[]{Blocks.STONE, Blocks.STONE_SLAB}) {
            boolean slab = block == Blocks.STONE_SLAB;
            double y = slab ? 0 : 1;
            double v = .42;
            // The first lower slab fits two ticks into the jump from the floor.
            // A jump starting on that slab instead can also clear the next half.
            while (y < .5) {
                y += v;
                v = (v - .08) * .98;
            }
            start(block, Direction.UP, new Vec3(.5, y, .5));
            world.checkBody = true;
            int height = slab ? 1 : 2;
            BlockPos landing = ORIGIN.atY(height - 1);
            for (int i = 0; i < 16; i++) {
                y += v;
                v = (v - .08) * .98;
                if (v < 0 && y <= height) break;
                rider.velocity = new Vec3(0, v, 0);
                move(new Vec3(.5, y, .5));
                point(ORIGIN, Direction.UP);
                check(tick() && clicks <= 1, "one pillar step per jump");
                if (clicks > 0) check(y >= height, "headroom for pillar step");
            }
            check(order.equals(java.util.List.of(landing)), "pillar lands on " + landing);
            if (slab) check(world.getBlockState(landing).getValue(BlockStateProperties.SLAB_TYPE) == SlabType.DOUBLE,
                    "jump completed lower slab");
            rider.velocity = Vec3.ZERO;
            move(new Vec3(.5, height, .5));
            check(tick() && clicks == 1, "no extra step at landing");
            if (slab) {
                world.obstructed = landing.east();
                move(new Vec3(.68, height, .5));
                check(tick() && clicks == 1, "wait while still inside landing");
                move(new Vec3(.86, height, .5));
                check(tick() && clicks == 1, "occupied slab bridge step waits");
                world.obstructed = null;
            }
            for (int i = 1; i <= 2; i++) {
                move(new Vec3(i == 1 && slab ? .97 : i - .25, i == 2 && slab ? .5 : height, .5));
                check(tick() && clicks == i + 1 && world.getBlockState(landing.east(i)).is(block),
                        "bridge after jump " + block + " step " + i);
                if (slab) check(world.getBlockState(landing.east(i)).getValueOrElse(BlockStateProperties.SLAB_TYPE, null)
                        == SlabType.BOTTOM, "bridge resumes as bottom slabs");
            }
        }
        start(Blocks.STONE, Direction.UP, START.add(1, -.25, 0));
        world.checkBody = true;
        sampleCell(ORIGIN.east(), Direction.UP);
        check(tick() && clicks == 0 && world.collisions > 0, "body blocks floor sweep");
        move(START.add(1, 0, 0));
        sampleCell(ORIGIN.east(), Direction.UP);
        check(tick() && clicks == 1, "floor clears feet");
    }

    static final class TestMouse extends MouseHandler {
        TestMouse() { super(null); }
        public void releaseMouse() {}
        public void grabMouse() {}
    }

    static final class TestScreen extends net.minecraft.client.gui.screens.Screen {
        TestScreen() { super(null); }
        protected void setInitialFocus() {}
        public void triggerImmediateNarration(boolean b) {}
        public void onClose() {}
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    static void menuProbe() throws Exception {
        set(Minecraft.class, client, "mouseHandler", blank(TestMouse.class));
        set(Minecraft.class, client, "lastInputType", InputType.MOUSE);
        // The disposable test JVM has no running Fabric instance. Supply only
        // Axiom's presence and an empty set of competing build capabilities.
        var loader = net.fabricmc.loader.api.FabricLoader.getInstance();
        var mods = loader.getClass().getDeclaredField("modMap");
        mods.setAccessible(true);
        ((java.util.Map) mods.get(loader)).put("axiom", null);
        var guard = io.github.hiveko.placementtweaks.client.integrations.AxiomPlacement.class;
        set(guard, null, "checks", new java.lang.invoke.MethodHandle[0]);
        var type = Class.forName("com.moulberry.axiom.ContextMenuManager");
        var manager = type.getMethod("getInstance").invoke(null);
        var open = type.getMethod("open", net.minecraft.client.gui.screens.Screen.class);
        var close = type.getMethod("close");
        var active = type.getMethod("isActive");
        check(!io.github.hiveko.placementtweaks.client.integrations.AxiomPlacement.busy(), "Axiom idle");
        var original = client.options.keyUse;
        for (boolean toggle : new boolean[]{false, true}) for (String action : new String[]{"walk", "fly", "sweep", "waiting"}) {
            original.setDown(false);
            ContinuousPlacement.endTick(client);
            var key = blank(ToggleKeyMapping.class);
            set(ToggleKeyMapping.class, key, "needsToggle", (java.util.function.BooleanSupplier) () -> toggle);
            set(Options.class, client.options, "keyUse", key);
            boolean walk = action.equals("walk");
            client.remote = action.equals("waiting");
            start(Blocks.STONE, walk ? Direction.EAST : Direction.UP,
                    walk ? START.add(-1,0,0) : START.add(0,1,0), !walk);
            if (client.remote) {
                sampleCell(ORIGIN.east(), Direction.UP);
                sampleCell(ORIGIN.east().south(), Direction.UP);
                sampleCell(ORIGIN.east(2).south(), Direction.UP);
                check(tick() && clicks == 2, "queue full before context menu");
            }
            int before = clicks;
            check(key.isDown(), "Use must initially be held");
            var menu = blank(TestScreen.class);
            set(net.minecraft.client.gui.screens.Screen.class, menu, "minecraft", client);
            open.invoke(manager, menu);
            if (client.remote) ContinuousPlacement.acknowledge(world, clicks);
            check((boolean)active.invoke(manager) && client.gui.screen() == null, "Axiom overlay");
            check(io.github.hiveko.placementtweaks.client.integrations.AxiomPlacement.busy(), "Axiom owns the menu");
            boolean down = key.isDown();
            check(down == toggle, "Axiom key release in Hold and Toggle");
            for (int i = 1; i <= 3; i++) {
                if (walk) move(START.add(i-1+.25,0,0));
                if (action.equals("fly")) move(START.add(i,1,0));
                if (action.equals("sweep")) sampleCell(ORIGIN.east(i),Direction.UP);
                if (!client.remote) ContinuousPlacement.sample(client);
                if (key.isDown()) tick();
                else ContinuousPlacement.endTick(client);
            }
            int during = clicks - before;
            close.invoke(manager);
            check(!(boolean)active.invoke(manager), "menu closed");
            move(START.add(4,walk ? 0 : 1,0));
            if (key.isDown()) tick(); else ContinuousPlacement.endTick(client);
            System.out.printf("MENU toggle=%b action=%s keyAfterOpen=%b during=%d after=%d%n",
                    toggle, action, down, during, clicks - before - during);
            check(clicks == before, "menu cancels held action with no delayed placement");
            if (key.isDown()) key.setDown(true);
            ContinuousPlacement.endTick(client);
            start(Blocks.STONE, Direction.UP, START.add(0, 1, 0), true);
            move(START.add(1,1,0));
            check(tick() && clicks == 1, "fresh use after menu works");
            set(Options.class, client.options, "keyUse", original);
            client.remote = false;
        }
    }

    private static void cancelDelayedSweep() throws Exception {
        client.remote = true;
        var a = ORIGIN.east();
        var b = a.south();
        var queued = b.east();
        var goal = queued.south();
        for (boolean fly : new boolean[]{true, false})
        for (String reason : new String[]{"none", "release", "shift", "attack", "skip", "mob", "miss",
                "own", "slot", "changed", "filled", "obstructed", "refused", "expired", "disabled"}) {
            // On a ceiling, where the path is free
            Direction face = Direction.DOWN;
            Vec3 feet = START.add(0, -3.5, 0);
            start(Blocks.STONE, face, feet, fly);
            sampleCell(a, face);
            sampleCell(b, face);
            sampleCell(queued, face);
            sampleCell(goal, face);
            check(tick() && order.equals(java.util.List.of(a, b)), "initial window on " + reason);
            var config = io.github.hiveko.placementtweaks.PlacementTweaks.getInstance().config;
            switch (reason) {
                case "release" -> {
                    client.options.keyUse.setDown(false);
                    ContinuousPlacement.endTick(client);
                    client.options.keyUse.setDown(true);
                }
                case "shift" -> { rider.sneak = true; tick(); rider.sneak = false; }
                case "attack" -> {
                    client.options.keyAttack.setDown(true);
                    ContinuousPlacement.sample(client);
                    client.options.keyAttack.setDown(false);
                }
                case "skip" -> ContinuousPlacement.endTick(client);
                case "mob" -> {
                    client.hitResult = new net.minecraft.world.phys.EntityHitResult(rider, feet);
                    ContinuousPlacement.sample(client);
                }
                case "miss" -> { move(feet); tick(); }
                case "own" -> point(a, Direction.NORTH);
                case "slot" -> { rider.bag.setSelectedSlot(1); tick(); rider.bag.setSelectedSlot(0); }
                case "changed" -> world.cells.put(queued.above(), Blocks.STONE.defaultBlockState());
                case "filled" -> world.cells.put(queued, Blocks.GLASS.defaultBlockState());
                case "obstructed" -> world.obstructed = queued;
                case "refused" -> world.cells.remove(a);
                case "expired" -> {
                    for (int i = 0; i < 18; i++) {
                        sampleCell(goal, face);
                        check(tick() && clicks == 2, "server stalled");
                    }
                }
                case "disabled" -> { config.continuousPlacement = false; tick(); config.continuousPlacement = true; }
            }
            ContinuousPlacement.acknowledge(world, 2);
            sampleCell(goal, face);
            tick();
            check(order.contains(queued) == reason.equals("none"), "delayed hit guard " + reason);
            if (reason.equals("none")) check(order.equals(java.util.List.of(a,b,queued,goal)), "resume in order");
            if (java.util.Set.of("refused","release","slot","disabled").contains(reason))
                check(clicks == 2, "no interaction after " + reason);
        }
        client.remote = false;
    }

    private static void latencyProbe() throws Exception {
        int scenarios = 0;
        // Delay 0 uses the integrated path. -1 batches cumulative replies at uneven intervals.
        // Free paths on a ceiling. On the ground a hold draws straight lines, there one to each side.
        for (Direction face : new Direction[]{Direction.DOWN, Direction.UP})
        for (Block block : new Block[]{Blocks.STONE, Blocks.STONE_SLAB})
        for (boolean flying : new boolean[]{false, true})
        for (boolean settled : new boolean[]{false, true})
        for (boolean stair : new boolean[]{true, false})
        for (int pace : new int[]{0, 1, 2}) for (int delay : new int[]{0, 1, 2, 3, 4, 6, 8, -1}) {
            client.remote = delay != 0;
            Vec3 feet = face == Direction.DOWN ? new Vec3(2.5, -2.5, 2.5)
                    : flying ? new Vec3(2.5, 1.75, 2.5) : new Vec3(1.75, 1, 3.25);
            start(block, face, feet, flying, false, block == Blocks.STONE_SLAB && face == Direction.DOWN);
            world.checkBody = true;
            if (settled && client.remote) ContinuousPlacement.acknowledge(world, 0);
            if (!flying && face == Direction.UP) world.cells.put(new BlockPos(1, 0, 3), Blocks.STONE.defaultBlockState());
            for (int x = 0; x <= 4; x++) for (int z = 0; z <= 4; z++)
                world.cells.put(new BlockPos(x, -face.getStepY(), z), Blocks.GLASS.defaultBlockState());
            var route = new java.util.ArrayList<BlockPos>();
            for (int i = 1; i <= 4; i++) {
                if (face == Direction.UP) {
                    route.add(stair ? new BlockPos(i, 0, 0) : new BlockPos(0, 0, i));
                    continue;
                }
                if (stair) route.add(new BlockPos(i, 0, i - 1));
                route.add(new BlockPos(i, 0, i));
            }
            int[] sent = new int[41];
            int outstanding = 0, ack = settled ? 0 : -1, maxBatch = 0;
            for (int t = 1; t <= 40; t++) {
                int lag = delay < 0 ? (t % 5 == 0 ? 2 : 8) : delay;
                if (lag > 0 && t >= lag && sent[t - lag] > ack) {
                    ack = sent[t - lag];
                    ContinuousPlacement.acknowledge(world, ack);
                }
                for (int f = 0; f < Math.max(1, pace); f++) {
                    int idx = Math.min(route.size() - 1, pace == 0 ? (t - 1) / 2 : (t - 1) * pace + f);
                    sampleCell(route.get(idx), face);
                }
                int before = clicks;
                check(tick(), "row stopped");
                sent[t] = clicks;
                maxBatch = Math.max(maxBatch, clicks - before);
                if (client.remote) {
                    outstanding = Math.max(outstanding, clicks - ack);
                    check(clicks - ack <= (flying && ack >= 0 ? 6 : 3), "pending window");
                }
            }
            check(maxBatch <= 3 && outstanding <= (flying ? 6 : 3), "budget exceeded");
            check(world.collisions == 0 && clicks == order.size(), "unexpected collision");
            check(order.equals(route), "path mismatch " + face + " " + block + " flying=" + flying + " settled=" + settled
                    + " stair=" + stair + " pace=" + pace + " delay=" + delay + " got " + order);
            if (block == Blocks.STONE_SLAB) for (BlockPos pos : route)
                check(world.getBlockState(pos).getValue(BlockStateProperties.SLAB_TYPE) == world.getBlockState(ORIGIN).getValue(BlockStateProperties.SLAB_TYPE), "slab half");
            scenarios++;
        }
        System.out.println("PASS " + scenarios + " sweep scenarios");
        client.remote = false;
    }

    public static void main(String[] args) throws Exception {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        client = blank(Client.class);
        set(Minecraft.class, null, "instance", client);
        set(Minecraft.class, client, "options", blank(Options.class));
        set(Minecraft.class, client, "gui", blank(Gui.class));
        for (String key : new String[]{"keyUse", "keyAttack", "keyJump"})
            set(Options.class, client.options, key, blank(KeyMapping.class));
        rider = blank(Rider.class);
        set(Entity.class, rider, "eyeHeight", 1.62f);
        rider.abilities = new Abilities();
        rider.bag = blank(Inventory.class);
        world = blank(World.class);
        world.cells = new HashMap<>();
        world.border = new WorldBorder();
        client.level = world;
        client.player = rider;
        client.gameMode = blank(Mode.class);
        if (args.length > 0 && args[0].equals("axiom")) {
            rider.creative = true;
            menuProbe();
            System.out.println("PASS " + checks + " Axiom menu assertions");
            return;
        }

        start(Blocks.STONE, Direction.EAST, START.add(-1, 0, 0));
        rider.sneak = true;
        move(START.add(.4, 0, 0));
        check(tick() && clicks == 0, "paused");
        rider.sneak = false;
        check(tick() && clicks == 0, "no delayed step on release");
        move(START.add(.49, 0, 0));
        check(tick() && clicks == 1, "resume on movement");
        client.options.keyUse.setDown(false);
        ContinuousPlacement.endTick(client);
        check(!tick(), "release hands Use back to vanilla");

        for (Block block : new Block[]{Blocks.SAND, Blocks.GRAVEL}) {
            start(block, Direction.UP);
            check(!tick() && clicks == 0, "fall through air yields normal repeat");
            world.cells.put(ORIGIN.below(), Blocks.WATER.defaultBlockState());
            ContinuousPlacement.beginClick();
            world.cells.remove(ORIGIN);
            var context = new BlockPlaceContext(rider, MAIN, rider.stack,
                    new BlockHitResult(Vec3.atCenterOf(ORIGIN), Direction.UP, ORIGIN, false));
            world.cells.put(ORIGIN, block.defaultBlockState());
            ContinuousPlacement.placed(context, (BlockItem) rider.stack.getItem());
            check(!tick() && clicks == 0, "fall through water yields normal repeat");
            world.cells.put(ORIGIN.below(), Blocks.STONE.defaultBlockState());
            ContinuousPlacement.beginClick();
            ContinuousPlacement.placed(context, (BlockItem) rider.stack.getItem());
            check(tick(), "supported gravity block keeps assistance");
            world.cells.remove(ORIGIN);
            check(!tick() && clicks == 0, "sand fell after start");
        }

        for (Block block : new Block[]{Blocks.STONE, Blocks.STONE_SLAB}) {
            start(block, Direction.UP);
            rider.abilities.flying = true;
            world.cells.put(ORIGIN.east(), Blocks.GLASS.defaultBlockState());
            move(START.add(1, 0, 0));
            check(tick() && clicks == 0, "foreign block consumes movement only");
            move(START.add(2, 0, 0));
            check(tick() && clicks == 1 && world.getBlockState(ORIGIN.east(2)).is(block), "row beyond glass");
            check(world.getBlockState(ORIGIN.east()).is(Blocks.GLASS), "retain glass");
        }

        for (Direction face : new Direction[]{Direction.NORTH, Direction.UP}) {
            Vec3 feet = START.add(0, 0, -2);
            start(Blocks.STONE, face, feet);
            rider.abilities.flying = true;
            BlockPos base = ORIGIN.east().relative(face.getOpposite());
            world.cells.put(base, Blocks.GRASS_BLOCK.defaultBlockState());
            client.hitResult = new BlockHitResult(Vec3.atCenterOf(base), face, base, false);
            check(tick() && clicks == 1 && world.getBlockState(ORIGIN.east()).is(Blocks.STONE), "sweep into place");
            move(feet.relative(face, 1));
            check(tick() && clicks == 1, "no extra layer after sweeping " + face + " " + order + " " + clicks);
            move(feet.relative(face, 1).relative(Direction.EAST, 1));
            check(tick() && clicks == 2 && world.getBlockState(ORIGIN.east(2)).is(Blocks.STONE), "follow plane");
        }

        start(Blocks.STONE, Direction.UP);
        world.edge = ORIGIN;
        rider.velocity = new Vec3(0, .2, 0);
        move(START.add(.25, .6, 0));
        check(tick() && clicks == 1 && world.getBlockState(ORIGIN.east()).is(Blocks.STONE), "jumping edge handoff");
        rider.velocity = Vec3.ZERO;
        move(START.add(1.25, 0, 0));
        check(tick() && clicks == 2 && world.getBlockState(ORIGIN.east(2)).is(Blocks.STONE), "bridge after jump");

        start(Blocks.STONE, Direction.UP);
        world.edge = ORIGIN;
        rider.velocity = new Vec3(0, .2, 0);
        rider.sneak = true;
        move(START.add(.25, .6, 0));
        check(tick() && clicks == 0, "sneak at edge");
        rider.sneak = false;
        check(tick() && clicks == 0, "no stationary handoff");
        move(START.add(.3, .6, 0));
        check(tick() && clicks == 1, "resume edge handoff");

        for (Block block : new Block[]{Blocks.STONE, Blocks.STONE_SLAB}) {
            start(block, Direction.UP);
            double height = block == Blocks.STONE ? 1 : .5;
            move(new Vec3(.5, height, .5));
            for (int i = 1; i <= 2; i++) world.cells.put(ORIGIN.south(i).below(), Blocks.STONE.defaultBlockState());
            BlockPos far = ORIGIN.south(2).below();
            client.hitResult = new BlockHitResult(Vec3.atCenterOf(far), Direction.UP, far, false);
            check(tick() && clicks == 2, "sweep two floor cells");
            move(new Vec3(.75, height, .5));
            check(tick() && clicks == 3 && world.getBlockState(ORIGIN.east()).is(block),
                    "leave earlier support before foot crosses lip");
        }

        distantEdge();
        descendInFlight();
        distantFlight();
        takeoff();
        corners();
        changeSurface();
        samplingGuards();
        sideFlights();
        logFlights();
        returnSweep();
        hover();
        predictionWhileAiming();
        interruptedSweep();
        jumpToBridge();
        walkedCorners();
        floorExits();
        interruptedExits();
        predictedBend();
        groundedApproach();
        straightSupports();
        uprightCorners();
        approachLip();
        recoverLip();
        activeBridge();
        delayedSlabPillar();
        fixedAim();
        verticalAim();
        alternateBends();
        levelRay();
        rider.creative = true;
        latencyProbe();
        cancelDelayedSweep();
        rider.creative = false;

        client.remote = true;
        takeoffWithPendingRequests();
        start(Blocks.STONE, Direction.UP);
        world.edge = ORIGIN;
        rider.velocity = new Vec3(0, .2, 0);
        move(START.add(.25, .6, 0));
        check(tick() && clicks == 1, "same hand bridges after jump on remote");
        world.cells.remove(ORIGIN);
        ContinuousPlacement.acknowledge(world, 1);
        move(START.add(1.25, 0, 0));
        check(tick() && clicks == 1, "edge transition preserves initial pending placement");
        client.remote = false;
        var cfg = io.github.hiveko.placementtweaks.PlacementTweaks.getInstance().config;
        cfg.continuousPlacement = false;
        start(Blocks.STONE, Direction.UP);
        check(!tick() && clicks == 0, "rows disabled");
        cfg.continuousPlacement = true;
        start(Blocks.STONE, Direction.UP);
        cfg.enabled = false;
        check(!tick() && clicks == 0, "disable during hold");
        cfg.enabled = true;

        System.out.println("PASS " + checks + " controller assertions");
    }
}
