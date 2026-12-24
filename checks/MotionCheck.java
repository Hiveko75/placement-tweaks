package io.github.hiveko.placementtweaks.client.feature;

import io.github.hiveko.placementtweaks.client.handler.PlacementRay;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.Vec3;

public final class MotionCheck {
    private static int checks;
    private static final Vec3 DOWN = new Vec3(0, -1, 0);
    private static final Vec3 TURN = new Vec3(0, 0, 1);
    private static final BlockPos ZERO = BlockPos.ZERO;

    private static void check(boolean ok, String name) {
        if (!ok) throw new AssertionError(name);
        checks++;
    }

    private static final class Grid implements RowPath.Surface {
        final java.util.Set<BlockPos> filled = new java.util.HashSet<>();
        final java.util.Set<BlockPos> holes = new java.util.HashSet<>();
        int steps;
        int range = 10;
        BlockPos player = ZERO;
        Direction usedFace;
        Direction surface = Direction.UP;
        boolean blocked;
        boolean requireFace;
        BlockPos doubleLanding;
        public boolean doubleSlab(BlockPos pos) { return pos.equals(doubleLanding) && filled.contains(pos); }
        int limit = Integer.MAX_VALUE;
        public boolean inRange(BlockPos pos) { return pos.distManhattan(player) <= range; }
        public boolean replaceable(BlockPos pos) { return !filled.contains(pos); }
        public boolean supported(BlockPos pos, Direction face) { return face == surface && !holes.contains(pos); }
        public boolean step(BlockPos next, Direction side) {
            if (blocked || steps >= limit) return false;
            if (requireFace) check(filled.contains(next.relative(side.getOpposite())), "attachment face " + next);
            usedFace = side;
            check(inRange(next) && filled.add(next), "no duplicates or out-of-range placements");
            steps++;
            return true;
        }
    }

    // Test the footprint as well as support. A solid path with a spur is still wrong.
    private static void bridgeCorners(Direction d) {
        for (Direction side : new Direction[]{d.getClockWise(), d.getCounterClockWise()})
        for (int ticks : new int[]{100, 20, 5, 4})
        for (double height : new double[]{.5, 1})
        for (boolean pause : new boolean[]{false, true}) {
            BlockPos start = new BlockPos(-2, 0, -2);
            Vec3 from = new Vec3(-1.5, height, -1.5);
            var grid = new Grid();
            grid.requireFace = true;
            var row = new RowPath(start.relative(d), from, DOWN);
            row.bridge();
            grid.filled.add(start);
            grid.filled.add(row.last);
            var expected = new java.util.HashSet<BlockPos>();
            for (int i = 0; i <= 5; i++) expected.add(start.relative(d, i));
            BlockPos corner = start.relative(d, 5);
            for (int i = 1; i <= 3; i++) expected.add(corner.relative(side, i));
            for (int t = 1; t <= 8 * ticks; t++) {
                Vec3 feet = from.relative(d, Math.min(5, (double)t / ticks))
                        .relative(side, Math.max(0, (double)t / ticks - 5));
                grid.player = BlockPos.containing(feet.x, 0, feet.z);
                var ahead = row.walkingTarget(grid, feet, height);
                if (ahead != null) row.walk(grid, feet, DOWN, ahead);
                check(grid.filled.contains(grid.player), "missing bridge support");
                if (t == 5 * ticks) {
                    check(!grid.filled.contains(corner.relative(d)), "straight spur at " + d + " to " + side
                            + " at " + ticks + " ticks per block");
                    if (pause) check(row.walkingTarget(grid, feet, height) == null, "pause at corner");
                }
            }
            check(grid.filled.equals(expected), "only the two legs of the L " + d + "/" + side);
        }
    }

    private static void walk(Direction d) {
        for (double drift : new double[]{0, 10, -10, 45, -45}) {
            Vec3 feet = new Vec3(0.5, 1, 0.5).relative(d, 0.42);
            var row = new RowPath(ZERO.relative(d), feet, DOWN);
            row.bridge();
            var grid = new Grid();
            grid.requireFace = true;
            grid.filled.add(ZERO);
            grid.filled.add(row.last);
            check(row.walkingTarget(grid, feet, 1) == null, "stationary bridge");
            for (int tick = 1; tick <= 100; tick++) {
                Direction forward = tick <= 24 ? d : d.getClockWise();
                double speed = tick >= 50 && tick < 56 ? -0.215 : 0.215;
                feet = feet.relative(forward, speed * Math.cos(Math.toRadians(drift)))
                        .relative(forward.getClockWise(), speed * Math.sin(Math.toRadians(drift)));
                grid.player = BlockPos.containing(feet);
                var ahead = row.walkingTarget(grid, feet, 1);
                grid.blocked = tick == 14 || tick == 31;
                if (ahead != null) row.walk(grid, feet, DOWN, ahead);
                BlockPos foot = BlockPos.containing(feet.x, 0, feet.z);
                check(grid.filled.contains(foot), "support at turn, drift or retreat " + d + drift + "/" + tick);
                check(row.walkingTarget(grid, feet, 1) == null, "stationary after bridge");
            }
        }
    }

    private static void fly(Direction d, double lateral, boolean slab) {
        Direction side = d.getClockWise();
        var path = new RowPath(ZERO, Vec3.ZERO, DOWN);
        for (int i = 1; i <= 80; i++) {
            Vec3 pos = Vec3.ZERO.relative(d, 1.35 * i).relative(side, i * lateral);
            for (int j = 0; j < RowPath.LIMIT; j++) {
                Direction next = path.movement(pos, true, slab);
                if (next == null) break;
                check(next == d || next == side, "no backtracking");
                path.fly(next, pos, DOWN);
            }
            BlockPos wanted = ZERO.relative(d, (int) (1.35 * i)).relative(side, (int) (i * lateral));
            check(path.last.distManhattan(wanted) <= 1, "bounded diagonal lag " + i + " " + d);
            if (lateral == 0) check(path.last.equals(wanted), "straight flight distance");
        }
    }

    private static void sweep() {
        var path = new RowPath(ZERO, Vec3.ZERO, DOWN);
        for (Direction side : Direction.values()) {
            check(!path.sweep(ZERO.relative(side), side, Vec3.ZERO, TURN), "no new layer");
            check(!path.sweep(ZERO.relative(side), Direction.UP, Vec3.ZERO, DOWN), "no stationary growth");
        }
        check(path.sweep(ZERO.east(3), Direction.UP, Vec3.ZERO, TURN), "turn 90 degrees");
        var flick = new RowPath(ZERO, Vec3.ZERO, DOWN);
        var world = new Grid();
        BlockPos far = ZERO.east(5);
        for (int i = 0; i < 2; i++) {
            check(flick.sweep(far, Direction.UP, Vec3.ZERO, TURN), "continue five-cell flick");
            check(flick.trySweep(world, Vec3.ZERO, TURN, far, Direction.UP, false, false), "flick step");
            check(world.steps == (i == 0 ? 3 : 5), "bounded fill");
        }
        check(flick.movement(new Vec3(2, 0, 0), false, false) == null, "no growth stepping back");
        world.holes.add(far.south());
        flick.trySweep(world, Vec3.ZERO, DOWN, far.south(2), Direction.UP, false, false);
        check(flick.last.equals(far.south(2)) && world.steps == 6, "re-anchor after gap");
        BlockPos[] targets = {ZERO.east(3), ZERO.east(3).south(), ZERO.south(), ZERO.south().above(2),
                ZERO.south().above(2).west(), ZERO.south().west()};
        for (int i = 0; i < targets.length; i++) {
            BlockPos goal = targets[i];
            Vec3 aim = i % 2 == 0 ? TURN : DOWN;
            check(path.sweep(goal, i < 3 ? Direction.UP : Direction.NORTH, Vec3.ZERO, aim), "floor and wall turns");
            for (int j = 0; j < RowPath.LIMIT && !path.last.equals(goal); j++) {
                path.advance(path.last.relative(path.toward(goal)), Vec3.ZERO, aim, true);
            }
            check(path.last.equals(goal) && path.toward(goal) == null, "stop at aim");
            check(path.movement(Vec3.ZERO, false, false) == null, "no residual motion");
        }
    }

    private static void latency() {
        // Four simulated client ticks between placement and acknowledgement.
        var window = new Predictions();
        var due = new java.util.HashMap<Integer, Integer>();
        var path = new RowPath(ZERO, Vec3.ZERO, DOWN);
        class Remote implements RowPath.Surface {
            int tick;
            int sent;
            public boolean inRange(BlockPos p) { return Math.abs(p.getX() - tick * 1.1) <= 4.5; }
            public boolean replaceable(BlockPos p) { return p.getX() > sent; }
            public boolean step(BlockPos p, Direction side) {
                if (!window.ready(true)) return false;
                check(inRange(p) && p.equals(ZERO.east(sent + 1)), "in-reach consecutive step");
                window.add(++sent, p, null);
                due.put(tick + 4, sent);
                return true;
            }
        }
        var remote = new Remote();
        window.add(0, ZERO, null);
        due.put(4, 0);
        for (int tick = 1; tick <= 100; tick++) {
            remote.tick = tick;
            if (due.containsKey(tick)) window.acknowledge(due.get(tick), entry -> true);
            path.flight(remote, new Vec3(1.1 * tick, 0, 0), DOWN, false);
            check(remote.inRange(path.last), "bounded straight flight lag");
        }
        check(remote.sent == 110, "four-tick delayed flight");
    }

    private static void obstacles() {
        for (Direction d : Direction.values()) for (boolean slab : new boolean[]{true, false}) {
            if (slab && d.getAxis().isVertical()) continue;
            var grid = new Grid();
            var row = new RowPath(ZERO, Vec3.ZERO, DOWN);
            for (int i = 1; i <= 4; i++) grid.filled.add(ZERO.relative(d, i));
            for (int i = 1; i <= 4; i++) {
                Vec3 feet = Vec3.ZERO.relative(d, i + .9);
                row.flight(grid, feet, TURN, slab);
                check(row.last.equals(ZERO) && grid.steps == 0, "foreign blocks never become our anchor");
                row.flight(grid, feet, TURN, slab);
                check(grid.steps == 0, "no lookahead beyond flown distance");
            }
            Vec3 fifth = Vec3.ZERO.relative(d, 5);
            grid.blocked = true;
            row.flight(grid, fifth, TURN, slab);
            check(row.last.equals(ZERO), "failed step not consumed");
            grid.blocked = false;
            row.flight(grid, fifth, TURN, slab);
            check(row.last.equals(ZERO.relative(d, 5)) && grid.steps == 1, "resume after occupied strip");
            grid.range = 5;
            row.flight(grid, Vec3.ZERO.relative(d, 6), TURN, slab);
            check(grid.steps == 1, "stop at reach");
        }
        var grid = new Grid();
        grid.filled.add(ZERO.east());
        var row = new RowPath(ZERO, Vec3.ZERO, DOWN);
        var feet = new Vec3(2, 0, 0);
        check(row.trySweep(grid, feet, TURN, ZERO.east(3), Direction.UP, false, true), "cross backed occupied cell");
        check(grid.steps == 2 && grid.filled.contains(ZERO.east(2)) && row.last.equals(ZERO.east(3)),
                "occupied cells consume no placements");
        row.flight(grid, feet, TURN, false);
        check(row.last.equals(ZERO.east(3)) && grid.steps == 2, "sweep consumes prior flight distance");
        grid.holes.add(ZERO.east());
        check(!row.trySweep(grid, feet, DOWN, ZERO, Direction.UP, false, true), "no crossing unbacked cells");
        grid.holes.clear();
        check(row.sweepSteps(grid, feet, DOWN, ZERO.west(2), Direction.UP, false, true, 1) == 1
                && row.last.equals(ZERO), "skip two occupied positions with one placement left");
        check(row.trySweep(grid, feet, DOWN, ZERO.west(2), Direction.UP, false, true)
                && grid.steps == 5, "finish crossing on next tick");
    }

    private static void plane() {
        for (Direction face : Direction.values()) {
            Direction tangent = face.getAxis() == Direction.Axis.X ? Direction.NORTH : Direction.EAST;
            var grid = new Grid();
            grid.surface = face;
            var row = new RowPath(ZERO, Vec3.ZERO, DOWN);
            check(row.trySweep(grid, Vec3.ZERO, TURN, ZERO.relative(tangent), face, false, true), "start swept plane");
            Vec3 away = Vec3.ZERO.relative(face, 2);
            row.flight(grid, away, TURN, false);
            check(grid.steps == 1, "no extrusion along " + face);
            var sideways = away.relative(tangent, 1);
            row.flight(grid, sideways, TURN, false);
            row.flight(grid, sideways, TURN, false);
            check(grid.steps == 2 && row.last.equals(ZERO.relative(tangent, 2)), "discard old normal displacement");
            row.flight(grid, sideways.relative(face, 1), TURN, false);
            check(grid.steps == 2, "hold keeps the plane after a sideways flight step " + face);
            row.flight(grid, sideways.relative(face, -2).relative(tangent, 1), DOWN, false);
            check(grid.steps == 3 && row.last.equals(ZERO.relative(tangent, 3)), "reverse normal stays locked");
        }
    }

    private static void lockedSweeps() {
        for (Direction face : Direction.values()) for (boolean flying : new boolean[]{false, true}) {
            Direction across = face.getAxis() == Direction.Axis.X ? Direction.NORTH : Direction.EAST;
            Direction along = face.getAxis().isVertical() ? Direction.SOUTH : Direction.UP;
            BlockPos start = new BlockPos(-17, -60, 33);
            var row = new RowPath(start, Vec3.ZERO, DOWN);
            row.startSurface(face);
            var grid = new Grid();
            grid.player = start;
            grid.surface = face;
            for (int offset : new int[]{-1, 1}) {
                var outside = start.relative(across).relative(face, offset);
                // A new face would accept this target if it could redefine the plane.
                grid.surface = along;
                check(!row.trySweep(grid, Vec3.ZERO, TURN, outside, along, false, flying), "reject changed plane");
                check(grid.steps == 0 && row.last.equals(start), "no stray block or cursor movement");
            }
            grid.surface = face;
            BlockPos first = start.relative(across);
            check(row.trySweep(grid, Vec3.ZERO, TURN, first, across, false, flying), "same plane different face");
            check(grid.usedFace == face, "prefer original support");
            BlockPos diagonal = first.relative(across).relative(along);
            check(row.trySweep(grid, Vec3.ZERO, DOWN, diagonal, face, false, flying), "diagonal sample");
            check(grid.steps == 2 && grid.filled.contains(diagonal), "no invented corner");
            check(row.sweepSteps(grid, Vec3.ZERO, TURN, diagonal.relative(across, 4), face, false, flying, 1) == 1,
                    "one step left in shared budget");
            check(grid.steps == 3 && row.last.equals(diagonal.relative(across)), "no budget overrun");
            check(row.sweepSteps(grid, Vec3.ZERO, DOWN, diagonal.relative(across, 2), face, false, flying, 0) == 0,
                    "empty budget");
            for (BlockPos pos : grid.filled) check(pos.get(face.getAxis()) == start.get(face.getAxis()), "fixed coordinate");
            BlockPos far = row.last.relative(across, 2).relative(along, 2);
            if (flying) {
                grid.holes.add(row.last.relative(across).relative(along));
                check(!row.trySweep(grid, Vec3.ZERO, DOWN, far, face, false, true), "no diagonal jump over air");
                grid.holes.clear();
            }
            check(row.trySweep(grid, Vec3.ZERO, DOWN, far, face, false, flying), "resume on a backed diagonal");
            check(grid.steps == 4 && row.last.equals(far), "only the sampled diagonal endpoint");
        }
    }

    private static void edges() {
        for (double height : new double[]{.5, 1}) for (Direction d : Direction.Plane.HORIZONTAL) {
            Vec3 feet = new Vec3(.5, height, .5);
            var row = new RowPath(ZERO, feet, DOWN);
            var grid = new Grid();
            grid.filled.add(ZERO);
            grid.holes.add(ZERO.relative(d));
            check(row.trySweep(grid, feet, TURN, ZERO.relative(d.getClockWise(), 2), Direction.UP, false, false),
                    "sweep beyond support");
            Vec3 moved = feet.relative(d, .2);
            check(row.walkingTarget(grid, moved, height) == null && !row.bridging(), "stay on swept floor until edge");
            moved = feet.relative(d, .4);
            var target = row.walkingTarget(grid, moved, height);
            check(!row.bridging() && ZERO.relative(d).equals(target), "predict departure from earlier floor cell");
            row.walk(grid, moved, TURN, target);
            check(row.bridging() && row.last.equals(target), "walked edge step");
            Vec3 paused = moved.relative(d, 1);
            row.trackInput(paused, false, true);
            check(row.walkingTarget(grid, paused, height) == null, "no delayed sneak placement");
            check(row.walkingTarget(grid, paused.relative(d, .2), height) != null, "resume with new movement");
            // The final sweep click was off to one side. A sudden step must
            // attach to the real lip, including on a server requiring support.
            var lip = new Grid();
            lip.filled.add(ZERO);
            lip.holes.add(ZERO.relative(d));
            Vec3 near = feet.relative(d, .46);
            var exit = new RowPath(ZERO.relative(d.getClockWise(), 2), near, TURN);
            exit.startSurface(Direction.UP);
            Vec3 over = near.relative(d, .12);
            var cell = exit.walkingTarget(lip, over, height);
            check(ZERO.relative(d).equals(cell), "cross lip on first stride");
            exit.walk(lip, over, TURN, cell);
            check(lip.steps == 1 && lip.usedFace == d, "use the crossed face " + d);

            var backed = new RowPath(ZERO, near, DOWN);
            backed.startSurface(Direction.UP);
            var base = new Grid();
            base.filled.add(ZERO);
            check(backed.walkingTarget(base, over, height) == null && !backed.bridging(),
                    "stepping onto a backed floor stays a sweep");
            var pillar = new RowPath(ZERO, feet, DOWN);
            var landing = new Grid();
            landing.surface = d;
            Vec3 jump = moved.add(0, .6, 0);
            pillar.walkingTarget(landing, jump, height);
            check(!pillar.startEdge(landing, jump, TURN, ZERO.above(), Direction.UP), "no vertical fallback");
            check(!pillar.startEdge(landing, jump, TURN, target.relative(d), d), "no distant edge");
            check(!pillar.startEdge(landing, jump, TURN, target.above(2), d), "no edge overhead");
            check(!pillar.startEdge(landing, jump, TURN, target.below(2), d), "no edge far below");
            check(landing.steps == 0 && !pillar.bridging(), "rejected edge keeps sweep active");
            landing.blocked = true;
            check(!pillar.startEdge(landing, jump, TURN, target, d) && !pillar.bridging(), "blocked edge");
            landing.blocked = false;
            check(pillar.startEdge(landing, jump, TURN, target, d) && pillar.bridging(), "jump at pillar edge");
        }
    }

    private static void diagonalExits() {
        BlockPos source = new BlockPos(-4, 0, -3);
        for (Direction x : new Direction[]{Direction.EAST, Direction.WEST})
        for (Direction z : new Direction[]{Direction.SOUTH, Direction.NORTH})
        for (double height : new double[]{.5, 1})
        for (String mode : new String[]{"open", "x filled", "z filled", "blocked", "out of range", "backed"}) {
            Vec3 centre = new Vec3(-3.5, height, -2.5);
            Vec3 prior = centre.relative(x, .44).relative(z, .44);
            Vec3 now = centre.relative(x, .55).relative(z, .55);
            BlockPos goal = source.relative(x).relative(z);
            var grid = new Grid();
            grid.requireFace = true;
            grid.player = source;
            grid.filled.add(source);
            if (!mode.equals("backed")) grid.holes.add(goal);
            if (mode.equals("x filled")) grid.filled.add(source.relative(x));
            if (mode.equals("z filled")) grid.filled.add(source.relative(z));
            if (mode.equals("blocked")) grid.blocked = true;
            if (mode.equals("out of range")) grid.range = 1;
            var path = new RowPath(source.relative(x.getOpposite()), prior, DOWN);
            path.startSurface(Direction.UP);
            BlockPos target = path.walkingTarget(grid, now, height);
            if (target != null) path.walk(grid, now, DOWN, target);
            if (grid.blocked || grid.range == 1 || mode.equals("backed")) {
                check(grid.steps == 0 && !path.bridging(), "invalid diagonal " + mode);
            } else {
                check(grid.steps == (mode.equals("open") ? 2 : 1) && grid.filled.size() == 3,
                        "one shared bend " + mode);
                check(path.bridging() && goal.equals(path.last) && grid.filled.contains(goal), "diagonal support");
                check(grid.usedFace == (mode.equals("z filled") ? x : z), "attachment face " + mode);
            }
        }
    }

    private static void slabReply() {
        for (int delay : new int[]{0, 1, 4})
        for (String interruption : new String[]{"none", "pause", "landing changed", "flight", "too far"}) {
            var grid = new Grid();
            grid.requireFace = true;
            grid.filled.add(ZERO);
            grid.limit = 1;
            grid.doubleLanding = ZERO;
            BlockPos goal = ZERO.south().east();
            grid.holes.add(goal);
            var path = new RowPath(ZERO, new Vec3(.5, 1, .5), DOWN);
            path.startSurface(Direction.UP);
            Vec3 lip = new Vec3(.76, 1, .76);
            check(goal.equals(path.walkingTarget(grid, lip, 1)), "diagonal from double");
            path.walk(grid, lip, DOWN, goal);
            check(grid.steps == 1 && path.last.equals(ZERO.east()), "single slot spent on bend");
            for (int i = 0; i < delay; i++)
                check(path.walkingTarget(grid, lip, .5, true) == null, "wait on double");
            Vec3 over = new Vec3(1.05, 1, 1.05);
            if (!interruption.equals("none")) {
                path.interruptWalk(lip);
                check(path.walkingTarget(grid, lip, .5) == null, "no queued turn on release");
                if (interruption.equals("landing changed")) grid.doubleLanding = null;
                if (interruption.equals("flight")) path.trackInput(lip, true, false);
                if (interruption.equals("too far")) over = new Vec3(1.45, 1, 1.45);
                if (!interruption.equals("pause")) {
                    check(path.walkingTarget(grid, over, .5) == null, "discard old height " + interruption);
                    check(grid.steps == 1 && !path.bridging(), "no stale bend");
                    continue;
                }
            }
            check(goal.equals(path.walkingTarget(grid, over, .5, true)), "track foot at original height");
            grid.limit = 2;
            check(goal.equals(path.walkingTarget(grid, over, .5)), "resume at double height");
            path.walk(grid, over, DOWN, goal);
            check(grid.steps == 2 && path.last.equals(goal) && path.bridging(), "one lower slab after reply");
        }
    }

    private static void transitions() {
        for (Direction d : Direction.Plane.HORIZONTAL) {
            var origin = new Vec3(.5, 1, .5);
            BlockPos edge = ZERO.relative(d);
            Vec3 feet = origin.relative(d, 1);
            var grid = new Grid();
            grid.range = 5;
            grid.holes.add(edge.relative(d));
            grid.holes.add(edge.relative(d, 2));
            var path = new RowPath(ZERO, origin, DOWN);
            check(path.trySweep(grid, feet, TURN, edge, d, true, false)
                    && grid.usedFace == Direction.UP, "grass side uses floor");
            check(!path.trySweep(grid, feet, DOWN, ZERO.relative(d, 6), Direction.UP, false, true), "range limit");
            for (int i = 1; i <= 3; i++) {
                Vec3 now = feet.relative(d, i);
                boolean took = path.trySweep(grid, now, DOWN, edge.relative(d, 3), Direction.UP, false, true);
                check(took == (i == 3), "do not jump a flight gap");
                if (!took) path.flight(grid, now, DOWN, true);
                check(path.last.equals(edge.relative(d, i)), "continuous flight at edge");
            }
            check(grid.filled.size() == 4, "every cell filled");
            var floor = new RowPath(ZERO, origin, DOWN);
            grid = new Grid();
            grid.holes.add(edge.relative(d));
            floor.trySweep(grid, feet, TURN, edge, Direction.UP, false, false);
            var moved = feet.relative(d, .21);
            check(floor.walkingTarget(grid, moved, 1) == null && !floor.bridging(), "no early floor extension");
            moved = feet.relative(d, .42);
            var ahead = floor.walkingTarget(grid, moved, 1);
            check(!floor.bridging() && edge.relative(d).equals(ahead), "predict floor to walked bridge");
            floor.walk(grid, moved, TURN, ahead);
            check(floor.bridging() && grid.filled.contains(ahead), "placed before leaving edge");
            var wall = new RowPath(ZERO, origin, DOWN);
            wall.advance(edge, feet, TURN, false);
            check(wall.walkingTarget(grid, moved, 1) == null && !wall.bridging(), "no wall extension");
        }
    }

    private static void pillar() {
        var path = new RowPath(ZERO, Vec3.ZERO, DOWN);
        check(path.pillar(new Vec3(.5, 1.01, .5), DOWN, false, SlabType.BOTTOM).equals(ZERO), "finish bottom");
        check(path.pillar(new Vec3(.5, 1.51, .5), DOWN, false, SlabType.TOP).equals(ZERO.above()), "top to lower");
        for (int y = 0; y < 10; y++) {
            Vec3 feet = new Vec3(0.5, y + 2.01, 0.5);
            check(path.pillar(feet.add(0, -0.02, 0), DOWN, false, null) == null, "wait for feet");
            check(path.pillar(feet, TURN, false, null) == null, "look down first");
            check(path.pillar(feet.add(1, 0, 0), DOWN, false, null) == null, "no side growth");
            check(path.pillar(feet, DOWN, true, null) == null, "flight is separate");
            check(path.pillar(feet, DOWN, false, null) != null, "jump under player");
            path.advance(path.last.above(), feet, DOWN, false);
            check(path.pillar(feet, DOWN, false, null) == null, "only one per jump");
        }
        check(path.movement(new Vec3(0.5, 12.5, 0.5), true, false) == Direction.UP, "fly up");
        check(path.movement(new Vec3(0.5, 9.5, 0.5), true, false) == Direction.DOWN, "fly down");
        check(path.movement(new Vec3(0.5, 12.5, 0.5), true, true) == null, "slab flight stays level");
    }

    private static void clicks() {
        for (Direction dir : Direction.values()) {
            BlockPos dest = ZERO.relative(dir);
            for (Direction original : Direction.values()) {
                var log = new RepeatTarget(original, null, original.getAxis(), null).hit(dest, dir);
                check(log.getDirection() == original, "preserve log orientation");
                check(log.getBlockPos().equals(dest), "do not click the previous block");
            }
            for (SlabType half : new SlabType[]{SlabType.TOP, SlabType.BOTTOM}) {
                var slab = new RepeatTarget(Direction.UP, half, null, null).hit(dest, dir);
                check(slab.getBlockPos().equals(dest), "slab clicks empty cell");
                check(slab.getLocation().y - dest.getY() == (half == SlabType.TOP ? 0.75 : 0.25), "slab height");
                check(slab.getDirection().getAxis().isHorizontal()
                        || slab.getDirection() == (half == SlabType.TOP ? Direction.DOWN : Direction.UP), "slab face");
            }
        }
        for (SlabType half : new SlabType[]{null, SlabType.DOUBLE, SlabType.BOTTOM, SlabType.TOP}) {
            var bounds = SlabPreview.shape(half).bounds();
            check(bounds.minY == (half == SlabType.TOP ? 0.5 : 0), "outline base");
            check(bounds.maxY == (half == SlabType.BOTTOM ? 0.5 : 1), "fill top");
        }
    }

    private static void camera(Direction d) {
        Vec3 eye = new Vec3(0, 66, 0);
        for (double shoulder : new double[]{-0.74, 0.74}) {
            for (double distance : new double[]{0.2, 3.0}) {
                Vec3 origin = eye.relative(d, -distance).relative(d.getClockWise(), shoulder).add(0, 0.55, 0);
                Vec3 aim = eye.relative(d, 1.35).add(0, -1.62, 0);
                var ray = PlacementRay.cameraRay(eye, origin, aim.subtract(origin).normalize(), 5, 0);
                check(ray != null && ray.facing() == d, "shoulder direction");
                check(ray.start().subtract(aim).cross(ray.delta()).length() < 1e-6, "parallax");
                check(Math.abs(ray.start().add(ray.delta()).distanceTo(eye) - 5) < 1e-6, "eye reach");
            }
        }
        check(PlacementRay.cameraRay(Vec3.ZERO, new Vec3(8, 0, 0), TURN, 5, 0) == null, "detached camera");
    }

    public static void main(String[] args) {
        var eye = new Vec3(-3.5, 1.18, 0.5);
        var previous = new net.minecraft.world.phys.AABB(-1, 0, 0, 0, 1, 1);
        var wall = new net.minecraft.world.phys.AABB(-1, -2, -2, 0, 4, 3);
        check(previous.clip(eye, Vec3.atCenterOf(ZERO)).isPresent(), "shallow centre ray blocked");
        check(RowPath.visible(eye, ZERO, end -> previous.clip(eye, end).isEmpty()), "exposed upper edge");
        check(!RowPath.visible(eye, ZERO, end -> wall.clip(eye, end).isEmpty()), "opaque barrier");
        var queue = new Predictions();
        for (int n = 1; n <= 3; n++) queue.add(n, ZERO.east(n), null);
        check(!queue.ready(false) && !queue.ready(true), "limit unconfirmed start");
        queue.acknowledge(1, entry -> true);
        check(queue.ready(false) && !queue.contains(ZERO.east()), "retire first");
        queue.add(4, ZERO.east(4), null);
        check(!queue.ready(false) && queue.ready(true), "flight only after acknowledgement");
        for (int n = 5; n <= 7; n++) queue.add(n, ZERO.east(n), null);
        check(!queue.ready(true), "bounded flight");
        queue.acknowledge(3, entry -> entry.sequence() != 2);
        check(queue.refused() && !queue.ready(false) && !queue.ready(true), "middle rollback");
        latency();
        check(ContinuousPlacement.class.getDeclaredMethods().length > 0 && PlacementFeature.class.getDeclaredMethods().length > 0,
                "load both controller signatures");
        for (Direction d : Direction.Plane.HORIZONTAL) {
            camera(d);
            bridgeCorners(d);
            walk(d);
            for (double drift : new double[]{0, 0.25, 1.35}) {
                fly(d, drift, true);
                fly(d, drift, false);
            }
        }
        sweep();
        obstacles();
        plane();
        lockedSweeps();
        edges();
        diagonalExits();
        slabReply();
        transitions();
        pillar();
        clicks();
        System.out.println("PASS " + checks + " movement, click, camera and preview assertions");
    }
}
