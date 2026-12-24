package com.spanser.reacharound.client.mixin;

import com.spanser.reacharound.client.feature.ContinuousPlacement;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(BlockItem.class)
abstract class PlacedBlockMixin {
    @Inject(method = "place", at = @At("RETURN"))
    private void reacharound$placed(BlockPlaceContext context, CallbackInfoReturnable<InteractionResult> ci) {
        if (context.getLevel().isClientSide() && ci.getReturnValue().consumesAction()) {
            ContinuousPlacement.placed(context, (BlockItem) (Object) this);
        }
    }
}
