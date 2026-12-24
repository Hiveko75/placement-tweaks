package io.github.hiveko.placementtweaks.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import io.github.hiveko.placementtweaks.client.feature.ContinuousPlacement;
import io.github.hiveko.placementtweaks.client.feature.FastPlacement;
import net.minecraft.client.Minecraft;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Sample after Leawind's default-priority pick RETURN callback.
@Mixin(value = Minecraft.class, priority = 1100)
abstract class HeldUseMixin {
    // Called after both frame and tick picks. Never issue an interaction from this callback.
    @Inject(method = "pick(F)V", at = @At("RETURN"))
    private void placementtweaks$sample(float partialTick, CallbackInfo ci) {
        ContinuousPlacement.sample((Minecraft) (Object) this);
        FastPlacement.sample((Minecraft) (Object) this);
    }

    // Only the call for a new press, not the one for a held button.
    @Inject(method = "handleKeybinds", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/Minecraft;startUseItem()V", ordinal = 0))
    private void placementtweaks$press(CallbackInfo ci) {
        FastPlacement.press();
    }

    // Behind the start of the method, where Axiom's builder tools take the click for themselves.
    @Inject(method = "startUseItem", at = @At(value = "FIELD", opcode = Opcodes.PUTFIELD,
            target = "Lnet/minecraft/client/Minecraft;rightClickDelay:I"))
    private void placementtweaks$clicked(CallbackInfo ci) {
        FastPlacement.clicked((Minecraft) (Object) this);
    }

    // Arm both discrete clicks and vanilla retries after an obstructed first jump.
    @Inject(method = "handleKeybinds", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/Minecraft;startUseItem()V"), require = 2)
    private void placementtweaks$newClick(CallbackInfo ci) {
        ContinuousPlacement.beginClick();
    }

    // Only the held-use branch reads this field. Do not change the actual cooldown.
    @ModifyExpressionValue(method = "handleKeybinds", at = @At(value = "FIELD",
            target = "Lnet/minecraft/client/Minecraft;rightClickDelay:I"))
    private int placementtweaks$repeat(int delay) {
        Minecraft mc = (Minecraft) (Object) this;
        return ContinuousPlacement.repeat(mc) || FastPlacement.repeat(mc) ? 1 : delay;
    }
}
