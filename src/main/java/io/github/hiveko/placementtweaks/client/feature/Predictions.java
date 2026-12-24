package io.github.hiveko.placementtweaks.client.feature;

import java.util.ArrayDeque;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

/** One gesture. Inspect the corrected world after vanilla retires a sequence. */
final class Predictions {
    record Entry(int sequence, BlockPos pos, BlockState state) {}
    private final ArrayDeque<Entry> pending = new ArrayDeque<>();
    private boolean refused;

    private boolean confirmed;

    // Keep the first requests conservative. Permit a longer flight pipeline only
    // after a corrected state was checked. Walking never uses the larger window.
    boolean ready(boolean flying) {
        return !refused && pending.size() < (flying && confirmed ? 6 : 3);
    }
    boolean refused() { return refused; }
    boolean contains(BlockPos pos) {
        for (Entry entry : pending) if (entry.pos.equals(pos)) return true;
        return false;
    }

    void add(int sequence, BlockPos pos, BlockState expected) {
        pending.addLast(new Entry(sequence, pos.immutable(), expected));
    }

    void acknowledge(int sequence, Predicate<Entry> matches) {
        while (!pending.isEmpty() && sequence - pending.getFirst().sequence >= 0) {
            if (!matches.test(pending.removeFirst())) refused = true;
            else confirmed = true;
        }
    }
}
