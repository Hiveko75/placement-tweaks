package io.github.hiveko.placementtweaks.client.feature;

import io.github.hiveko.placementtweaks.PlacementTweaks;
import io.github.hiveko.placementtweaks.client.integrations.AccuratePlacement;
import io.github.hiveko.placementtweaks.client.integrations.AxiomPlacement;
import io.github.hiveko.placementtweaks.client.integrations.LeawindPlacement;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayDeque;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ArmorStandItem;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.FlintAndSteelItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemFrameItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.PlaceOnFluidBlockItem;
import net.minecraft.world.item.ScaffoldingBlockItem;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ComposterBlock;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.FlowerPotBlock;
import net.minecraft.world.level.block.ScaffoldingBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Holding Use places a block as soon as the crosshair reaches a new spot, instead of every four ticks, and never twice
 * on the same spot. For everything that {@link ContinuousPlacement} does not build rows of: stairs, fences, panes,
 * torches, any block while sneaking, and tools, buckets, armor stands, item frames and spawn eggs.
 *
 * <p>Client thread only. The game handles the click itself. Each frame's hit is remembered and used in the next tick, in
 * the place where the game would look whether to repeat. What the crosshair crosses on the way and would open or change
 * (a chest, a door, a lever) is left alone unless the player sneaks.
 */
public final class FastPlacement {
    private enum Action { USE, SKIP, GAME }

    private static final int MAX_PICKS = 12;
    private static final int PER_TICK = 6;
    private static FastPlacement active;
    // Leawind picks again from inside a click.
    private static boolean working;
    private static boolean pressed;

    private final LocalPlayer player;
    private final Level level;
    private final InteractionHand hand;
    private final Item item;
    private final int slot;
    private final ArrayDeque<BlockHitResult> picks = new ArrayDeque<>(MAX_PICKS);
    // Blocks of this hold. Their sides are no new spots, or a floor would grow a second layer.
    private final LongOpenHashSet placedHere = new LongOpenHashSet();
    // Blocks that an item other than a block was used on. Once each: a new path is lower than the grass was, so the
    // crosshair leaves it and comes back.
    private final LongOpenHashSet usedOn = new LongOpenHashSet();
    // The cell the last attempt was for, also when it failed.
    private BlockPos cell;
    private BlockPos last;
    private Vec3 lastFeet;
    // Set for the one placement that continues from the last block away from it.
    private Direction onward;

    private FastPlacement(LocalPlayer player, InteractionHand hand) {
        this.player = player;
        level = player.level();
        this.hand = hand;
        item = player.getItemInHand(hand).getItem();
        slot = player.getInventory().getSelectedSlot();
    }

    private static boolean enabled() {
        var mod = PlacementTweaks.getInstance();
        return mod != null && mod.config.enabled && mod.config.fastPlacement
                && !AccuratePlacement.busy() && !AxiomPlacement.busy();
    }

    /** Before the game handles a new press of Use. */
    public static void press() {
        active = null;
        pressed = true;
    }

    /** The game goes on with the click: no other mod has taken it. Also called for repeats, which start nothing. */
    public static void clicked(Minecraft mc) {
        if (!pressed) return;
        pressed = false;
        // A press on a mob feeds it or trades. Holding on is the game's business too.
        if (mc.hitResult != null && mc.hitResult.getType() != HitResult.Type.ENTITY && enabled()) active = start(mc);
    }

    // The spot under the crosshair counts as handled: the game's click is for it.
    private static FastPlacement start(Minecraft mc) {
        LocalPlayer player = mc.player;
        if (player == null || player.isSpectator()) return null;
        InteractionHand hand = hand(player);
        if (hand == null) return null;
        var hold = new FastPlacement(player, hand);
        if (mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) {
            hold.usedOn.add(hit.getBlockPos().asLong());
            if (hold.item instanceof BlockItem) hold.cell = hold.context(hit).getClickedPos().immutable();
        }
        return hold;
    }

    /** The hand this hold works with, or null when the game should handle it alone. */
    private static InteractionHand hand(LocalPlayer player) {
        ItemStack main = player.getMainHandItem();
        if (allowed(main)) return InteractionHand.MAIN_HAND;
        boolean offhand = PlacementTweaks.getInstance().config.offhand && allowed(player.getOffhandItem());
        return offhand && inert(main) ? InteractionHand.OFF_HAND : null;
    }

    private static boolean allowed(ItemStack stack) {
        if (stack.isEmpty()) return false;
        var config = PlacementTweaks.getInstance().config;
        Item item = stack.getItem();
        return item instanceof BlockItem || item instanceof PlaceOnFluidBlockItem
                || config.fastTools && (stack.has(DataComponents.BLOCK_TRANSFORMER) || item instanceof FlintAndSteelItem)
                || config.fastBuckets && item instanceof BucketItem
                || config.fastArmorStands && item instanceof ArmorStandItem
                || config.fastItemFrames && item instanceof ItemFrameItem
                || config.fastSpawnEggs && item instanceof SpawnEggItem;
    }

    // A pearl, a bow or food in the main hand comes first in the game. A pickaxe or sword does nothing on Use.
    private static boolean inert(ItemStack main) {
        return main.isEmpty() || !ITEM_USE.get(main.getItem().getClass())
                && !main.has(DataComponents.BLOCK_TRANSFORMER) && !main.has(DataComponents.CONSUMABLE)
                && !main.has(DataComponents.EQUIPPABLE) && !main.has(DataComponents.BLOCKS_ATTACKS)
                && !main.has(DataComponents.KINETIC_WEAPON);
    }

    private static final ClassValue<Boolean> ITEM_USE = overrides(Item.class, "use", "useOn");
    private static final ClassValue<Boolean> ANY_HAND = overrides(BlockBehaviour.class, "useWithoutItem");
    private static final ClassValue<Boolean> WITH_ITEM = overrides(BlockBehaviour.class, "useItemOn");

    // Never call a handler to find out: even on the client a use can have side effects.
    private static ClassValue<Boolean> overrides(Class<?> base, String... names) {
        return new ClassValue<>() {
            @Override protected Boolean computeValue(Class<?> type) {
                try {
                    for (Class<?> c = type; c != null && c != base; c = c.getSuperclass())
                        for (var method : c.getDeclaredMethods())
                            for (String name : names) if (method.getName().equals(name)) return true;
                    return false;
                } catch (LinkageError | SecurityException unavailable) {
                    return true;
                }
            }
        };
    }

    /** Whether a click with something in the hand can open, toggle or take something. */
    static boolean reacts(BlockState state) {
        Block block = state.getBlock();
        if (block instanceof FenceBlock) return false; // only ties up a leashed mob
        if (block instanceof FlowerPotBlock) return block != Blocks.FLOWER_POT; // a full pot gives its flower back
        return ANY_HAND.get(block.getClass()) || state.hasBlockEntity() && WITH_ITEM.get(block.getClass());
    }

    /** After pick, every frame and every tick. Only remembers the hit. */
    public static void sample(Minecraft mc) {
        FastPlacement hold = active;
        if (hold == null || working) return;
        if (mc.player != hold.player || mc.level != hold.level || !mc.options.keyUse.isDown()
                || mc.gui.screen() != null || !mc.isWindowActive()) {
            active = null;
            return;
        }
        if (ContinuousPlacement.holding() || mc.isPaused() || mc.gui.overlay() != null
                || mc.getCameraEntity() != hold.player) {
            hold.picks.clear();
            return;
        }
        if (!(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) return;
        BlockHitResult previous = hold.picks.peekLast();
        if (previous != null && sameFace(previous, hit)) return;
        if (hold.picks.size() == MAX_PICKS) hold.picks.removeFirst();
        hold.picks.addLast(hit.withPosition(hit.getBlockPos().immutable()));
    }

    private static boolean sameFace(BlockHitResult a, BlockHitResult b) {
        return a.getDirection() == b.getDirection() && a.getBlockPos().equals(b.getBlockPos());
    }

    /** Where the game asks whether Use may repeat. True keeps the game from repeating by itself. */
    public static boolean repeat(Minecraft mc) {
        FastPlacement hold = active;
        if (hold == null) return false;
        LocalPlayer player = hold.player;
        if (player != mc.player || hold.level != mc.level || !player.isAlive() || player.isSpectator() || !enabled()) {
            active = null;
            return false;
        }
        if (player.isUsingItem() || player.isHandsBusy() || InteractionGuard.active() || mc.gameMode == null
                || mc.gameMode.isDestroying()) {
            hold.picks.clear();
            return false;
        }
        if (player.getInventory().getSelectedSlot() != hold.slot) {
            // Another slot with the button still down: go on with that item from the next spot.
            active = start(mc);
            return active != null;
        }
        if (!hold.held()) {
            // Used up. Rest, so that an empty hand opens nothing, and go on if the hand is refilled.
            hold.picks.clear();
            return true;
        }
        working = true;
        try {
            return hold.update(mc);
        } finally {
            working = false;
            hold.picks.clear();
        }
    }

    private boolean held() {
        ItemStack stack = player.getItemInHand(hand);
        return !stack.isEmpty() && stack.getItem() == item;
    }

    private boolean update(Minecraft mc) {
        BlockHitResult live = mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK
                ? hit.withPosition(hit.getBlockPos().immutable()) : null;
        if (live != null && (picks.isEmpty() || !sameFace(picks.peekLast(), live))) picks.addLast(live);
        // In the air the game goes on by itself, which also places around an edge. A mob or a frame just hung up is no
        // target for a held button.
        Action now = mc.hitResult == null || mc.hitResult.getType() == HitResult.Type.MISS ? Action.GAME : Action.SKIP;
        boolean prepared = false;
        for (int left = PER_TICK; left > 0 && !picks.isEmpty(); ) {
            BlockHitResult hit = picks.removeFirst();
            boolean current = picks.isEmpty() && live != null;
            Action action = decide(hit, current);
            if (current) now = action;
            if (action != Action.USE) continue;
            if (!prepared) {
                prepared = true;
                // Leawind may turn the player towards the target first.
                if (!LeawindPlacement.prepare()) {
                    active = null;
                    return false;
                }
            }
            left--;
            use(mc, hit);
            // A full block may have started a row, and a block may have reacted after all.
            if (active != this || ContinuousPlacement.holding() || InteractionGuard.active() || !held()) return true;
        }
        return now != Action.GAME;
    }

    private Action decide(BlockHitResult hit, boolean current) {
        BlockPos pos = hit.getBlockPos();
        if (hit.isWorldBorderHit() || !PlacementFeature.withinReach(player, pos)) return Action.SKIP;
        BlockState state = level.getBlockState(pos);
        if (state.isAir()) return Action.SKIP;
        boolean sneaking = player.isSecondaryUseActive();
        if (!(item instanceof BlockItem blockItem) || item instanceof PlaceOnFluidBlockItem) {
            // A torch from the off hand, placed a moment ago.
            if (placedHere.contains(pos.asLong())) return Action.SKIP;
            // The game aims these along the player's view, not at the remembered spot.
            if (!current && aimsItself() || !sneaking && reacts(state)) return Action.SKIP;
            return usedOn.add(pos.asLong()) ? Action.USE : Action.SKIP;
        }
        if (item instanceof ScaffoldingBlockItem && state.getBlock() instanceof ScaffoldingBlock) return Action.GAME;
        if (!sneaking) {
            if (state.getBlock() instanceof ComposterBlock && player.getItemInHand(hand).has(DataComponents.COMPOSTABLE))
                return Action.GAME;
            if (reacts(state)) return Action.SKIP;
        }
        Direction next = null;
        if (placedHere.contains(pos.asLong())) {
            if (!pos.equals(last) || !movedAway(pos, hit.getDirection())) return Action.SKIP;
            next = hit.getDirection();
        }
        BlockPlaceContext context = context(hit);
        if (!context.canPlace()) return Action.SKIP;
        BlockPos target = context.getClickedPos();
        if (target.equals(cell)) {
            // Done, or still blocked (jumping up while building under yourself), or sand that fell away.
            return level.getBlockState(target).is(blockItem.getBlock()) ? Action.SKIP : Action.GAME;
        }
        cell = target.immutable();
        onward = next;
        return Action.USE;
    }

    private BlockPlaceContext context(BlockHitResult hit) {
        return new BlockPlaceContext(player, hand, player.getItemInHand(hand), hit);
    }

    private boolean aimsItself() {
        return item instanceof BucketItem || item instanceof PlaceOnFluidBlockItem;
    }

    /** Walking backwards, flying back or jumping up: a block of room on that side of the last block. */
    private boolean movedAway(BlockPos pos, Direction face) {
        Direction.Axis axis = face.getAxis();
        double middle = pos.get(axis) + 0.5, before = lastFeet.get(axis), now = player.position().get(axis);
        return Math.abs(now - before) >= 0.99 && Math.abs(now - middle) > Math.abs(before - middle);
    }

    /** After a block was placed on the client, by this class, a row or the game. */
    public static void placed(BlockPlaceContext context, BlockItem placed) {
        FastPlacement hold = active;
        if (hold == null || context.getPlayer() != hold.player) return;
        BlockPos pos = context.getClickedPos().immutable();
        hold.placedHere.add(pos.asLong());
        // The other half of a door, a tall plant or a bed belongs to it.
        BlockState state = hold.level.getBlockState(pos);
        if (state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)) hold.placedHere.add(pos.above().asLong());
        else if (state.getBlock() instanceof BedBlock)
            hold.placedHere.add(pos.relative(state.getValue(BedBlock.FACING)).asLong());
        if (placed != hold.item) return;
        hold.cell = hold.last = pos;
        Vec3 feet = hold.player.position();
        // Count whole blocks along the way back, so that small remainders don't add up to a gap.
        hold.lastFeet = hold.onward == null ? feet : feet.with(hold.onward.getAxis(),
                hold.lastFeet.get(hold.onward.getAxis()) + hold.onward.getAxisDirection().getStep());
        hold.onward = null;
    }

    private void use(Minecraft mc, BlockHitResult hit) {
        // A full block or slab can start a row here, as it does after the game's own click.
        if (item instanceof BlockItem) ContinuousPlacement.beginClick();
        InteractionResult result = click(mc, hand, hit);
        onward = null;
        if (result.consumesAction() || result instanceof InteractionResult.Fail) return;
        if (aimsItself()) {
            ItemStack stack = player.getItemInHand(hand);
            if (mc.gameMode.useItem(player, hand) instanceof InteractionResult.Success success) {
                if (success.swingSource() == InteractionResult.SwingSource.PREDICTED)
                    player.swing(hand, stack.getInteractAnimation(), false);
                player.itemUsed(hand);
            }
        } else if (hand == InteractionHand.MAIN_HAND && PlacementTweaks.getInstance().config.offhand
                && !(item instanceof BlockItem) && player.getOffhandItem().getItem() instanceof BlockItem) {
            // A shovel in the main hand and torches in the other: where the shovel does nothing, the torch goes down.
            click(mc, InteractionHand.OFF_HAND, hit);
        }
    }

    // The same steps as Minecraft.startUseItem for one hand and a block.
    private InteractionResult click(Minecraft mc, InteractionHand with, BlockHitResult hit) {
        ItemStack stack = player.getItemInHand(with);
        int count = stack.getCount();
        var swing = stack.getInteractAnimation();
        InteractionResult result = mc.gameMode.useItemOn(player, with, hit);
        if (result instanceof InteractionResult.Success success
                && success.swingSource() == InteractionResult.SwingSource.PREDICTED) {
            player.swing(with, swing, false);
            if (!stack.isEmpty() && (stack.getCount() != count || player.hasInfiniteMaterials())) player.itemUsed(with);
        }
        return result;
    }

    public static void endTick(Minecraft mc) {
        pressed = false;
        if (active != null && (!mc.options.keyUse.isDown() || mc.player != active.player || mc.level != active.level))
            active = null;
    }
}
