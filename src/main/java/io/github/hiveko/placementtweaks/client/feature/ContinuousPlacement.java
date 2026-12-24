package io.github.hiveko.placementtweaks.client.feature;

import io.github.hiveko.placementtweaks.PlacementTweaks;
import io.github.hiveko.placementtweaks.client.integrations.LeawindPlacement;
import io.github.hiveko.placementtweaks.client.handler.PlacementRay;
import io.github.hiveko.placementtweaks.client.integrations.AccuratePlacement;
import io.github.hiveko.placementtweaks.client.integrations.AxiomPlacement;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import java.util.ArrayDeque;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;

/** Client input thread only. Vanilla owns the first click and all non-row uses. */
public final class ContinuousPlacement implements RowPath.Surface {
    private static ContinuousPlacement active;
    private static boolean fresh;
    private final LocalPlayer player;
    private final Level level;
    private final BlockItem item;
    private final InteractionHand hand;
    private RepeatTarget target;
    private final Predictions pending = new Predictions();
    private final boolean remote;
    private boolean stopped;
    private static final boolean TRACE = Boolean.getBoolean("placement-tweaks.trace");
    private final RowPath row;
    // Positions belong to this hold only. Identical blocks already in the world
    // can still serve as ordinary supports.
    private final LongOpenHashSet placedHere = new LongOpenHashSet();
    private final int slot;
    private int tick;
    private int lastInteraction;
    private int lastPlacement;
    private boolean failedUse;
    private boolean updating;
    private Direction verticalEdge;
    // Outwards from the edge where this hold began, until the player builds on by walking or flying.
    private Direction ledge;
    private BlockPos ledgeGoal;
    private Vec3 lastFeet;
    // On the ground: may become a line with the second block, and the line itself.
    private boolean lineOpen;
    private HeldLine line;
    private BlockPos approach;
    // Current picks expire each tick. Only a full server window can defer a
    // supported sweep hit. Never store an interaction or a mutable position.
    private record Pick(BlockHitResult hit, BlockState support, Vec3 aim, int sampled) {
        boolean sameFace(BlockHitResult other) {
            return hit.getDirection() == other.getDirection() && hit.getBlockPos().equals(other.getBlockPos());
        }
    }
    private static final int MAX_PICKS = 12;
    private final ArrayDeque<Pick> picks = new ArrayDeque<>(MAX_PICKS);
    private static final int MAX_WAIT = 16;
    private final ArrayDeque<Pick> waiting = new ArrayDeque<>();
    private boolean keepWaiting;
    private boolean handled;

    private ContinuousPlacement(LocalPlayer player, BlockItem item, BlockPlaceContext ctx, BlockState first, PlacementRay ray) {
        this.player = player;
        level = player.level();
        this.item = item;
        hand = ctx.getHand();
        target = RepeatTarget.from(first, ctx.getClickedFace());
        slot = player.getInventory().getSelectedSlot();
        row = new RowPath(ctx.getClickedPos().immutable(), player.position(), ray.gestureLook());
        lastInteraction = player.tickCount;
        Direction surface = ctx.getClickedFace();
        if (ctx.replacingClickedOnBlock() && supported(row.last, Direction.UP)) surface = Direction.UP;
        row.startSurface(surface);
        lineOpen = surface == Direction.UP;
        if (surface.getAxis().isHorizontal() && !ctx.replacingClickedOnBlock())
            startHorizontal(row.last.relative(surface.getOpposite()));
        tick = player.tickCount;
        remote = !Minecraft.getInstance().isLocalServer();
        record(row.last, first, true);
    }

    private static boolean enabled() {
        var mod = PlacementTweaks.getInstance();
        return mod != null && mod.config.enabled && mod.config.continuousPlacement
                && !AccuratePlacement.busy() && !AxiomPlacement.busy();
    }

    /** A row is running or waits for the button to be released. */
    public static boolean holding() { return active != null; }

    public static void beginClick() {
        active = null;
        fresh = enabled();
    }

    public static void placed(BlockPlaceContext ctx, BlockItem item) {
        if (!fresh || ctx.getPlayer() != Minecraft.getInstance().player
                || !(ctx.getPlayer() instanceof LocalPlayer player)) return;
        fresh = false;
        if (!Minecraft.getInstance().options.keyUse.isDown() || player.isShiftKeyDown()
                || player.isSpectator() || item.getClass() != BlockItem.class
                || item.getBlock() instanceof BaseEntityBlock
                || (ctx.getHand() == InteractionHand.OFF_HAND && !PlacementTweaks.getInstance().config.offhand)) return;
        BlockPos pos = ctx.getClickedPos();
        BlockState state = player.level().getBlockState(pos);
        if (!state.is(item.getBlock()) || state.hasBlockEntity() || unstable(player.level(), pos, item)) return;
        SlabType half = state.getValueOrElse(BlockStateProperties.SLAB_TYPE, null);
        if (half == SlabType.DOUBLE && !Minecraft.getInstance().options.keyJump.isDown()
                || !(item.getBlock() instanceof SlabBlock)
                && !state.isCollisionShapeFullBlock(player.level(), pos)) return;
        PlacementRay ray = PlacementRay.forPlayer(player, PlacementTweaks.getInstance().config.cameraAim);
        if (ray != null) active = new ContinuousPlacement(player, item, ctx, state, ray);
    }

    @Override public boolean standingOn(BlockPos support) {
        return !player.getAbilities().flying && player.onGround() && player.isSupportedBy(support);
    }

    private void startHorizontal(BlockPos support) {
        // A wall block backed by ground must remain a sweep even after a hop onto it.
        if (standingOn(support)) row.bridge();
        else if (!player.getAbilities().flying && openBelowStart()) approach = support;
    }

    private boolean openBelowStart() {
        BlockPos below = row.last.below();
        // Only the placed block needs to be in reach. The cell below is never clicked.
        return inRange(row.last) && level.isLoaded(below) && replaceable(below);
    }

    static void bridge(PlacementFeature.PlacementTarget target) {
        if (active == null || !active.row.last.equals(target.pos())) return;
        if (target.dir().getAxis().isHorizontal()) {
            active.row.startSurface(target.dir());
            active.startHorizontal(target.support());
            active.ledge = target.dir();
        } else {
            active.approach = null;
            active.lineOpen = false;
            // Keep the first vertical reacharound under the same held-use guard.
            // A vanilla retry here could hit the front of the just-placed block.
            active.verticalEdge = target.dir();
            active.row.startSurface(target.dir());
        }
    }

    private void record(BlockPos pos, BlockState state, boolean freshPlacement) {
        if (!freshPlacement) approach = null;
        if (!row.bridging()) placedHere.add(pos.asLong());
        lastPlacement = player.tickCount;
        if (remote) pending.add(((PredictionSource) level).placementtweaks$currentSequence(), pos, state);
        if (TRACE) PlacementTweaks.LOGGER.info("Placement Tweaks {} tick {} {} {} {}",
                freshPlacement ? "start" : "repeat", player.tickCount, hand, pos, state);
    }

    public static void acknowledge(Level world, int sequence) {
        ContinuousPlacement hold = active;
        if (hold == null || hold.level != world || !hold.remote) return;
        hold.pending.acknowledge(sequence, e -> {
            BlockState actual = world.getBlockState(e.pos());
            return actual.is(e.state().getBlock()) && RepeatTarget.from(e.state(), Direction.UP).matches(actual);
        });
    }

    public static void endTick(Minecraft mc) {
        fresh = false;
        if (active == null) return;
        // handleKeybinds may have been skipped (for instance during a pause).
        active.picks.clear();
        if (!active.handled) active.waiting.clear();
        active.handled = false;
        if (!mc.options.keyUse.isDown() || mc.player != active.player || mc.level != active.level) active = null;
        else if (mc.gui.screen() != null || !mc.isWindowActive() || AxiomPlacement.menuOpen()) active.stop();
    }

    private void stop() {
        stopped = true;
        picks.clear();
        waiting.clear();
    }

    public static boolean repeat(Minecraft mc) {
        fresh = false;
        if (active == null) return false;
        if (active.player != mc.player || active.level != mc.level || !mc.options.keyUse.isDown()) {
            active = null;
            return false;
        }
        if (AxiomPlacement.menuOpen()) {
            active.stop();
            return true;
        }
        if (!enabled()) {
            active = null;
            return false;
        }
        ContinuousPlacement hold = active;
        if (hold.tick == hold.player.tickCount) return true;
        hold.handled = true;
        hold.keepWaiting = false;
        hold.updating = true;
        try {
            hold.update(mc);
        } finally {
            hold.picks.clear();
            if (!hold.keepWaiting) hold.waiting.clear();
            hold.updating = false;
        }
        return active != null;
    }

    /** Client thread, after Minecraft.pick. Reuse its hit, with no additional world raycast. */
    public static void sample(Minecraft mc) {
        ContinuousPlacement hold = active;
        if (hold == null || hold.updating || hold.stopped) return;
        if (mc.player != hold.player || mc.level != hold.level || !mc.options.keyUse.isDown()) {
            active = null;
            return;
        }
        if (mc.gui.screen() != null || !mc.isWindowActive() || !hold.held() || AxiomPlacement.menuOpen()) {
            hold.stop();
            return;
        }
        if (hold.row.bridging()) return;
        if (mc.isPaused() || mc.gui.overlay() != null || mc.getCameraEntity() != hold.player
                || hold.player.isShiftKeyDown() || mc.options.keyAttack.isDown()
                || mc.hitResult == null || mc.hitResult.getType() == HitResult.Type.ENTITY) {
            hold.picks.clear();
            hold.waiting.clear();
            return;
        }
        if (!(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK
                || hold.ignoreHit(hit)) {
            hold.waiting.clear();
            return;
        }
        Pick previous = hold.picks.peekLast();
        if (previous != null && previous.sameFace(hit)) return;
        BlockPos pos = hit.getBlockPos().immutable();
        if (!hold.inRange(pos)) {
            hold.waiting.clear();
            return;
        }
        if (!hold.waiting.isEmpty() && (!hold.row.matchesFace(hit.getDirection()) || !hold.openCell(hit)))
            hold.waiting.clear();
        var ray = PlacementRay.forPlayer(hold.player, PlacementTweaks.getInstance().config.cameraAim);
        if (ray == null) return;
        if (hold.picks.size() == MAX_PICKS) hold.picks.removeFirst();
        hold.picks.addLast(new Pick(hit.withPosition(pos), hold.level.getBlockState(pos), ray.gestureLook(), hold.player.tickCount));
    }

    // An unsupported falling block cannot anchor a row. Leave normal held Use
    // in charge over air, fluids and other cells the game lets it fall through.
    static boolean unstable(BlockGetter world, BlockPos pos, BlockItem item) {
        return item.getBlock() instanceof FallingBlock && FallingBlock.isFree(world.getBlockState(pos.below()));
    }

    private boolean held() {
        return sameStack(hand, item, player.getItemInHand(hand), slot, player.getInventory().getSelectedSlot(),
                PlacementTweaks.getInstance().config.offhand);
    }

    static boolean sameStack(InteractionHand hand, BlockItem item, ItemStack stack, int slot, int selected, boolean offhand) {
        return selected == slot && !stack.isEmpty() && stack.getItem() == item
                && (hand != InteractionHand.OFF_HAND || offhand);
    }

    private void update(Minecraft mc) {
        if (stopped || tick == player.tickCount) return;
        tick = player.tickCount;
        if (!held() || mc.gui.screen() != null || !mc.isWindowActive() || pending.refused() || !player.isAlive()) {
            stopped = true;
            return;
        }
        Vec3 feet = player.position();
        Vec3 flown = lastFeet == null ? Vec3.ZERO : feet.subtract(lastFeet).with(Direction.Axis.Y, 0);
        boolean settled = lastFeet != null;
        boolean still = lastFeet == null || feet.distanceToSqr(lastFeet) < 4.0e-4;
        lastFeet = feet;
        boolean flying = player.getAbilities().flying;
        boolean shift = player.isShiftKeyDown();
        if (flying) approach = null;
        row.trackInput(feet, flying, shift);
        boolean allowFlight = !row.swept() || (mc.hitResult != null && mc.hitResult.getType() == HitResult.Type.MISS);
        if (flying && !allowFlight) row.holdFlight(feet);
        if (shift) return;
        if (mc.gameMode == null || mc.getCameraEntity() != player || mc.gui.overlay() != null || mc.isPaused()
                || mc.options.keyAttack.isDown() || player.isSpectator() || player.isUsingItem() || player.isHandsBusy()
                || mc.gameMode.isDestroying()) {
            row.interruptWalk(feet);
            return;
        }
        if (level.isLoaded(row.last) && item.getBlock() instanceof FallingBlock
                && (unstable(level, row.last, item) || level.getBlockState(row.last).isAir())) {
            active = null;
            return;
        }
        if (!level.isLoaded(row.last) || !matches(row.last, target)) {
            stopped = true;
            return;
        }
        failedUse = false;
        var ray = PlacementRay.forPlayer(player, PlacementTweaks.getInstance().config.cameraAim);
        if (ray == null || mc.hitResult == null) {
            row.interruptWalk(feet);
            return;
        }
        Vec3 aim = ray.gestureLook();
        boolean waitingForReply = !pending.ready(flying);
        if (!flying) {
            // A shallow click may land before the player reaches the lip.
            // Keep the side available for a wall sweep until actually standing there.
            if (approach != null) {
                if (row.swept() || !openBelowStart()) approach = null;
                else if (standingOn(approach) || standingOn(row.last)) {
                    row.bridge();
                    approach = null;
                }
            }
            // A mob in the crosshair is irrelevant to a footstep. Collision is still mandatory.
            BlockPos ahead = row.walkingTarget(this, feet, target.half() == SlabType.BOTTOM ? 0.5 : 1, waitingForReply);
            if (ahead != null || row.bridging()) {
                if (waitingForReply) return;
                if (ahead == null) {
                    if (settled && still && player.onGround()) alongLedge(mc, ray, feet, aim, false);
                } else if (feet.y >= row.last.getY() + 0.45 && feet.y <= row.last.getY() + 2.3) {
                    BlockPos before = row.last;
                    row.walk(this, feet, aim, ahead);
                    if (!row.last.equals(before)) ledge = null;
                }
                return;
            }
        }
        // On foot a line is drawn standing still. While walking the blocks follow the crosshair.
        if (lineOpen && !flying && (!still || !player.onGround())) lineOpen = false;
        if (line != null && flying && !still && placedHere.size() == 1) {
            // Only the second block makes it a line.
            line = null;
            lineOpen = true;
        }
        if (line != null && !flying && (!line.byView || line.leftBehind(feet))) line = null;
        if (line != null) {
            if (!waitingForReply && (flying || player.onGround())) drawLine(mc, ray, feet, aim, flying);
            return;
        }
        if (waitingForReply) {
            defer(mc);
            return;
        }
        if (mc.hitResult.getType() == HitResult.Type.ENTITY) return;
        BlockPos up = row.pillar(feet, aim, flying, target.half());
        if (up != null && player.getDeltaMovement().y > 0) {
            RepeatTarget next = target.upward();
            if (place(mc, up, Direction.UP, next, true)) {
                target = next;
                row.advance(up, feet, aim, false);
                row.startSurface(Direction.UP);
                verticalEdge = null;
            }
            return;
        }

        if (settled && still && (flying || player.onGround()) && alongLedge(mc, ray, feet, aim, flying)) return;

        // A genuine footstep off the edge takes priority over old surface hits.
        if (!flying && !player.onGround() && verticalEdge == null && row.canStartEdge()
                && mc.hitResult.getType() == HitResult.Type.MISS) {
            var edge = PlacementFeature.edge(player, hand, ray, null);
            if (edge != null && row.startEdge(this, feet, aim, edge.pos(), edge.dir())) return;
        }

        int left = RowPath.LIMIT;
        Pick live = picks.peekLast();
        if (!waiting.isEmpty() && !stillSweeping(mc)) waiting.clear();
        boolean catchingUp = !waiting.isEmpty();
        while (!waiting.isEmpty() && left > 0 && pending.ready(flying)) {
            Pick pick = waiting.removeFirst();
            if (!validSample(pick)) {
                waiting.clear();
                break;
            }
            BlockPos dest = pick.hit.getBlockPos().relative(pick.hit.getDirection());
            // Only replay the sampled cell. Never interpolate from an old hit.
            if (!row.exactSweep(this, feet, pick.aim, dest, pick.hit.getDirection(), flying)) {
                waiting.clear();
                if (failedUse || stopped) return;
                break;
            }
            left--;
        }
        while (!picks.isEmpty()) {
            if (failedUse || stopped) return;
            if (left == 0 || !pending.ready(flying)) {
                if (catchingUp || !pending.ready(flying)) defer(mc);
                return;
            }
            Pick pick = picks.removeFirst();
            BlockPos base = pick.hit.getBlockPos();
            if (!inRange(base) || level.getBlockState(base) != pick.support) continue;
            if (startLine(pick.hit, feet, pick.aim, flying ? flown : Vec3.ZERO)) {
                drawLine(mc, ray, feet, aim, flying);
                return;
            }
            left -= sweepHit(pick.hit, feet, pick.aim, flying, left);
        }
        if (failedUse || stopped) return;
        if (left == 0 || !pending.ready(flying)) {
            if (!waiting.isEmpty()) defer(mc);
            return;
        }
        // A tick pick normally already occupies the last slot. Don't consume
        // it twice or reinterpret its support after an earlier placement.
        if (mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK
                && (live == null || !live.sameFace(hit))) {
            if (startLine(hit, feet, aim, flying ? flown : Vec3.ZERO)) {
                drawLine(mc, ray, feet, aim, flying);
                return;
            }
            left -= sweepHit(hit, feet, aim, flying, left);
        } else if (verticalEdge != null && mc.hitResult.getType() == HitResult.Type.MISS) {
            var edge = PlacementFeature.edge(player, hand, ray, verticalEdge);
            if (edge != null) left -= row.sweepSteps(this, feet, aim, edge.pos(), edge.dir(), false, flying, left);
        }
        if (left == RowPath.LIMIT && flying && allowFlight && verticalEdge == null && !failedUse && !stopped)
            flight(feet, aim);
    }

    private void flight(Vec3 feet, Vec3 aim) {
        BlockPos before = row.last;
        Vec3 way = row.flownSideways(feet, target.half() != null);
        if (way != null) {
            // The way flown so far sets the direction for the rest of the hold.
            line = HeldLine.flight(before, way, feet.subtract(way), false);
            ledge = null;
            lineOpen = false;
            fillLine(feet, aim, true, lineTo(Minecraft.getInstance(), null, feet, aim, true, RowPath.LIMIT));
            return;
        }
        row.flight(this, feet, aim, target.half() != null);
        if (!row.last.equals(before)) ledge = null;
    }

    /** The free cell a click on this hit would fill, if it lies on the ground at the height of the row. */
    private BlockPos groundCell(HitResult result) {
        if (!(result instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK || ignoreHit(hit)
                || hit.getDirection() != Direction.UP && !level.getBlockState(hit.getBlockPos()).canBeReplaced()) return null;
        BlockPos cell = new BlockPlaceContext(player, hand, player.getItemInHand(hand), hit).getClickedPos().immutable();
        return cell.getY() == row.last.getY() && inRange(cell) && replaceable(cell) && supported(cell, Direction.UP) ? cell : null;
    }

    private boolean startLine(BlockHitResult hit, Vec3 feet, Vec3 aim, Vec3 flown) {
        if (!lineOpen) return false;
        BlockPos cell = groundCell(hit);
        if (cell == null || cell.equals(row.last)) return false;
        lineOpen = false;
        double same = flown.x * (cell.getX() - row.last.getX()) + flown.z * (cell.getZ() - row.last.getZ());
        line = flown.length() > 0.05 && same > 0 ? HeldLine.flight(row.last, flown, feet, true)
                : HeldLine.sweep(row.last, cell, player.getEyePosition(), row.look(), aim, feet);
        line.reachTo(cell);
        return true;
    }

    private void drawLine(Minecraft mc, PlacementRay ray, Vec3 feet, Vec3 aim, boolean flying) {
        if (mc.hitResult.getType() == HitResult.Type.ENTITY) return;
        // A quick sweep: what the crosshair met between two ticks counts as well.
        while (!picks.isEmpty()) {
            Pick pick = picks.removeFirst();
            line.update(player.getEyePosition(), pick.aim, feet, flying, pick.hit.getBlockPos(), null, false, this::inRange);
        }
        int left = fillLine(feet, aim, flying, RowPath.LIMIT);
        if (failedUse || stopped) return;
        fillLine(feet, aim, flying, lineTo(mc, ray, feet, aim, flying, left));
    }

    private int lineTo(Minecraft mc, PlacementRay ray, Vec3 feet, Vec3 aim, boolean flying, int left) {
        line.update(ray == null ? player.getEyePosition() : ray.start(), aim, feet, flying,
                mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK ? hit.getBlockPos() : null,
                groundCell(mc.hitResult),
                left > 0 && pending.ready(flying), this::inRange);
        return left;
    }

    /** Places what is missing in the line. A cell that is hidden or occupied by a mob is left out for now. */
    private int fillLine(Vec3 feet, Vec3 aim, boolean flying, int left) {
        for (int i = 0; i < line.length() && left > 0 && pending.ready(flying); i++) {
            BlockPos cell = line.ordered(i);
            if (placedHere.contains(cell.asLong()) || !inRange(cell) || !replaceable(cell)) continue;
            Direction side = Direction.UP;
            if (!canAttach(cell.below(), Direction.UP)) {
                // Over a gap a line goes on only in flight, from block to block.
                if (!flying || !replaceable(cell.below())) continue;
                int heading = line.heading();
                BlockPos before = cell.offset(-line.dx * heading, 0, -line.dz * heading);
                side = line.dz == 0 ? Direction.getNearest(line.dx * heading, 0, 0, Direction.EAST)
                        : Direction.getNearest(0, 0, line.dz * heading, Direction.SOUTH);
                if (line.diagonal() && !replaceable(before) && replaceable(cell.relative(side.getOpposite()))) {
                    // A diagonal touches only at the corners, so there it needs a block in between.
                    Direction first = Direction.getNearest(line.dx * heading, 0, 0, Direction.EAST);
                    BlockPos between = before.relative(first);
                    if (!inRange(between) || !canExtendFlight(before, first) || !lineStep(between, first, feet, aim)) {
                        if (failedUse || stopped) return left;
                        continue;
                    }
                    if (--left == 0 || !pending.ready(true)) return left;
                }
                if (!canExtendFlight(cell.relative(side.getOpposite()), side)) continue;
            }
            if (lineStep(cell, side, feet, aim)) left--;
            else if (failedUse || stopped) return left;
        }
        return left;
    }

    private boolean canExtendFlight(BlockPos support, Direction side) {
        if (canAttach(support, side)) return true;
        // A side hit would turn this log. In single-player the previous step still
        // connects the line, and place() can choose a hit that preserves the axis.
        return !remote && target.axis() != null && target.axis() != side.getAxis()
                && placedHere.contains(support.asLong()) && inRange(support) && matches(support, target);
    }

    private boolean lineStep(BlockPos cell, Direction side, Vec3 feet, Vec3 aim) {
        if (!step(cell, side)) return false;
        if (line.byView) row.swept(cell, feet, aim);
        else row.advance(cell, feet, aim, true);
        return true;
    }

    /**
     * A row that began at an edge, with the player standing still: it follows the crosshair at the height of the row,
     * along the edge and then outwards, line by line. There is no surface to click there, so the cell is the one where
     * the view passes the top of the row (from below, its underside).
     */
    private boolean alongLedge(Minecraft mc, PlacementRay ray, Vec3 feet, Vec3 aim, boolean flying) {
        if (ledge == null) return false;
        BlockPos goal = row.turned(aim) ? ledgeCell(mc, ray) : ledgeGoal;
        ledgeGoal = null;
        if (goal == null || goal.equals(row.last) || !inRange(goal) || !replaceable(goal)) return false;
        // Fill a straight skip. Between two lines only the cell under the crosshair is certain.
        boolean straight = goal.getX() == row.last.getX() || goal.getZ() == row.last.getZ();
        Direction dir = row.toward(goal);
        BlockPos cursor = row.last;
        int placed = 0;
        while (placed < RowPath.LIMIT && pending.ready(flying) && !cursor.equals(goal)) {
            cursor = straight ? cursor.relative(dir) : goal;
            if (!replaceable(cursor)) continue;
            Direction side = canAttach(cursor.relative(dir.getOpposite()), dir) ? dir : ledgeSide(cursor);
            if (side == null) return placed > 0;
            if (!row.bridging()) {
                row.bridge();
                approach = null;
            }
            if (!step(cursor, side)) return true;
            row.advance(cursor, feet, aim, false);
            placed++;
        }
        if (!cursor.equals(goal)) ledgeGoal = goal;
        return true;
    }

    private Direction ledgeSide(BlockPos cell) {
        if (canAttach(cell.relative(ledge.getOpposite()), ledge)) return ledge;
        for (Direction side : Direction.Plane.HORIZONTAL) if (canAttach(cell.relative(side.getOpposite()), side)) return side;
        return null;
    }

    private BlockPos ledgeCell(Minecraft mc, PlacementRay ray) {
        if (mc.hitResult.getType() == HitResult.Type.ENTITY) return null;
        SlabType half = target.half();
        double top = row.last.getY() + (half == SlabType.BOTTOM ? 0.5 : 1), bottom = row.last.getY() + (half == SlabType.TOP ? 0.5 : 0);
        Vec3 start = ray.start(), delta = ray.delta();
        double y = start.y > top && delta.y < 0 ? top : start.y < bottom && delta.y > 0 ? bottom : Double.NaN;
        double t = (y - start.y) / delta.y;
        if (!(t <= 1)) return null;
        Vec3 point = start.add(delta.scale(t));
        // The floor beside the row is met at the same height. Anything nearer hides the place.
        if (mc.hitResult.getType() == HitResult.Type.BLOCK
                && start.distanceTo(mc.hitResult.getLocation()) < start.distanceTo(point) - 0.05) return null;
        // A quarter of a block over the side of the line is still this line, so a hand that is not quite steady keeps it.
        Direction.Axis across = ledge.getAxis();
        int line = row.last.get(across);
        double off = point.get(across) - line;
        if (off > -0.25 && off < 1.25) point = point.with(across, line + 0.5);
        return BlockPos.containing(point.x, row.last.getY(), point.z);
    }

    private boolean stillSweeping(Minecraft mc) {
        return remote && row.swept() && verticalEdge == null
                && mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK
                && !hit.isWorldBorderHit() && row.matchesFace(hit.getDirection())
                && inRange(hit.getBlockPos()) && !replaceable(hit.getBlockPos())
                && openCell(hit);
    }

    private boolean openCell(BlockHitResult hit) {
        BlockPos dest = hit.getBlockPos().relative(hit.getDirection());
        return row.onPlane(dest) && inRange(dest) && replaceable(dest);
    }

    private boolean validSample(Pick pick) {
        BlockPos base = pick.hit.getBlockPos();
        return tick - pick.sampled <= MAX_WAIT && row.matchesFace(pick.hit.getDirection())
                && inRange(base) && level.getBlockState(base) == pick.support
                && !pick.support.canBeReplaced() && openCell(pick.hit);
    }

    private void defer(Minecraft mc) {
        if (!stillSweeping(mc)) return;
        if (!waiting.isEmpty() && !validSample(waiting.getFirst())) waiting.clear();
        add: for (Pick pick : picks) {
            if (!validSample(pick)) continue;
            for (Pick prior : waiting) if (prior.sameFace(pick.hit)) continue add;
            if (waiting.size() == MAX_PICKS) {
                // Do not play back a partial path after a long stall.
                waiting.clear();
                return;
            }
            waiting.addLast(pick);
        }
        keepWaiting = !waiting.isEmpty();
    }

    private boolean ignoreHit(BlockHitResult hit) {
        BlockPos pos = hit.getBlockPos();
        return hit.isWorldBorderHit() || row.last.equals(pos)
                || (!row.matchesFace(hit.getDirection()) && placedHere.contains(pos.asLong())
                    && level.getBlockState(pos).is(item.getBlock()));
    }

    private int sweepHit(BlockHitResult hit, Vec3 feet, Vec3 aim, boolean flying, int budget) {
        if (!inRange(hit.getBlockPos()) || ignoreHit(hit)) return 0;
        BlockPlaceContext direct = new BlockPlaceContext(player, hand, player.getItemInHand(hand), hit);
        return row.sweepSteps(this, feet, aim, direct.getClickedPos().immutable(), hit.getDirection(),
                direct.replacingClickedOnBlock(), flying, budget);
    }

    @Override public boolean inRange(BlockPos pos) { return PlacementFeature.withinReach(player, pos); }
    @Override public boolean replaceable(BlockPos pos) { return level.getBlockState(pos).canBeReplaced(); }
    @Override public boolean canAttach(BlockPos support, Direction side) {
        return inRange(support) && nextHorizontal().onSupport(level, support, side) != null;
    }

    @Override public boolean fullTop(BlockPos pos) {
        return level.getBlockState(pos).isFaceSturdy(level, pos, Direction.UP);
    }

    @Override public boolean existingBend(BlockPos pos, Direction side) {
        // Locally a log can use a hit along its axis in the destination. A solid
        // neighbour already connects the row even though its side would turn the log.
        if (!remote && target.axis() != null && inRange(pos)) {
            return level.getBlockState(pos).isCollisionShapeFullBlock(level, pos);
        }
        return canAttach(pos, side);
    }

    private RepeatTarget nextHorizontal() {
        return target.half() == SlabType.DOUBLE ? target.upward() : target;
    }

    @Override public boolean step(BlockPos next, Direction side) {
        // A completed pillar slab is double only at the landing. Keep matching
        // that state until the first single slab actually succeeds.
        RepeatTarget expected = nextHorizontal();
        if (!place(Minecraft.getInstance(), next, side, expected, false)) return false;
        target = expected;
        return true;
    }

    private boolean place(Minecraft mc, BlockPos next, Direction side, RepeatTarget expected, boolean pillar) {
        if (stopped || failedUse || !held() || !pending.ready(player.getAbilities().flying)
                || pending.contains(next) || !PlacementFeature.withinReach(player, next)) return false;
        if (unstable(level, next, item)) {
            // Do not fall through to a second click if another step succeeded this tick.
            if (lastPlacement != tick) active = null;
            failedUse = true;
            return false;
        }
        boolean merge = pillar && next.equals(row.last) && target.half() == SlabType.BOTTOM;
        if (!merge && !level.getBlockState(next).canBeReplaced()) return false;
        Vec3 eye = player.getEyePosition();
        if (!RowPath.visible(eye, next, end -> clear(eye, end, next, merge))) return false;
        BlockPos base = next.relative(side.getOpposite());
        BlockHitResult hit;
        if (merge) hit = new BlockHitResult(Vec3.atCenterOf(next), Direction.UP, next, false);
        else {
            if (!PlacementFeature.withinReach(player, base)) return false;
            hit = expected.onSupport(level, base, side);
            if (hit == null) {
                // An upright log or an interactive neighbour can still use the floor.
                BlockPos floor = next.below();
                if (side != Direction.UP && inRange(floor))
                    hit = expected.onSupport(level, floor, Direction.UP);
                if (hit == null && expected.axis() != null) {
                    // A log can turn a corner if another support has the required axis.
                    for (Direction.AxisDirection sign : Direction.AxisDirection.values()) {
                        Direction face = Direction.fromAxisAndDirection(expected.axis(), sign);
                        BlockPos alternate = next.relative(face.getOpposite());
                        if (inRange(alternate)) hit = expected.onSupport(level, alternate, face);
                        if (hit != null) break;
                    }
                }
                if (hit == null && remote) return false;
                if (hit == null) hit = expected.hit(next, side);
            }
        }
        // Leawind may rotate the player. Only notify it for a concrete attempt,
        // at most once per vanilla Use interval, before computing the facing.
        if (tick - lastInteraction >= 4) {
            lastInteraction = tick;
            if (!LeawindPlacement.prepare()) {
                active = null;
                failedUse = true;
                return false;
            }
        }
        ItemStack stack = player.getItemInHand(hand);
        BlockPlaceContext ctx = new BlockPlaceContext(player, hand, stack, hit);
        if (!ctx.canPlace() || !player.mayUseItemAt(next, hit.getDirection(), stack)) return false;
        BlockState prediction = item.getBlock().getStateForPlacement(ctx);
        if (!expected.accepts(next, ctx, prediction) || !prediction.canSurvive(level, next)
                || !level.isUnobstructed(prediction, next, CollisionContext.of(player))) return false;
        if (!PlacementFeature.place(mc, hand, stack, hit)) {
            failedUse = true;
            return false;
        }
        if (!matches(next, expected)) {
            stopped = true;
            return false;
        }
        record(next, prediction, false);
        return true;
    }

    private boolean clear(Vec3 eye, Vec3 end, BlockPos next, boolean merge) {
        var hit = level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        return hit.getType() == HitResult.Type.MISS || merge && hit.getBlockPos().equals(next);
    }

    private boolean matches(BlockPos pos, RepeatTarget expected) {
        BlockState state = level.getBlockState(pos);
        return state.is(item.getBlock()) && expected.matches(state);
    }
}
