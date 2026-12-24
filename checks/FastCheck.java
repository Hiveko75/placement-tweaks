package io.github.hiveko.placementtweaks.client.feature;

import io.github.hiveko.placementtweaks.PlacementTweaks;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.TreeSet;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.component.PatchedDataComponentMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Abilities;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.block.state.properties.DoorHingeSide;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

/**
 * Fast placement in a disposable JVM: the game's own shapes and rays, five frames per tick, and the game's order of pick,
 * click and held repeat written out in {@link #tick}. No window, save, packets or mixins.
 */
public final class FastCheck {
    private static final InteractionHand MAIN = InteractionHand.MAIN_HAND;
    private static final int FRAMES = 5;
    private static int checks;
    private static Client client;
    private static Rider rider;
    private static World world;
    private static int delay, presses, entityClicks, airUses;
    private static final List<BlockPos> placed = new ArrayList<>(), opened = new ArrayList<>(), used = new ArrayList<>();
    // Every cell that changed. Axiom's Fast Place does not try these again.
    private static final java.util.Set<BlockPos> changed = new java.util.HashSet<>();
    private static BlockPos[] partner;
    private static boolean mob, fastPlace, edges;
    private static double reach = 5;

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
        if (!ok) throw new AssertionError(what + " | placed " + placed + " opened " + opened + " used " + used);
        checks++;
    }

    static final class Client extends Minecraft {
        Client() { super(null); }
        public boolean isWindowActive() { return true; }
        public boolean isPaused() { return false; }
        public boolean isLocalServer() { return true; }
        public Entity getCameraEntity() { return player; }
    }

    static final class World extends ClientLevel implements PredictionSource {
        World() { super(null, null, null, null, 0, 0, null, 0); }
        HashMap<BlockPos, BlockState> cells;
        WorldBorder border;
        public int placementtweaks$currentSequence() { return 0; }
        public boolean isOutsideBuildHeight(BlockPos pos) { return false; }
        public WorldBorder getWorldBorder() { return border; }
        public boolean isLoaded(BlockPos pos) { return true; }
        public boolean isClientSide() { return true; }
        public int getMinY() { return -64; }
        public int getHeight() { return 384; }
        public int getMaxY() { return 319; }
        public boolean hasNeighborSignal(BlockPos pos) { return false; }
        public BlockState getBlockState(BlockPos pos) { return cells.getOrDefault(pos, Blocks.AIR.defaultBlockState()); }
        public FluidState getFluidState(BlockPos pos) { return getBlockState(pos).getFluidState(); }
        public boolean isUnobstructed(BlockState state, BlockPos pos, CollisionContext ctx) {
            Vec3 feet = rider.position();
            var body = new AABB(feet.x - .3, feet.y, feet.z - .3, feet.x + .3, feet.y + 1.8, feet.z + .3);
            for (AABB box : state.getCollisionShape(this, pos, CollisionContext.empty()).toAabbs())
                if (body.intersects(box.move(pos))) return false;
            return true;
        }
    }

    static final class Rider extends LocalPlayer {
        Rider() { super(null, null, null, null, null, null, false, null, null); }
        boolean sneak, using;
        Inventory bag;
        ItemStack main, off;
        Abilities abilities;
        public Inventory getInventory() { return bag; }
        public Abilities getAbilities() { return abilities; }
        public net.minecraft.world.entity.Pose getPose() { return net.minecraft.world.entity.Pose.STANDING; }
        public Level level() { return world; }
        public boolean isShiftKeyDown() { return sneak; }
        public boolean isUsingItem() { return using; }
        public boolean isHandsBusy() { return false; }
        public boolean isAlive() { return true; }
        public boolean isSpectator() { return false; }
        public boolean isCreative() { return true; }
        public boolean hasInfiniteMaterials() { return true; }
        public void itemUsed(InteractionHand hand) {}
        public ItemStack getItemInHand(InteractionHand h) { return h == MAIN ? main : off; }
        public ItemStack getMainHandItem() { return main; }
        public ItemStack getOffhandItem() { return off; }
        public boolean mayUseItemAt(BlockPos p, Direction d, ItemStack s) { return true; }
        public boolean isWithinBlockInteractionRange(BlockPos p, double extra) {
            return new AABB(p).distanceToSqr(getEyePosition()) <= reach * reach;
        }
        public double blockInteractionRange() { return reach; }
        Vec3 velocity;
        public Vec3 getDeltaMovement() { return velocity; }
        public boolean onGround() { return true; }
        public BlockPos blockPosition() { return BlockPos.containing(position()); }
        public boolean swing(InteractionHand h, SwingAnimation a, boolean local) { return true; }
    }

    static final class Mode extends MultiPlayerGameMode {
        Mode() { super(null, null); }
        public boolean isDestroying() { return false; }
        // As GameModeMixin does it
        public InteractionResult useItemOn(LocalPlayer player, InteractionHand hand, BlockHitResult hit) {
            if (!InteractionGuard.enterClick(hit.getBlockPos())) return InteractionResult.FAIL;
            try {
                return perform(player, hand, hit);
            } finally {
                InteractionGuard.leaveClick();
            }
        }
        private InteractionResult perform(LocalPlayer player, InteractionHand hand, BlockHitResult hit) {
            ItemStack stack = rider.getItemInHand(hand);
            BlockPos pos = hit.getBlockPos();
            BlockState state = world.getBlockState(pos);
            if (!rider.sneak && FastPlacement.reacts(state)) {
                opened.add(pos);
                swing(pos, state);
                InteractionGuard.interacted(pos);
                // The other half of a double door, clicked from inside this click
                if (partner != null && pos.equals(partner[0])) useItemOn(player, hand, new BlockHitResult(Vec3.atCenterOf(partner[1]), hit.getDirection(), partner[1], false));
                return InteractionResult.SUCCESS;
            }
            if (stack.isEmpty() || stack.getItem() instanceof BucketItem) return InteractionResult.PASS;
            if (!(stack.getItem() instanceof BlockItem item)) {
                if (stack.getItem() == Items.IRON_PICKAXE) return InteractionResult.PASS;
                // A shovel makes paths of grass. The other items work on any block.
                if (stack.getItem() == Items.IRON_SHOVEL) {
                    if (!state.is(Blocks.GRASS_BLOCK)) return InteractionResult.PASS;
                    world.cells.put(pos, Blocks.DIRT_PATH.defaultBlockState());
                }
                used.add(pos);
                return InteractionResult.SUCCESS;
            }
            var context = new BlockPlaceContext(player, hand, stack, hit);
            if (!context.canPlace()) return InteractionResult.FAIL;
            BlockState after = item.getBlock().getStateForPlacement(context);
            BlockPos cell = context.getClickedPos();
            if (after == null || after.getBlock() instanceof DoorBlock && !after.canSurvive(world, cell) || !world.isUnobstructed(after, cell, CollisionContext.empty())) return InteractionResult.FAIL;
            world.cells.put(cell, after);
            placed.add(cell);
            changed.add(cell);
            if (after.getBlock() instanceof BedBlock)
                world.cells.put(cell.relative(after.getValue(BedBlock.FACING)), after.setValue(BedBlock.PART, BedPart.HEAD));
            if (after.getBlock() instanceof DoorBlock) world.cells.put(cell.above(), after.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
            // As PlacedBlockMixin does it
            FastPlacement.placed(context, item);
            ContinuousPlacement.placed(context, item);
            return InteractionResult.SUCCESS;
        }
        private void swing(BlockPos pos, BlockState state) {
            if (!state.hasProperty(BlockStateProperties.OPEN)) return;
            for (BlockPos p : state.getBlock() instanceof DoorBlock ? new BlockPos[]{pos, pos.above(), pos.below()} : new BlockPos[]{pos}) {
                BlockState other = world.getBlockState(p);
                if (other.is(state.getBlock())) world.cells.put(p, other.setValue(BlockStateProperties.OPEN, !state.getValue(BlockStateProperties.OPEN)));
                changed.add(p);
            }
        }
        public InteractionResult useItem(Player player, InteractionHand hand) {
            airUses++;
            return InteractionResult.SUCCESS;
        }
    }

    private static ItemStack stack(Item item) {
        try {
            var ctor = ItemStack.class.getDeclaredConstructor(Holder.class, int.class, PatchedDataComponentMap.class);
            ctor.setAccessible(true);
            return ctor.newInstance(BuiltInRegistries.ITEM.wrapAsHolder(item), 1, new PatchedDataComponentMap(DataComponentMap.EMPTY));
        } catch (ReflectiveOperationException error) {
            throw new AssertionError(error);
        }
    }

    // --- the game's side -------------------------------------------------------------------------------------------

    private static void pick() {
        InteractionGuard.beforePick(client.options.keyUse.isDown(), presses);
        Vec3 eye = rider.getEyePosition(), end = eye.add(Vec3.directionFromRotation(rider.getXRot(), rider.getYRot()).scale(5));
        client.hitResult = mob ? new EntityHitResult(rider, eye)
                : world.clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, CollisionContext.empty()));
        ContinuousPlacement.sample(client);
        FastPlacement.sample(client);
    }

    private static void startUseItem() {
        if (InteractionGuard.blocks(client)) return;
        if (fastPlace && axiomFastPlace()) {
            delay = 4;
            return;
        }
        delay = 4;
        FastPlacement.clicked(client);
        if (client.hitResult.getType() == HitResult.Type.ENTITY) {
            entityClicks++;
            return;
        }
        for (InteractionHand hand : InteractionHand.values()) {
            if (client.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) {
                InteractionResult result = client.gameMode.useItemOn(rider, hand, hit);
                if (result instanceof InteractionResult.Success || result instanceof InteractionResult.Fail) return;
            }
            // The mod's own placement at an edge, as Fabric's event calls it for a click in the air
            if (edges && PlacementFeature.useItem(rider, world, hand).consumesAction()) return;
            if (rider.getItemInHand(hand).getItem() instanceof BucketItem) {
                client.gameMode.useItem(rider, hand);
                return;
            }
        }
    }

    /**
     * Axiom 6.2.1 with Fast Place on, as its code reads: 129 rays from the last view to this one within one call, each new
     * face clicked unless the cell has changed before. A door that opens counts as a change, so the rays go on through it.
     */
    private static boolean axiomFastPlace() {
        boolean done = false;
        var tried = new java.util.HashSet<String>();
        Vec3 eye = rider.getEyePosition(), end = eye.add(Vec3.directionFromRotation(rider.getXRot(), rider.getYRot()).scale(5));
        for (int i = 0; i <= 128; i++) {
            BlockHitResult hit = world.clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, CollisionContext.empty()));
            if (!tried.add(hit.getBlockPos().asLong() + " " + hit.getDirection())) continue;
            if (hit.getType() != HitResult.Type.BLOCK || changed.contains(hit.getBlockPos())) continue;
            if (client.gameMode.useItemOn(rider, MAIN, hit).consumesAction()) done = true;
        }
        return done;
    }

    private interface Move { void at(double t) throws Exception; }

    /** One tick: frames while the view and the player move, then the game's order in Minecraft.tick. */
    private static void tick(int n, Move move) throws Exception {
        for (int f = 1; f <= FRAMES; f++) {
            move.at(n + (double) f / FRAMES);
            pick();
        }
        rider.tickCount++;
        if (delay > 0) delay--;
        pick();
        while (presses > 0) {
            presses--;
            ContinuousPlacement.beginClick();
            FastPlacement.press();
            startUseItem();
        }
        if (client.options.keyUse.isDown()) {
            int seen = ContinuousPlacement.repeat(client) || FastPlacement.repeat(client) ? 1 : delay;
            if (seen == 0 && !rider.using) {
                ContinuousPlacement.beginClick();
                startUseItem();
            }
        }
        ContinuousPlacement.endTick(client);
        FastPlacement.endTick(client);
    }

    private static void run(int ticks, Move move) throws Exception {
        for (int i = 0; i < ticks; i++) tick(i, move);
    }

    private static void reset(Item main, Item off) throws Exception {
        client.options.keyUse.setDown(false);
        ContinuousPlacement.endTick(client);
        FastPlacement.endTick(client);
        InteractionGuard.beforePick(false, 0);
        world.cells.clear();
        for (List<?> list : List.of(placed, opened, used)) list.clear();
        delay = entityClicks = airUses = 0;
        mob = fastPlace = rider.sneak = rider.using = false;
        partner = null;
        edges = rider.abilities.flying = false;
        reach = 5;
        rider.velocity = Vec3.ZERO;
        changed.clear();
        rider.main = main == null ? ItemStack.EMPTY : stack(main);
        rider.off = off == null ? ItemStack.EMPTY : stack(off);
        if (main == Items.IRON_SHOVEL) rider.main.set(DataComponents.BLOCK_TRANSFORMER, Holder.direct(null));
        rider.bag.setSelectedSlot(0);
        stand(.5, 0, .5);
        var defaults = new io.github.hiveko.placementtweaks.config.PlacementTweaksConfig();
        for (var field : defaults.getClass().getFields()) field.set(PlacementTweaks.getInstance().config, field.get(defaults));
    }

    private static void press() {
        client.options.keyUse.setDown(true);
        presses = 1;
    }

    private static void floor(Block block, int from, int to) {
        for (int x = -3; x <= 3; x++) for (int z = from; z <= to; z++) world.cells.put(new BlockPos(x, -1, z), block.defaultBlockState());
    }

    private static void stand(double x, double y, double z) throws Exception {
        set(Entity.class, rider, "position", new Vec3(x, y, z));
        rider.mainSupportingBlockPos = java.util.Optional.of(BlockPos.containing(x, y - .001, z));
    }

    /** Look at a point of the world. */
    private static void look(double x, double y, double z) {
        Vec3 d = new Vec3(x, y, z).subtract(rider.getEyePosition());
        rider.setYRot((float) Math.toDegrees(Math.atan2(-d.x, d.z)));
        rider.setXRot((float) -Math.toDegrees(Math.atan2(d.y, Math.sqrt(d.x * d.x + d.z * d.z))));
    }

    /** Hold Use on the floor four blocks away and turn the view towards the player within the given time. */
    private static void sweep(int ticks, double moving) throws Exception {
        look(.5, 0, 4.5);
        press();
        tick(0, t -> {}); // the game handles a click at its next tick, wherever the crosshair is by then
        run(ticks, t -> look(.5, 0, 4.5 - Math.min(3, t * 3 / moving)));
    }

    /** The floor cells in a line that got a block, and nothing anywhere else. */
    private static void onlyLine(int from, int to, String what) {
        for (BlockPos pos : placed) check(pos.getY() == 0 && pos.getX() == 0 && pos.getZ() >= from && pos.getZ() <= to, what + ": stray " + pos);
        for (int z = from; z <= to; z++) check(placed.contains(new BlockPos(0, 0, z)), what + ": gap at " + z);
        check(placed.size() == to - from + 1, what + ": count");
    }

    // --- cases ----------------------------------------------------------------------------------------------------

    // Not a constant: the registries are filled in main.
    private static Block[] kinds() {
        return new Block[]{Blocks.OAK_STAIRS, Blocks.OAK_FENCE, Blocks.COBBLESTONE_WALL, Blocks.GLASS_PANE,
                Blocks.TORCH, Blocks.OAK_PRESSURE_PLATE, Blocks.RAIL, Blocks.DANDELION, Blocks.CANDLE};
    }

    private static void sweeps() throws Exception {
        for (Block block : kinds()) {
            for (int speed : new int[]{4, 8, 20}) {
                reset(block.asItem(), null);
                floor(Blocks.GRASS_BLOCK, -4, 8);
                sweep(speed + 4, speed);
                onlyLine(1, 4, block + " swept in " + speed + " ticks");
            }
            // The game alone places one every four ticks and leaves gaps.
            reset(block.asItem(), null);
            PlacementTweaks.getInstance().config.fastPlacement = false;
            floor(Blocks.GRASS_BLOCK, -4, 8);
            sweep(4, 4);
            check(placed.size() <= 2, block + " at the game's own pace without the switch");
        }
    }

    private static void away() throws Exception {
        for (Block block : kinds()) {
            // Away from the player the new block is in front of the floor. No second layer on it or its sides.
            reset(block.asItem(), null);
            floor(Blocks.GRASS_BLOCK, -4, 8);
            look(.5, 0, 1.6);
            press();
            run(30, t -> look(.5, 0, 1.6 + Math.min(3, t * 3 / 20)));
            for (BlockPos pos : placed) check(pos.getY() == 0 && pos.getX() == 0, block + " swept away: stray " + pos);
            check(placed.size() >= 2, block + " swept away reaches further cells");
        }
    }

    private static void still() throws Exception {
        for (Block block : kinds()) for (boolean sneak : new boolean[]{false, true}) {
            reset(block.asItem(), null);
            floor(Blocks.GRASS_BLOCK, -4, 8);
            rider.sneak = sneak;
            look(.5, 0, 2.5);
            press();
            run(40, t -> {});
            check(placed.size() == 1, block + " held on one spot places once");
        }
    }

    /** Sneak backwards off a block and hold Use on the side of the last one, the usual way to bridge. */
    private static void backwards() throws Exception {
        for (Block block : new Block[]{Blocks.OAK_STAIRS, Blocks.STONE, Blocks.STONE_SLAB, Blocks.OAK_FENCE}) {
            reset(block.asItem(), null);
            world.cells.put(new BlockPos(0, -1, 0), Blocks.STONE.defaultBlockState());
            rider.sneak = true;
            double back = block == Blocks.OAK_FENCE ? .375 : 0; // the post is thinner than its cell
            stand(.5, 0, 1.25);
            look(.5, -.75, 1.0);
            press();
            run(60, t -> {
                double z = 1.25 + t * .065;
                stand(.5, 0, z);
                double edge = Math.floor(z - .2), in = edge > 1 ? back : 0;
                look(.5, -.75 + in, edge - in);
            });
            for (int z = 1; z <= 4; z++) check(placed.contains(new BlockPos(0, -1, z)), block + " bridge backwards " + z);
            for (BlockPos pos : placed) check(pos.getX() == 0 && pos.getY() == -1, block + " bridge: stray " + pos);
        }
    }

    private static void pillar() throws Exception {
        reset(Blocks.STONE.asItem(), null);
        PlacementTweaks.getInstance().config.continuousPlacement = false;
        floor(Blocks.STONE, -2, 2);
        rider.setXRot(90);
        double[] jump = {0, .42, .753, 1.001, 1.166, 1.249, 1.249, 1.171, 1.015};
        press();
        double ground = 0;
        for (int i = 0; i < 54; i++) {
            int step = i % jump.length;
            // Land on the block placed during the jump, if there is one.
            if (step == 0 && i > 0 && world.cells.containsKey(new BlockPos(0, (int) ground, 0))) ground++;
            stand(.5, ground + jump[step], .5);
            tick(i, t -> {});
        }
        check(placed.size() >= 4, "jumping up while holding Use");
        for (int i = 0; i < placed.size(); i++) check(placed.get(i).equals(new BlockPos(0, i, 0)), "pillar without gaps");
    }

    private static void reactions() throws Exception {
        for (Block block : new Block[]{Blocks.CHEST, Blocks.CRAFTING_TABLE, Blocks.LEVER, Blocks.OAK_TRAPDOOR, Blocks.OAK_FENCE_GATE,
                Blocks.NOTE_BLOCK, Blocks.REPEATER, Blocks.BARREL}) {
            reset(Blocks.OAK_STAIRS.asItem(), null);
            floor(Blocks.STONE, -4, 8);
            world.cells.put(new BlockPos(0, -1, 3), block.defaultBlockState());
            sweep(20, 16);
            check(opened.isEmpty(), "crossing " + block + " does not use it");
            check(placed.contains(new BlockPos(0, 0, 4)) && placed.contains(new BlockPos(0, 0, 1)), "both sides of " + block);
        }
        reset(Blocks.OAK_STAIRS.asItem(), null);
        floor(Blocks.STONE, -4, 8);
        world.cells.put(new BlockPos(0, -1, 2), Blocks.CRAFTING_TABLE.defaultBlockState());
        rider.sneak = true;
        sweep(20, 16);
        check(opened.isEmpty() && placed.contains(new BlockPos(0, 0, 2)), "sneaking places on a crafting table");
    }

    private static void door() throws Exception {
        for (Block held : new Block[]{Blocks.STONE, Blocks.OAK_STAIRS, Blocks.TORCH}) for (boolean fast : new boolean[]{true, false}) {
            reset(held.asItem(), null);
            PlacementTweaks.getInstance().config.fastPlacement = fast;
            floor(Blocks.STONE, -4, 8);
            // The first click uses the block in front, which then is out of the way, like a trapdoor.
            BlockPos front = new BlockPos(0, 1, 2);
            world.cells.put(front, Blocks.BARREL.defaultBlockState());
            look(.5, 1.5, 2.5);
            press();
            tick(0, t -> {});
            check(opened.equals(List.of(front)), "the first click uses the block");
            world.cells.remove(front);
            look(.5, 0, 3.5);
            run(20, t -> {});
            check(placed.isEmpty() && opened.size() == 1, "nothing behind it is clicked in the same hold");
            client.options.keyUse.setDown(false);
            tick(0, t -> {});
            press();
            tick(0, t -> {});
            check(placed.size() == 1, "a new press works again");
        }
    }

    private static void doorAt(int x, int z, boolean right) {
        BlockState door = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.SOUTH)
                .setValue(DoorBlock.HINGE, right ? DoorHingeSide.RIGHT : DoorHingeSide.LEFT);
        world.cells.put(new BlockPos(x, 0, z), door);
        world.cells.put(new BlockPos(x, 1, z), door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
    }

    /** Doors and trapdoors that really open, alone, behind each other and in pairs, with Axiom's Fast Place on and off. */
    private static void realDoors() throws Exception {
        for (Block held : new Block[]{Blocks.OAK_DOOR, Blocks.STONE, Blocks.STONE_SLAB, Blocks.OAK_STAIRS, Blocks.TORCH, Blocks.OAK_TRAPDOOR})
        for (int mode = 0; mode < 4; mode++) for (int hold : new int[]{1, 3, 8, 30}) for (int kind = 0; kind < 5; kind++)
        for (double height : new double[]{.3, .6, .8, 1}) { // through the open door: its own floor, the floor behind, the next door
            reset(held.asItem(), null);
            PlacementTweaks.getInstance().config.fastPlacement = mode == 0;
            PlacementTweaks.getInstance().config.continuousPlacement = mode < 2;
            fastPlace = mode == 3; // Axiom's own; ours is off then
            floor(Blocks.STONE, -4, 8);
            boolean trapdoors = kind == 2, pair = kind > 2;
            if (trapdoors) {
                // One right above the other, both opening to the side, so that the view goes on to the lower one
                BlockState lying = Blocks.OAK_TRAPDOOR.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST);
                world.cells.put(new BlockPos(0, 0, 2), lying);
                world.cells.put(new BlockPos(0, -1, 2), lying.setValue(BlockStateProperties.HALF, Half.TOP));
                look(.5, .1875, 2.1 + height * .8);
            } else {
                doorAt(0, 2, false);
                if (kind == 1 || kind == 4) doorAt(0, 3, false);
                look(.5, height, 2.5);
            }
            BlockPos first = null;
            press();
            if (pair) {
                doorAt(1, 2, true);
                if (kind == 4) doorAt(1, 3, true);
                pick();
                first = ((BlockHitResult) client.hitResult).getBlockPos().immutable();
                partner = new BlockPos[]{first, first.east()};
            }
            run(hold, t -> {});
            client.options.keyUse.setDown(false);
            run(3, t -> {});
            String what = held + " mode " + mode + " kind " + kind + " hold " + hold + " height " + height;
            check(!opened.isEmpty(), what + ": the first click opens it");
            check(placed.isEmpty(), what + ": a block behind it");
            for (BlockPos pos : opened) {
                boolean own = pos.equals(opened.get(0)) || pair && pos.equals(partner[1]);
                check(own, what + ": clicked " + pos);
            }
            check(!pair || opened.contains(partner[1]), what + ": both halves of the pair");
            if (pair) check(world.getBlockState(first).getValue(DoorBlock.OPEN) == world.getBlockState(partner[1]).getValue(DoorBlock.OPEN),
                    what + ": the pair stays together");
            // Free again with the next press.
            press();
            tick(0, t -> {});
            check(opened.size() + placed.size() > 0, what + ": next press");
        }
    }

    /** The view rests on any part of a door or bed that was just placed. */
    private static void twoPart() throws Exception {
        for (Block block : new Block[]{Blocks.OAK_DOOR, Blocks.BED.pick(net.minecraft.world.item.DyeColor.RED)})
        for (boolean sneak : new boolean[]{false, true}) {
            int views = 0;
            for (double y = 0; y <= 2; y += .25) for (double z = 2.1; z < 4; z += .2) {
                reset(block.asItem(), null);
                floor(Blocks.STONE, -4, 8);
                rider.sneak = sneak;
                look(.5, 0, 2.5);
                press();
                tick(0, t -> {});
                look(.5, y, z);
                pick();
                if (!(client.hitResult instanceof BlockHitResult hit) || !world.getBlockState(hit.getBlockPos()).is(block)) continue;
                views++;
                run(12, t -> {});
                check(placed.size() == 1, block + " only once, sneaking " + sneak + " at " + y + " " + z);
            }
            check(views > 20, "views on the new block");
        }
    }

    private static void behindTheDoor() throws Exception {
        reset(Items.STONE, null);
        floor(Blocks.STONE, -4, 8);
        doorAt(0, 2, false);
        look(.5, .3, 2.5);
        press();
        run(1, t -> {});
        mob = true;
        run(20, t -> {});
        check(opened.size() == 1 && entityClicks == 0, "a villager or an item frame behind the door");
    }

    /** Another mod took the click at the start of startUseItem, as Axiom's builder tools do. */
    private static void takenClick() throws Exception {
        reset(Items.OAK_STAIRS, null);
        floor(Blocks.STONE, -4, 8);
        look(.5, 0, 4.5);
        client.options.keyUse.setDown(true);
        pick();
        FastPlacement.press();
        FastPlacement.endTick(client);
        delay = 100;
        run(16, t -> look(.5, 0, 4.5 - Math.min(3, t * 3 / 12)));
        check(placed.isEmpty(), "no fast placement after a click that another mod took");
    }

    /** A wall across the view, from x -4 to 4, its top at the given height. */
    private static void wallAt(int z, int height) {
        floor(Blocks.STONE, -6, 8);
        for (int x = -4; x <= 4; x++) for (int y = 0; y < height; y++)
            world.cells.put(new BlockPos(x, y, z), Blocks.STONE.defaultBlockState());
    }

    private static void edgeStart(Item item, int height) throws Exception {
        reset(item, null);
        edges = true;
        wallAt(3, height);
    }

    private static List<BlockPos> column(int x, int from, int to, int z) {
        var out = new ArrayList<BlockPos>();
        for (int y = from; y <= to; y++) out.add(new BlockPos(x, y, z));
        return out;
    }

    /**
     * A wall of five by five from the ground: hold and sweep a line, release, sweep the next line on top. From the third
     * line on the top is above the eyes and only the outline at the edge is in view.
     */
    private static void walls() throws Exception {
        for (Block block : new Block[]{Blocks.STONE, Blocks.GLASS, Blocks.OAK_LOG})
            for (double range : new double[]{4.5, 5}) for (double away : new double[]{.8, 1.4, 2, 2.8})
                for (int ticks : new int[]{10, 20, 40}) for (boolean turn : new boolean[]{true, false}) for (boolean flying : new boolean[]{false, true}) {
                    reset(block.asItem(), null);
                    edges = true;
                    reach = range;
                    rider.abilities.flying = flying;
                    floor(Blocks.STONE, -6, 8);
                    stand(.5, 0, 2 - away);
                    String name = block + ", reach " + range + ", " + away + " away, " + ticks + " ticks" + (turn ? ", there and back" : "")
                            + (flying ? ", flying" : "");
                    for (int line = 0; line < 5; line++) {
                        double from = turn && line % 2 == 1 ? 2.5 : -1.5, to = 1 - from;
                        boolean above = line > 1;
                        // The top of the line below, or just past its edge, with a hand that is not quite steady
                        double y = line + (above ? .2 : 0), z = above ? 2 : 2.1;
                        look(from, y, z);
                        press();
                        tick(0, t -> {});
                        run(ticks + 6, t -> look(from + (to - from) * Math.min(1, t / ticks), y + (above ? .1 * Math.sin(t * 2) : 0), z));
                        client.options.keyUse.setDown(false);
                        run(5, t -> {});
                        for (int x = -2; x <= 2; x++) check(placed.contains(new BlockPos(x, line, 2)), "line " + (line + 1) + " at " + x + ", " + name);
                        check(placed.size() == 5 * (line + 1), "only line " + (line + 1) + ", " + name);
                    }
                }
    }

    private static String at(List<BlockPos> list) { return list.stream().map(BlockPos::toShortString).toList().toString(); }

    /** Only the lines given, each from x -left to x right, and nothing else. */
    private static void lines(int y, int from, int to, int first, int last, String name) {
        for (int z = first; z <= last; z++) for (int x = from; x <= to; x++)
            check(placed.contains(new BlockPos(x, y, z)), "missing " + x + " in line " + z + ", " + name + " " + at(placed));
        check(placed.size() == (to - from + 1) * (last - first + 1), "nothing else, " + name + " " + at(placed));
    }

    private static void ledge(Item item, boolean flying) throws Exception {
        reset(item, null);
        edges = true;
        rider.abilities.flying = flying;
        for (int x = -8; x <= 8; x++) for (int z = -6; z <= 0; z++)
            world.cells.put(new BlockPos(x, -1, z), Blocks.STONE.defaultBlockState());
        stand(.5, 0, .7);
    }

    /** Rows in the air in front of an edge, with the button held for all lines: along the edge, then the next line outwards. */
    private static void ledges() throws Exception {
        for (Block block : new Block[]{Blocks.STONE, Blocks.GLASS, Blocks.OAK_LOG}) for (double range : new double[]{4.5, 5})
            for (boolean flying : new boolean[]{false, true}) for (int ticks : new int[]{5, 12, 30, 60}) for (double shake : new double[]{0, .12}) {
                String name = block + ", reach " + range + ", " + ticks + " ticks" + (flying ? ", flying" : "") + (shake > 0 ? ", shaking" : "");
                ledge(block.asItem(), flying);
                reach = range;
                int half = range == 5 ? 4 : 3;
                look(.5 - half, 0, 1.3);
                press();
                tick(0, t -> {});
                check(placed.equals(List.of(new BlockPos(-half, -1, 1))), "the first block at the end of the edge, " + name + at(placed));
                run(ticks + 5, t -> look(.5 - half + 2 * half * Math.min(1, t / ticks), 0, 1.4 + shake * Math.sin(t * 2)));
                lines(-1, -half, half, 1, 1, name);
                for (int line = 2; line <= 3; line++) {
                    int row = line, inner = 2;
                    double from = (line % 2 == 0 ? half : -inner) + .5, to = (line % 2 == 0 ? -inner : inner) + .5;
                    double start = line == 2 ? 2.5 : from;
                    // Outwards at the end of the line, and back along it
                    if (line == 2) run(ticks, t -> look(from + (start - from) * Math.min(1, t / ticks), 0, 1.4));
                    run(6, t -> look(start, 0, row - .6 + Math.min(1, t / 4)));
                    run(ticks + 5, t -> look(start + (to - start) * Math.min(1, t / ticks), 0, row + .4 + shake * Math.sin(t * 2)));
                    for (int x = -inner; x <= inner; x++) check(placed.contains(new BlockPos(x, -1, line)), "line " + line + " at " + x + ", " + name + at(placed));
                }
                check(placed.size() == 2 * half + 1 + 10, "three lines and nothing else, " + name + at(placed));
                run(20, t -> look(.5 + 4 * Math.sin(t), -.05, .5));
                check(placed.size() == 2 * half + 1 + 10, "nothing on top, " + name + at(placed));
            }

        // A still view, or one that only trembles
        ledge(Items.STONE, false);
        look(.5, 0, 1.3);
        press();
        run(40, t -> look(.5 + .03 * Math.sin(t * 3), 0, 1.3 + .05 * Math.sin(t * 2)));
        check(placed.size() == 1, "one block for a still view " + at(placed));

        // A still view while the last bit of a flight fades out
        ledge(Items.STONE, true);
        look(.9, 0, 1.3);
        press();
        tick(0, t -> {});
        run(20, t -> stand(.5 + t * .015, 0, .7));
        check(placed.size() == 1, "one block while drifting to a halt " + at(placed));

        // An unsteady line, up to a quarter of a block over both sides
        ledge(Items.STONE, false);
        look(-2.5, 0, 1.3);
        press();
        tick(0, t -> {});
        run(45, t -> look(-2.5 + 6 * Math.min(1, t / 40), 0, 1.5 + .68 * Math.sin(t)));
        lines(-1, -3, 3, 1, 1, "unsteady");

        // Building on by foot is as before: only the cells under the feet, wherever the view goes
        ledge(Items.STONE, false);
        look(.5, 0, 1.3);
        press();
        tick(0, t -> {});
        for (int i = 0; i < 25; i++) {
            double z = .7 + i * .13;
            tick(i, t -> { stand(.5, 0, z + (t % 1 == 0 ? 1 : t % 1) * .13); look(.5 + 2 * Math.sin(t), 0, z + 2); });
        }
        for (BlockPos pos : placed) check(pos.getX() == 0 && pos.getY() == -1 && pos.getZ() >= 1 && pos.getZ() <= 5, "a bridge under the feet " + at(placed));
        int bridge = placed.size();
        check(bridge >= 3, "the bridge follows " + at(placed));
        run(20, t -> look(.5 + 2 * Math.sin(t), 0, 5));
        check(placed.size() == bridge, "no rows by view after a bridge " + at(placed));

        // Sneaking stops it, and so does the switch for horizontal edges
        ledge(Items.STONE, false);
        look(.5, 0, 1.3);
        press();
        tick(0, t -> {});
        rider.sneak = true;
        run(20, t -> look(.5 + Math.min(2, t / 8), 0, 1.3));
        check(placed.size() == 1, "not while sneaking " + at(placed));
        ledge(Items.STONE, false);
        PlacementTweaks.getInstance().config.axis = 2;
        look(.5, 0, 1.3);
        press();
        run(20, t -> look(.5 + Math.min(2, t / 8), 0, 1.3));
        check(placed.isEmpty(), "horizontal edges switched off " + at(placed));

        // A gap in the edge is crossed, a block in the way is left alone
        ledge(Items.STONE, false);
        world.cells.remove(new BlockPos(1, -1, 0));
        world.cells.put(new BlockPos(2, -1, 1), Blocks.GLASS.defaultBlockState());
        look(-.5, 0, 1.3);
        press();
        tick(0, t -> {});
        run(40, t -> look(-.5 + 4 * Math.min(1, t / 30), 0, 1.4));
        for (int x : new int[]{-1, 0, 1, 3}) check(placed.contains(new BlockPos(x, -1, 1)), "over the gap at " + x + " " + at(placed));
        check(placed.size() == 4 && world.cells.get(new BlockPos(2, -1, 1)).is(Blocks.GLASS), "and nothing else " + at(placed));

        // Slabs keep their half
        ledge(Items.STONE_SLAB, false);
        look(-1.5, 0, 1.3);
        press();
        tick(0, t -> {});
        SlabType kind = world.cells.get(new BlockPos(-2, -1, 1)).getValue(BlockStateProperties.SLAB_TYPE);
        double top = kind == SlabType.BOTTOM ? -.5 : 0;
        run(40, t -> look(-1.5 + 4 * Math.min(1, t / 30), top, 1.4));
        for (int x = -2; x <= 2; x++) check(world.cells.get(new BlockPos(x, -1, 1)) != null
                && world.cells.get(new BlockPos(x, -1, 1)).getValue(BlockStateProperties.SLAB_TYPE) == kind, "slab at " + x + " " + at(placed));

        // On open ground: line by line towards the player, flat
        for (int ticks : new int[]{12, 30, 60}) for (boolean flying : new boolean[]{false, true}) {
            reset(Items.STONE, null);
            edges = true;
            rider.abilities.flying = flying;
            for (int x = -8; x <= 8; x++) for (int z = -6; z <= 8; z++) world.cells.put(new BlockPos(x, -1, z), Blocks.STONE.defaultBlockState());
            stand(.5, 0, -.8);
            for (int line = 0; line < 4; line++) {
                double from = line % 2 == 0 ? -1.5 : 2.5, z = 3.1 - line;
                if (line == 0) {
                    look(from, 0, z);
                    press();
                    tick(0, t -> {});
                } else run(6, t -> look(from, 0, z + 1 - Math.min(1, t / 4)));
                run(ticks + 5, t -> look(from + (1 - 2 * from) * Math.min(1, t / ticks), 0, z));
            }
            lines(0, -2, 2, 0, 3, "ground, " + ticks + " ticks" + (flying ? ", flying" : ""));
        }
    }

    private static final double EYE = 1.62;

    private static void meadow(Item item, double range, boolean flying) throws Exception {
        reset(item, null);
        edges = true;
        reach = range;
        rider.abilities.flying = flying;
        for (int x = -9; x <= 9; x++) for (int z = -9; z <= 9; z++) world.cells.put(new BlockPos(x, -1, z), Blocks.STONE.defaultBlockState());
        stand(.5, 0, .5);
    }

    /** Turn the view only: the crosshair draws a circle on the ground, at this distance from the feet. */
    private static void turn(double degrees, double distance) {
        double a = Math.toRadians(degrees);
        look(.5 + Math.sin(a) * distance, 0, .5 + Math.cos(a) * distance);
    }

    /** All blocks in one line across the view, without a gap. Returns how many. */
    private static int straight(int z, String name) {
        int min = 99, max = -99;
        for (BlockPos pos : placed) {
            check(pos.getZ() == z && pos.getY() == 0, "one straight line, " + name + " " + at(placed));
            min = Math.min(min, pos.getX());
            max = Math.max(max, pos.getX());
        }
        check(placed.size() == max - min + 1, "no gap, " + name + " " + at(placed));
        return placed.size();
    }

    private static void lines() throws Exception {
        for (Block block : new Block[]{Blocks.STONE, Blocks.OAK_LOG, Blocks.STONE_SLAB}) for (double range : new double[]{4.5, 5})
            for (boolean flying : new boolean[]{false, true}) for (int ticks : new int[]{6, 15, 40}) for (int side : new int[]{1, -1}) {
                String name = block + ", reach " + range + ", " + ticks + " ticks, side " + side + (flying ? ", flying" : "");
                for (double far : new double[]{2, 3, 4}) {
                    // A round sweep from the middle to the side
                    meadow(block.asItem(), range, flying);
                    int z = (int) Math.floor(.5 + far);
                    turn(0, far);
                    press();
                    tick(0, t -> {});
                    run(ticks + 3, t -> turn(side * 75 * Math.min(1, t / ticks), far));
                    int length = straight(z, name + ", " + far + " away");
                    check(length >= (far < 3 || far > 3 && range < 5 ? 3 : 4), "long enough: " + length + ", " + name + ", " + far + " away");
                }

                // From one side to the other, round, then back with the crosshair in front of the line: the next line
                meadow(block.asItem(), range, flying);
                turn(side * -50, 4);
                press();
                tick(0, t -> {});
                int z = placed.get(0).getZ();
                run(ticks + 3, t -> turn(side * (-50 + 100 * Math.min(1, t / ticks)), 4 + .3 * Math.sin(t)));
                int first = straight(z, name + ", side to side");
                check(first >= 6, "side to side: " + first + ", " + name);
                run(6, t -> turn(side * 50, 4 - 1.2 * Math.min(1, t / 4)));
                run(ticks + 3, t -> turn(side * (50 - 100 * Math.min(1, t / ticks)), 2.8));
                int second = 0;
                for (BlockPos pos : placed) {
                    check(pos.getZ() == z || pos.getZ() == z - 1, "the next line is right in front, " + name + " " + at(placed));
                    if (pos.getZ() == z - 1) second++;
                }
                check(second >= 4, "a next line: " + second + ", " + name + " " + at(placed));
                check(placed.size() == new java.util.HashSet<>(placed).size(), "each cell once, " + name);
            }

        // Away from the player and round: straight ahead only
        for (int ticks : new int[]{10, 30}) {
            meadow(Items.STONE, 5, false);
            turn(0, 1.5);
            press();
            tick(0, t -> {});
            run(ticks, t -> turn(0, 1.5 + 2.5 * Math.min(1, t / ticks)));
            int ahead = placed.size();
            check(ahead >= 3, "ahead " + at(placed));
            run(ticks * 2, t -> turn(100 * Math.min(1, t / ticks), 4));
            for (BlockPos pos : placed) check(pos.getX() == 0, "straight ahead " + at(placed));
            check(placed.size() == ahead, "turning away adds nothing " + at(placed));
        }

        // A full turn: still one line
        meadow(Items.STONE, 5, false);
        turn(0, 3);
        press();
        tick(0, t -> {});
        run(60, t -> turn(180 * Math.min(1, t / 55), 3));
        check(straight(3, "turning round") >= 4, "half a turn " + at(placed));

        // An unsteady hand on the way does not start a second line
        meadow(Items.STONE, 5, false);
        turn(-35, 4);
        press();
        tick(0, t -> {});
        run(60, t -> turn(-35 + 80 * Math.min(1, t / 55) + 7 * Math.sin(t * 1.5), 4));
        straight(placed.get(0).getZ(), "unsteady");
        // Neither do short moves back while the crosshair is already in front of the line
        meadow(Items.STONE, 5, false);
        turn(-20, 3.9);
        press();
        tick(0, t -> {});
        run(70, t -> turn(-20 + 50 * Math.min(1, t / 60) + 9 * Math.sin(t * .8), 3.9 - .9 * Math.clamp((t - 25) / 10, 0, 1)));
        straight(4, "short moves back");

        // Holes and blocks in the way are left out, the line goes on behind them
        meadow(Items.STONE, 5, false);
        world.cells.remove(new BlockPos(1, -1, 4));
        world.cells.put(new BlockPos(2, 0, 4), Blocks.STONE_SLAB.defaultBlockState());
        turn(-30, 4.3);
        press();
        tick(0, t -> {});
        run(40, t -> look(-1.5 + 5 * Math.min(1, t / 30), 0, 4.4));
        for (BlockPos pos : placed) check(pos.getZ() == 4 && pos.getY() == 0 && pos.getX() != 1 && pos.getX() != 2, "around the hole " + at(placed));
        check(placed.contains(new BlockPos(3, 0, 4)), "behind the hole " + at(placed));

        // In flight: the first blocks set one of eight directions, and a turn on the way does not bend the line
        for (Block block : new Block[]{Blocks.STONE, Blocks.STONE_SLAB, Blocks.OAK_LOG, Blocks.BASALT}) for (boolean ground : new boolean[]{true, false})
            for (double speed : new double[]{.12, .35, .9}) for (int way = 0; way < 360; way += 45)
                for (double off : new double[]{0, 15}) for (int turned : new int[]{0, 40, 90, 180}) flight(block, ground, speed, way + off, off, turned);

        // Walking: the blocks follow the crosshair, as before
        meadow(Items.STONE, 5, false);
        look(.5, 0, 3.5);
        press();
        tick(0, t -> {});
        for (int i = 0; i < 20; i++) {
            double x = i * .12;
            tick(i, t -> { stand(.5 + x, 0, .5); look(.5 + x * 1.6, 0, 3.5 - x); });
        }
        check(placed.stream().map(BlockPos::getZ).distinct().count() >= 2, "free while walking " + at(placed));
    }

    /** Fly over the ground with the crosshair ahead on it, or over nothing with the view into the distance. */
    private static void flight(Block block, boolean ground, double speed, double way, double off, int turned) throws Exception {
        String name = block + (ground ? ", ground" : ", air") + ", speed " + speed + ", way " + way + ", turned " + turned;
        reset(block.asItem(), null);
        edges = true;
        rider.abilities.flying = true;
        if (ground) for (int x = -40; x <= 40; x++) for (int z = -40; z <= 40; z++) world.cells.put(new BlockPos(x, -1, z), Blocks.STONE.defaultBlockState());
        else world.cells.put(new BlockPos(0, -1, 0), Blocks.STONE.defaultBlockState());
        double a = Math.toRadians(way), dx = Math.sin(a), dz = Math.cos(a);
        double back = ground ? 2.5 : 0;
        stand(.5 - dx * back, 1.3, .5 - dz * back);
        look(.5, 0, .5);
        press();
        tick(0, t -> {});
        check(placed.size() == 1, "first, " + name);
        int ticks = (int) Math.ceil(12 / speed);
        double px = .5 - dx * back, pz = .5 - dz * back, heading = way;
        for (int i = 0; i < ticks; i++) {
            // Half way the player turns, for a moment flies a little that way, and turns back
            double turn = i > ticks * .5 && i < ticks * .65 ? turned : 0;
            double moveTo = Math.toRadians(way + turn * .3), sx = px, sz = pz;
            rider.velocity = new Vec3(Math.sin(moveTo) * speed, 0, Math.cos(moveTo) * speed);
            tick(i, t -> {
                double f = t % 1 == 0 ? 1 : t % 1;
                stand(sx + rider.velocity.x * f, 1.3, sz + rider.velocity.z * f);
                double v = Math.toRadians(way + turn);
                look(rider.getX() + Math.sin(v) * 2.5, ground ? 0 : 2.9, rider.getZ() + Math.cos(v) * 2.5);
            });
            px += rider.velocity.x;
            pz += rider.velocity.z;
        }
        int ux = Math.abs(dx) >= Math.abs(dz) * .4142 ? (int) Math.signum(dx) : 0, uz = Math.abs(dz) >= Math.abs(dx) * .4142 ? (int) Math.signum(dz) : 0;
        int far = 0;
        for (BlockPos pos : placed) {
            check(pos.getY() == 0, "one height, " + name + " " + at(placed));
            if (block.defaultBlockState().hasProperty(BlockStateProperties.AXIS))
                check(world.getBlockState(pos).getValue(BlockStateProperties.AXIS) == Direction.Axis.Y,
                        "upright through every step and connector, " + name + " " + pos);
            boolean on = pos.getX() * uz == pos.getZ() * ux;
            // In the air a diagonal has a block in between, always on the same side
            boolean between = !ground && ux != 0 && uz != 0 && (pos.getX() - ux) * uz == pos.getZ() * ux;
            check(on || between, "one direction, " + name + " " + at(placed));
            if (on) far = Math.max(far, Math.max(Math.abs(pos.getX()), Math.abs(pos.getZ())));
        }
        for (int i = 0; i <= far; i++) {
            check(placed.contains(new BlockPos(ux * i, 0, uz * i)), "no gap at " + i + ", " + name + " " + at(placed));
            if (!ground && ux != 0 && uz != 0 && i > 0)
                check(placed.contains(new BlockPos(ux * i, 0, uz * (i - 1))), "missing connector " + i + ", " + name);
        }
        check(far >= (off > 0 ? 4 : 6), "goes on after the turn: " + far + ", " + name + " " + at(placed));
        check(placed.size() == new java.util.HashSet<>(placed).size(), "each cell once, " + name);
    }

    private static void items() throws Exception {
        Item[] each = {Items.IRON_SHOVEL, Items.FLINT_AND_STEEL, Items.ARMOR_STAND, Items.ITEM_FRAME, Items.PIG_SPAWN_EGG};
        String[] names = {"fastTools", "fastTools", "fastArmorStands", "fastItemFrames", "fastSpawnEggs"};
        for (int i = 0; i < each.length; i++) for (boolean on : new boolean[]{true, false}) {
            reset(each[i], null);
            var config = PlacementTweaks.getInstance().config;
            config.getClass().getField(names[i]).set(config, on);
            floor(Blocks.GRASS_BLOCK, -4, 8);
            sweep(8, 5);
            if (on) {
                check(used.size() == 4, each[i] + " once per block");
                run(20, t -> {});
                check(used.size() == 4, each[i] + " not again on the same block");
            } else check(used.size() < 4, each[i] + " switched off: the game's pace");
        }
        for (boolean on : new boolean[]{true, false}) {
            reset(Items.WATER_BUCKET, null);
            PlacementTweaks.getInstance().config.fastBuckets = on;
            floor(Blocks.STONE, -4, 8);
            sweep(20, 16);
            if (on) check(airUses == 4, "bucket once per block, not " + airUses);
            int before = airUses;
            run(12, t -> {});
            check(on ? airUses == before : airUses > before, "bucket held still");
        }
        // Shovel and torches: a path on grass, a torch on stone.
        reset(Items.IRON_SHOVEL, Items.TORCH);
        floor(Blocks.GRASS_BLOCK, -4, 2);
        floor(Blocks.STONE, 3, 8);
        sweep(16, 12);
        check(used.size() == 2 && placed.size() == 2, "shovel and torch");
    }

    private static void hands() throws Exception {
        for (Item main : new Item[]{Items.IRON_PICKAXE, null, Items.ENDER_PEARL, Items.BOW}) {
            reset(main, Items.OAK_STAIRS);
            floor(Blocks.STONE, -4, 8);
            sweep(8, 5);
            boolean free = main == null || main == Items.IRON_PICKAXE;
            check(free ? placed.size() == 4 : placed.size() < 4, "off hand beside " + main);
        }
        reset(null, Items.OAK_STAIRS);
        PlacementTweaks.getInstance().config.offhand = false;
        floor(Blocks.STONE, -4, 8);
        sweep(8, 5);
        check(placed.size() < 4, "off hand switched off");
    }

    private static void limits() throws Exception {
        // Rows keep their blocks.
        reset(Items.STONE, null);
        floor(Blocks.STONE, -4, 8);
        sweep(12, 8);
        check(ContinuousPlacement.holding(), "full blocks start a row");
        onlyLine(1, 4, "row");
        // With rows off, full blocks are placed like the others.
        reset(Items.STONE, null);
        PlacementTweaks.getInstance().config.continuousPlacement = false;
        floor(Blocks.STONE, -4, 8);
        sweep(12, 8);
        check(!ContinuousPlacement.holding(), "no row");
        onlyLine(1, 4, "rows off");
        // From the sky onto the floor: no wait, and the row starts there.
        reset(Items.STONE, null);
        floor(Blocks.STONE, -4, 8);
        rider.setXRot(-60);
        press();
        run(3, t -> {});
        look(.5, 0, 3.5);
        run(1, t -> {});
        check(placed.size() == 1 && ContinuousPlacement.holding(), "row from a press in the air");

        // A mob in passing, and a press on a mob.
        reset(Items.OAK_STAIRS, null);
        floor(Blocks.STONE, -4, 8);
        look(.5, 0, 3.5);
        press();
        run(1, t -> {});
        mob = true;
        run(20, t -> {});
        check(entityClicks == 0, "a held button does not click a mob in passing");
        reset(Items.OAK_STAIRS, null);
        mob = true;
        press();
        run(9, t -> {});
        check(entityClicks == 3, "a press on a mob is the game's");

        // Another slot, then the last item.
        reset(Items.OAK_STAIRS, null);
        floor(Blocks.STONE, -4, 8);
        look(.5, 0, 4.5);
        press();
        run(4, t -> {});
        rider.bag.setSelectedSlot(3);
        rider.main = stack(Items.OAK_FENCE);
        run(8, t -> look(.5, 0, 4.5 - Math.min(3, t * 3 / 6)));
        check(world.getBlockState(new BlockPos(0, 0, 4)).is(Blocks.OAK_STAIRS)
                && world.getBlockState(new BlockPos(0, 0, 2)).is(Blocks.OAK_FENCE), "go on with another slot");
        rider.main = ItemStack.EMPTY;
        world.cells.put(new BlockPos(0, 0, 2), Blocks.CHEST.defaultBlockState());
        look(.5, .5, 2.5);
        run(20, t -> {});
        check(opened.isEmpty(), "an empty hand opens nothing until the button is released");
        rider.main = stack(Items.OAK_FENCE);
        int before = placed.size();
        look(1.5, 0, 2.5);
        run(2, t -> {});
        check(placed.size() == before + 1, "go on when the hand is refilled");

        // Eating, and everything off.
        reset(Items.OAK_STAIRS, null);
        floor(Blocks.STONE, -4, 8);
        look(.5, 0, 4.5);
        press();
        run(2, t -> {});
        rider.using = true;
        run(8, t -> look(.5, 0, 4.5 - Math.min(3, t * 3 / 6)));
        check(placed.size() == 1, "rest while an item is in use");
        reset(Items.OAK_STAIRS, null);
        PlacementTweaks.getInstance().config.enabled = false;
        floor(Blocks.STONE, -4, 8);
        sweep(8, 6);
        check(placed.size() < 4, "mod switched off");
    }

    private static void sand() throws Exception {
        reset(Items.SAND, null);
        world.cells.put(new BlockPos(0, 1, 3), Blocks.STONE.defaultBlockState());
        look(.5, 1.5, 3);
        press();
        BlockPos cell = new BlockPos(0, 1, 2);
        for (int i = 0; i < 17; i++) {
            tick(i, t -> {});
            world.cells.remove(cell); // it falls
        }
        check(placed.size() == 5, "sand over air goes on at the game's pace, not " + placed.size());
    }

    private static void reacting() {
        var names = new TreeSet<String>();
        for (Block block : BuiltInRegistries.BLOCK)
            if (FastPlacement.reacts(block.defaultBlockState())) names.add(block.getClass().getSimpleName());
        for (String name : new String[]{"ChestBlock", "DoorBlock", "TrapDoorBlock", "LeverBlock", "ButtonBlock", "CraftingTableBlock", "NoteBlock",
                "RepeaterBlock", "ComparatorBlock", "AnvilBlock", "FenceGateBlock", "ShelfBlock", "CampfireBlock", "DecoratedPotBlock"})
            check(names.contains(name), name + " reacts");
        for (Block block : new Block[]{Blocks.STONE, Blocks.OAK_FENCE, Blocks.OAK_STAIRS, Blocks.CAULDRON, Blocks.FLOWER_POT, Blocks.TNT, Blocks.CANDLE,
                Blocks.REDSTONE_ORE, Blocks.CARVED_PUMPKIN, Blocks.OAK_LOG})
            check(!FastPlacement.reacts(block.defaultBlockState()), block + " takes a block beside it");
        System.out.println(names.size() + " kinds of blocks react: " + names);
    }

    public static void main(String[] args) throws Exception {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        client = blank(Client.class);
        set(Minecraft.class, null, "instance", client);
        set(Minecraft.class, client, "options", blank(Options.class));
        set(Minecraft.class, client, "gui", blank(Gui.class));
        for (String key : new String[]{"keyUse", "keyAttack", "keyJump"}) set(Options.class, client.options, key, blank(KeyMapping.class));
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
        reacting();
        sweeps();
        away();
        still();
        backwards();
        pillar();
        reactions();
        walls();
        ledges();
        lines();
        door();
        realDoors();
        twoPart();
        behindTheDoor();
        takenClick();
        items();
        hands();
        limits();
        sand();
        System.out.println("PASS " + checks + " fast placement assertions");
    }
}
