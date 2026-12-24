package io.github.hiveko.placementtweaks.client.feature;

import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** The filled box and outline both use the same local bounds. */
public final class SlabPreview {
    private static final VoxelShape BOTTOM = Shapes.box(0, 0, 0, 1, 0.5, 1);
    private static final VoxelShape TOP = Shapes.box(0, 0.5, 0, 1, 1, 1);

    private SlabPreview() {}

    public static VoxelShape shape(SlabType half) {
        return half == SlabType.BOTTOM ? BOTTOM : half == SlabType.TOP ? TOP : Shapes.block();
    }
}
