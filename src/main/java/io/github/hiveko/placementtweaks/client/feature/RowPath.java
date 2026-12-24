package io.github.hiveko.placementtweaks.client.feature;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.Vec3;

final class RowPath {
    static final int LIMIT = 3;
    private Vec3 anchor;
    private Vec3 look;
    private Vec3 lastFeet;
    private Vec3 walked;
    private boolean bridge;
    private boolean floor;
    // The click selects the backing face. Only a successful sweep locks flight to it.
    private Direction plane;
    private boolean swept;
    private int coordinate;
    // A solid cell traversed in flight is never a placement or an acknowledgement.
    private BlockPos flightCursor;
    private boolean probeEdge;
    // At most one real support, never a queue of predicted walking targets.
    private BlockPos exitSupport;
    // An interrupted turn may still start at the height of the block it left: a
    // double slab, or any block with a full top beside it.
    // Keep that landing separate from the pending step discarded by Sneak/Attack.
    private BlockPos fullLanding;
    private BlockPos continuing;
    BlockPos last;

    RowPath(BlockPos first, Vec3 player, Vec3 aim) {
        flightCursor = last = first;
        walked = lastFeet = anchor = player;
        look = aim;
    }

    void startSurface(Direction face) {
        swept = false;
        plane = face;
        coordinate = last.get(face.getAxis());
        floor = face == Direction.UP;
    }

    void bridge() {
        bridge = true;
        exitSupport = null;
        swept = false;
        plane = null;
        continuing = null;
    }

    boolean onPlane(BlockPos pos) {
        return plane == null || pos.get(plane.getAxis()) == coordinate;
    }

    void interruptWalk(Vec3 feet) {
        walked = feet;
        exitSupport = null;
        probeEdge = false;
    }

    // Track walking even while waiting for server replies. Takeoff can only spend flight distance.
    void trackInput(Vec3 feet, boolean flying, boolean shift) {
        if (!flying) anchor = feet;
        if (flying) fullLanding = null;
        if (flying || shift) interruptWalk(feet);
        if (!shift) return;
        // Shift also means Descend. Keep horizontal flight, discard the change in height.
        if (flying) anchor = anchor.with(Direction.Axis.Y, feet.y);
        lastFeet = feet;
        continuing = null;
    }

    BlockPos walkingTarget(Surface world, Vec3 feet, double top) {
        return walkingTarget(world, feet, top, false);
    }

    BlockPos walkingTarget(Surface world, Vec3 feet, double top, boolean waiting) {
        Vec3 previous = walked;
        walked = feet;
        BlockPos support = exitSupport;
        exitSupport = null;
        probeEdge = feet.subtract(previous).lengthSqr() > 1e-10;
        // A lower-slab bend changes the next item state while the player
        // can still be standing on the original full block.
        boolean atRowHeight = Math.abs(feet.y - (last.getY() + top)) <= 0.02;
        if (fullLanding != null && (atRowHeight || !world.inRange(fullLanding)
                || Math.abs(feet.y - (fullLanding.getY() + 1)) > 0.02
                || Math.abs(feet.x - (fullLanding.getX() + .5)) > .8
                || Math.abs(feet.z - (fullLanding.getZ() + .5)) > .8
                || !world.fullTop(fullLanding))) fullLanding = null;
        boolean atExitHeight = fullLanding != null;
        if (!bridge && (!floor || (!atRowHeight && !atExitHeight))) return null;
        if (bridge && (feet.y < last.getY() + .45 || feet.y > last.getY() + 2.3)) return null;
        // On a level floor a shifted camera ray can still point down the old
        // heading. Let the feet choose the exit. Jumps retain the ray fallback.
        probeEdge = false;
        BlockPos foot = BlockPos.containing(feet.x, last.getY(), feet.z);
        if (!world.inRange(foot)) return null;
        if (world.replaceable(foot)) {
            // The centre can cross one or both boundaries while the window
            // is full. Recheck the lip and current foot on every waiting tick.
            if (!bridge && world.supported(foot, Direction.UP)) return null;
            double distanceSquared = feet.subtract(previous).horizontalDistanceSqr();
            if (distanceSquared > 2.25) return null;
            if (!nearby(world, support, foot)) {
                // Releasing Sneak or Attack alone cannot start a placement.
                if (distanceSquared < 1e-10) return null;
                BlockPos prior = BlockPos.containing(previous.x, last.getY(), previous.z);
                support = nearby(world, prior, foot) ? prior : adjacentSupport(world, foot);
                if (support == null) return null;
            }
            exitSupport = support;
            return foot;
        }
        if (waiting) return null;
        BlockPos ahead = project(feet, previous);
        if (ahead == null || ahead.equals(foot) || !world.inRange(ahead) || !world.replaceable(ahead)
                || (!bridge && world.supported(ahead, Direction.UP))) return null;
        // A predicted bend can fill the last server slot before the player
        // crosses. Finish the handoff only once the destination is placed.
        exitSupport = foot;
        return ahead;
    }

    private static boolean nearby(Surface world, BlockPos support, BlockPos foot) {
        return support != null && support.getY() == foot.getY()
                && Math.abs(support.getX() - foot.getX()) <= 1 && Math.abs(support.getZ() - foot.getZ()) <= 1
                && world.inRange(support) && !world.replaceable(support);
    }

    private static BlockPos adjacentSupport(Surface world, BlockPos foot) {
        BlockPos fallback = null;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos base = foot.relative(side.getOpposite());
            if (!world.canAttach(base, side)) continue;
            if (world.standingOn(base)) return base;
            if (fallback == null) fallback = base;
        }
        return fallback;
    }

    boolean canStartEdge() { return probeEdge && !bridge && (plane == null || plane == Direction.UP); }

    boolean startEdge(Surface world, Vec3 feet, Vec3 aim, BlockPos pos, Direction dir) {
        // A shifted ray can see a distant lip while the player is still sweeping.
        BlockPos foot = BlockPos.containing(feet.x, pos.getY(), feet.z);
        double height = feet.y - pos.getY();
        if (foot.distManhattan(pos) > 1 || height < 0.45 || height > 2.3) return false;
        if (!canStartEdge() || !onPlane(pos) || !dir.getAxis().isHorizontal() || !world.inRange(pos)
                || !world.replaceable(pos) || !world.supported(pos, dir) || !world.step(pos, dir)) return false;
        advance(pos, feet, aim, false);
        bridge();
        return true;
    }

    boolean bridging() { return bridge; }

    boolean swept() { return swept; }

    boolean matchesFace(Direction face) { return plane == face; }

    /** A block of a line that follows the view: for everything after the line, the row counts as swept. */
    void swept(BlockPos next, Vec3 feet, Vec3 aim) {
        advance(next, feet, aim, true);
        swept = true;
    }

    /** The view at the last block. */
    Vec3 look() { return look; }

    boolean turned(Vec3 aim) { return look.distanceToSqr(aim) > 1.0e-6; }

    void holdFlight(Vec3 feet) {
        anchor = feet;
        flightCursor = last;
    }

    private BlockPos project(Vec3 feet, Vec3 previous) {
        Vec3 delta = feet.subtract(previous);
        double distance = Math.sqrt(delta.horizontalDistanceSqr());
        if (distance < 1e-5 || distance > 1.5) return null;
        // Predict one walking tick. A fixed extra half-block commits the old
        // heading at the centre of a turn, even when barely moving.
        double scale = distance > 1 ? 1 / distance : 1;
        return BlockPos.containing(feet.x + delta.x * scale, last.getY(),
                feet.z + delta.z * scale);
    }

    // Project movement into the swept plane. Consume the discarded component
    // so it cannot produce an extra layer after a sideways flight step.
    Direction movement(Vec3 player, boolean flying, boolean slab) {
        if (!flying) return null;
        if (swept) anchor = anchor.with(plane.getAxis(), player.get(plane.getAxis()));
        Vec3 d = player.subtract(anchor);
        double x = Math.abs(d.x), z = Math.abs(d.z);
        if (!slab && Math.abs(d.y) >= 1 && Math.abs(d.y) > Math.max(x, z))
            return d.y > 0 ? Direction.UP : Direction.DOWN;
        if (Math.max(x, z) < 1) return null;
        if (x >= z) return d.x > 0 ? Direction.EAST : Direction.WEST;
        return d.z > 0 ? Direction.SOUTH : Direction.NORTH;
    }

    BlockPos pillar(Vec3 feet, Vec3 aim, boolean flying, SlabType half) {
        if (bridge || (plane != null && plane != Direction.UP) || flying || aim.y >= -0.65
                || feet.x < last.getX() || feet.x >= last.getX()+1
                || feet.z < last.getZ() || feet.z >= last.getZ()+1) return null;
        // A lower slab must be completed before placing the next lower slab above it.
        double height = half == null ? 2 : half == SlabType.BOTTOM ? 1 : 1.5;
        if (feet.y < last.getY() + height || feet.y >= last.getY() + height + 1) return null;
        return half == SlabType.BOTTOM ? last : last.above();
    }

    boolean sweep(BlockPos target, Direction face, Vec3 feet, Vec3 aim) {
        if (bridge || last.equals(target) || !onPlane(target)) return false;
        if (plane == null && last.get(face.getAxis()) != target.get(face.getAxis())) return false;
        double x = feet.x - lastFeet.x, z = feet.z - lastFeet.z;
        double y = face.getAxis().isHorizontal() ? feet.y - lastFeet.y : 0;
        return target.equals(continuing) || look.distanceToSqr(aim) > 1.0e-6 || x * x + y * y + z * z >= 0.01;
    }

    Direction toward(BlockPos target) {
        int dx = target.getX() - last.getX(), dy = target.getY() - last.getY(), dz = target.getZ() - last.getZ();
        if (dx == 0 && dy == 0 && dz == 0) return null;
        if (Math.abs(dy) > Math.max(Math.abs(dx), Math.abs(dz))) return dy > 0 ? Direction.UP : Direction.DOWN;
        if (Math.abs(dx) >= Math.abs(dz)) return dx > 0 ? Direction.EAST : Direction.WEST;
        return dz > 0 ? Direction.SOUTH : Direction.NORTH;
    }

    void advance(BlockPos next, Vec3 feet, Vec3 aim, boolean surface) {
        fullLanding = null;
        floor = surface;
        walked = feet;
        continuing = null;
        lastFeet = anchor = feet;
        look = aim;
        last = flightCursor = next;
    }

    void fly(Direction dir, Vec3 feet, Vec3 aim) {
        continuing = null;
        walked = feet;
        anchor = anchor.relative(dir, 1);
        lastFeet = feet;
        look = aim;
        last = flightCursor = flightCursor.relative(dir);
        if (!swept && plane != null) coordinate = last.get(plane.getAxis());
    }

    static boolean visible(Vec3 eye, BlockPos next, java.util.function.Predicate<Vec3> clear) {
        Vec3 center = Vec3.atCenterOf(next);
        if (clear.test(center)) return true;
        // A ray to the centre can graze the last cube. Try the corners, on the nearer side first. The other side
        // counts too: from steeply below, the block under the cell hides all of it but the upper front edge.
        double near = eye.y > center.y ? 0.4999 : -0.4999;
        for (double y : new double[]{near, -near}) for (int x = -1; x <= 1; x += 2) for (int z = -1; z <= 1; z += 2) {
            if (clear.test(center.add(x * 0.49, y, z * 0.49))) return true;
        }
        return false;
    }

    interface Surface {
        boolean inRange(BlockPos pos);
        boolean replaceable(BlockPos pos);
        boolean step(BlockPos next, Direction side);
        default boolean standingOn(BlockPos pos) { return false; }
        default boolean fullTop(BlockPos pos) { return false; }
        default boolean existingBend(BlockPos pos, Direction side) { return canAttach(pos, side); }
        default boolean canAttach(BlockPos support, Direction side) {
            return inRange(support) && !replaceable(support);
        }
        default boolean supported(BlockPos pos, Direction face) {
            BlockPos base = pos.relative(face.getOpposite());
            return inRange(base) && !replaceable(base);
        }
    }

    void walk(Surface world, Vec3 feet, Vec3 aim, BlockPos goal) {
        BlockPos from = exitSupport;
        if (!nearby(world, from, goal) || !world.inRange(goal) || !world.replaceable(goal)) return;
        Direction x = goal.getX() > from.getX() ? Direction.EAST : Direction.WEST;
        Direction z = goal.getZ() > from.getZ() ? Direction.SOUTH : Direction.NORTH;
        Direction dir = from.getX() == goal.getX() ? z : x;
        if (from.distManhattan(goal) == 2) {
            // Prefer a usable existing face. Try the other axis if the first
            // cell cannot be placed. Never add two bends for one crossing.
            BlockPos bend = from.relative(x), other = from.relative(z);
            if (!world.existingBend(bend, z)) {
                if (world.existingBend(other, x)) bend = other;
                else {
                    if (!addBend(world, feet, aim, bend, x)) {
                        if (!addBend(world, feet, aim, other, z)) return;
                        bend = other;
                    }
                    if (!bridge && world.fullTop(from)) fullLanding = from;
                }
            }
            exitSupport = bend;
            dir = bend.getX() == goal.getX() ? z : x;
        } else if (!world.canAttach(from, dir)) {
            // The previous cell can carry the player but react to Use. Choose
            // another real face before trying the normal floor/axis fallbacks.
            BlockPos alternate = adjacentSupport(world, goal);
            if (alternate != null) dir = Direction.getNearest(goal.subtract(alternate), dir);
        }
        if (!world.step(goal, dir)) return;
        advance(goal, feet, aim, false);
        bridge();
    }

    private boolean addBend(Surface world, Vec3 feet, Vec3 aim, BlockPos pos, Direction dir) {
        if (!world.inRange(pos) || !world.replaceable(pos) || !world.step(pos, dir)) return false;
        advance(pos, feet, aim, !bridge);
        return true;
    }

    // A non-replaceable slab may accept a second half under vanilla rules.
    // It must not swallow a motion step. A plant can be replaced using the floor below.
    boolean trySweep(Surface world, Vec3 feet, Vec3 aim, BlockPos goal, Direction face,
                     boolean replacing, boolean flying) {
        return sweepSteps(world, feet, aim, goal, face, replacing, flying, LIMIT) > 0;
    }

    boolean exactSweep(Surface world, Vec3 feet, Vec3 aim, BlockPos goal, Direction face, boolean flying) {
        // A queued pick already records a distinct hit. Several can be
        // retired at identical feet and aim in one tick.
        if (bridge || !swept || face != plane || last.equals(goal) || !onPlane(goal)
                || !world.inRange(goal) || !world.replaceable(goal) || !world.supported(goal, face)
                || (flying && !backedBetween(world, goal, face)) || !world.step(goal, face)) return false;
        advance(goal, feet, aim, face == Direction.UP);
        return true;
    }

    int sweepSteps(Surface world, Vec3 feet, Vec3 aim, BlockPos goal, Direction face,
                   boolean replacing, boolean flying, int budget) {
        if (budget <= 0 || !onPlane(goal) || !world.inRange(goal) || !world.replaceable(goal)) return 0;
        if (plane != null) face = plane;
        else if (replacing && world.supported(goal, Direction.UP)) face = Direction.UP;
        if (!sweep(goal, face, feet, aim) || !world.supported(goal, face)) return 0;
        // Fill short straight skips. A diagonal between two picks gives no evidence
        // about which corner the mouse crossed. Only use the actual destination.
        int axes = (last.getX() == goal.getX() ? 0 : 1) + (last.getY() == goal.getY() ? 0 : 1)
                + (last.getZ() == goal.getZ() ? 0 : 1);
        if (flying && !backedBetween(world, goal, face)) return 0;
        int placed = 0;
        Direction dir = toward(goal);
        BlockPos cursor = last;
        while (placed < Math.min(budget, LIMIT)) {
            cursor = axes > 1 ? goal : cursor.relative(dir);
            if (flying) {
                // Backing and reach were checked across the whole line above.
                // Cross filled cells without spending a click or changing the anchor.
                if (!world.replaceable(cursor)) {
                    if (cursor.equals(goal)) break;
                    continue;
                }
            } else if (!world.inRange(cursor) || !world.supported(cursor, face) || !world.replaceable(cursor)) {
                cursor = goal;
            }
            if (!world.step(cursor, face)) break;
            placed++;
            advance(cursor, feet, aim, face == Direction.UP);
            if (plane == null) startSurface(face);
            swept = true;
            if (cursor.equals(goal)) break;
            continuing = goal;
        }
        return placed;
    }

    // Both straight and diagonal flight sweeps need continuous backing.
    private boolean backedBetween(Surface world, BlockPos goal, Direction face) {
        int dx = goal.getX() - last.getX(), dy = goal.getY() - last.getY(), dz = goal.getZ() - last.getZ();
        int steps = Math.max(Math.abs(dx), Math.max(Math.abs(dy), Math.abs(dz)));
        if (steps > 1 && !world.inRange(last)) return false;
        for (int i = 1; i < steps; i++) {
            double t = (double) i / steps;
            BlockPos cell = last.offset((int) Math.round(dx * t), (int) Math.round(dy * t), (int) Math.round(dz * t));
            if (!world.inRange(cell) || !world.supported(cell, face)) return false;
        }
        return true;
    }

    /** The way flown since the last block, if it was sideways and enough for the next one. Null on a swept wall. */
    Vec3 flownSideways(Vec3 feet, boolean slab) {
        if (swept && plane != Direction.UP) return null;
        Direction dir = movement(feet, true, slab);
        return dir == null || dir.getAxis().isVertical() ? null : feet.subtract(anchor).with(Direction.Axis.Y, 0);
    }

    void flight(Surface world, Vec3 feet, Vec3 aim, boolean slab) {
        for (int step = 0; step < LIMIT; step++) {
            Direction dir = movement(feet, true, slab);
            if (dir == null) return;
            BlockPos next = flightCursor.relative(dir);
            if (!world.inRange(next)) return;
            if (!world.replaceable(next)) {
                // Charge exactly one block of motion, even across a long obstruction.
                // Keep the real placement for server corrections and do not skip a failed click.
                flightCursor = next;
                anchor = anchor.relative(dir, 1);
                continuing = null;
                continue;
            }
            if (!world.step(next, dir)) return;
            fly(dir, feet, aim);
        }
    }
}
