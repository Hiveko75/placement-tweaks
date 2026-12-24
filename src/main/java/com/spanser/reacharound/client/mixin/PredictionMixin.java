package com.spanser.reacharound.client.mixin;

import com.spanser.reacharound.client.feature.ContinuousPlacement;
import com.spanser.reacharound.client.feature.PredictionSource;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.prediction.BlockStatePredictionHandler;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientLevel.class)
abstract class PredictionMixin implements PredictionSource {
    @Shadow @Final private BlockStatePredictionHandler blockStatePredictionHandler;

    @Override public int reacharound$currentSequence() {
        return blockStatePredictionHandler.currentSequence();
    }

    @Inject(method = "handleBlockChangedAck(I)V", at = @At("TAIL"))
    private void reacharound$corrected(int sequence, CallbackInfo ci) {
        ContinuousPlacement.acknowledge((ClientLevel) (Object) this, sequence);
    }
}
