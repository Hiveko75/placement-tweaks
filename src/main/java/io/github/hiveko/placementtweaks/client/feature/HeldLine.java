package io.github.hiveko.placementtweaks.client.feature;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import java.util.function.Predicate;

/**
 * A straight line at one height. Its direction is set once per hold: by the first two blocks when the player stands
 * still, by the flight when flying, then also diagonal. After that a turn does not bend it. The view or the
 * flight only moves its end. Standing still, sweeping back beside the line starts the next one directly next to it.
 */
final class HeldLine {
    /** The line has to be this close to the crosshair (cosine of 30 degrees). */
    private static final double NEAR = Math.cos(Math.toRadians(30));
    /** Between straight and diagonal: tangent of 22.5 degrees. */
    private static final double DIAGONAL = Math.sqrt(2) - 1;

    private static final double AHEAD = Math.toRadians(40);

    /** One step along the line. */
    final int dx, dz;
    /** Follows the crosshair. Otherwise only the flight. */
    final boolean byView;
    private final int y;
    private int x0, z0;
    private Vec3 feet;
    // The cells asked for so far, counted from the first block, both ends included
    private int min, max;
    // Towards which end it went last
    private int heading = 1;
    // How far the end is ahead of the player, for the moments when the view is somewhere else
    private double lead;

    private HeldLine(BlockPos first, int dx, int dz, Vec3 feet, boolean byView) {
        x0 = first.getX();
        y = first.getY();
        z0 = first.getZ();
        this.dx = dx;
        this.dz = dz;
        this.feet = feet;
        this.byView = byView;
        lead = -index(feet);
    }

    /**
     * Along the blocks only: a quick sweep often passes the corner of a block, which means no diagonal.
     *
     * @param before the view at the first block
     * @param look   the view now, on the second one
     */
    static HeldLine sweep(BlockPos first, BlockPos second, Vec3 eye, Vec3 before, Vec3 look, Vec3 feet) {
        Vec3 from = spot(eye, before, first.getY()), to = spot(eye, look, first.getY());
        Vec3 way = new Vec3(second.getX() - first.getX(), 0, second.getZ() - first.getZ());
        if (from != null && to != null) {
            double r0 = from.length(), r1 = to.length();
            double turn = Math.atan2(from.z * to.x - from.x * to.z, from.x * to.x + from.z * to.z);
            // A round sweep: the block beside is often reached after the one behind. Look where the turn is heading.
            double arc = Math.abs(turn) * r1;
            if (arc < 1.5 && arc > 2.5 * Math.abs(r1 - r0)) way = from.yRot((float) Math.copySign(AHEAD, turn)).subtract(from);
            else if (Math.abs(way.x) == Math.abs(way.z)) way = to.subtract(from);
        }
        boolean alongX = Math.abs(way.x) >= Math.abs(way.z);
        return new HeldLine(first, alongX ? (int) Math.signum(way.x) : 0, alongX ? 0 : (int) Math.signum(way.z), feet, true);
    }

    /** From the feet to the place where the view meets this height, or null. */
    private static Vec3 spot(Vec3 eye, Vec3 look, int y) {
        double t = (y - eye.y) / look.y;
        return t > 0 && t < 100 ? new Vec3(look.x * t, 0, look.z * t) : null;
    }

    /** The nearest of the eight directions to this way flown. */
    static HeldLine flight(BlockPos first, Vec3 way, Vec3 feet, boolean byView) {
        double ax = Math.abs(way.x), az = Math.abs(way.z);
        return new HeldLine(first, ax >= az * DIAGONAL ? (int) Math.signum(way.x) : 0,
                az >= ax * DIAGONAL ? (int) Math.signum(way.z) : 0, feet, byView);
    }

    /** At least as far as level with this cell. */
    void reachTo(BlockPos cell) {
        int goal = (int) Math.floor(index(Vec3.atCenterOf(cell)) + 0.5);
        if (goal > max) max = goal;
    }

    boolean diagonal() { return dx != 0 && dz != 0; }

    BlockPos cell(int index) { return new BlockPos(x0 + dx * index, y, z0 + dz * index); }

    int length() { return max - min + 1; }

    /** The cells in the order they are placed, from where the line began to where it went. */
    BlockPos ordered(int index) { return cell(heading > 0 ? min + index : max - index); }

    int heading() { return heading; }

    boolean leftBehind(Vec3 now) { return now.subtract(feet).horizontalDistanceSqr() > 0.0625; }

    private double index(Vec3 p) {
        return ((p.x - x0 - 0.5) * dx + (p.z - z0 - 0.5) * dz) / (dx * dx + dz * dz);
    }

    private int side(BlockPos cell) { return Integer.signum((cell.getX() - x0) * dz - (cell.getZ() - z0) * dx); }

    /** Level with the spot on the ground under the crosshair. NaN if the view is too far from the line, or not on the ground. */
    double viewed(Vec3 eye, Vec3 look) {
        double h = y - eye.y, t = h / look.y;
        if (!(t > 0)) return Double.NaN;
        double index = index(eye.add(look.scale(t)));
        // Far out only the direction counts, the reach ends the line.
        index = Math.max(min - 32, Math.min(max + 32, index));
        Vec3 there = new Vec3(x0 + 0.5 + dx * index - eye.x, h, z0 + 0.5 + dz * index - eye.z);
        return there.normalize().dot(look) >= NEAR ? index : Double.NaN;
    }

    /**
     * @param hit    the block under the crosshair, or null. In flight nothing under it means that only the flight counts
     * @param seen   the free cell on the ground under the crosshair, or null
     * @param filled whether there is nothing left to place in the cells asked for so far
     */
    void update(Vec3 eye, Vec3 look, Vec3 now, boolean flying, BlockPos hit, BlockPos seen, boolean filled, Predicate<BlockPos> reach) {
        double point = !byView ? Double.NaN : hit != null && hit.getY() == y && side(hit) == 0
                ? index(Vec3.atCenterOf(hit)) : flying && hit == null ? Double.NaN : viewed(eye, look);
        boolean away = Double.isNaN(point);
        if (away && !flying) return;
        if (away) point = index(now) + lead;
        // By view the cell under the crosshair. By flight a cell for each whole block flown.
        int goal = byView ? (int) Math.floor(point + 0.5) : (int) point;
        // It grows cell by cell and ends with the reach.
        int end = goal > max ? max : goal < min ? min : goal;
        while (end != goal && reach.test(cell(end + Integer.signum(goal - end)))) end += Integer.signum(goal - end);
        goal = end;
        // On the way a glance back does not turn it round. Hovering is like standing.
        boolean oneWay = flying && byView && leftBehind(now);
        // The view leads at the end of the line. Further back it is only a glance.
        if (!away && (heading > 0 ? goal >= max : goal <= min)) lead = point - index(now);
        if (goal > max && !(oneWay && heading < 0)) {
            max = goal;
            heading = 1;
        } else if (goal < min && !(oneWay && heading > 0)) {
            min = goal;
            heading = -1;
        } else if (!away && filled && seen != null && !leftBehind(now)) {
            // Two cells back, so that an unsteady hand does not start a line in the middle of another.
            int back = heading > 0 ? max - goal : goal - min, side = side(seen);
            if (seen.getY() != y || side == 0 || back < Math.max(1, Math.min(2, length() - 1))) return;
            x0 += side * dz;
            if (!diagonal()) z0 -= side * dx;
            if (heading > 0) min = goal;
            else max = goal;
            heading = -heading;
        }
    }
}
