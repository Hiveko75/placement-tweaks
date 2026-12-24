package io.github.hiveko.placementtweaks.client.mixin;

import io.github.hiveko.placementtweaks.client.feature.InteractionGuard;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Before Axiom (1001): its Fast Place and Angel Placement run at the start of startUseItem too.
@Mixin(value = Minecraft.class, priority = 900)
abstract class GuardMixin {
    // At the start: Accurate Block Placement uses up the click at the end of pick.
    @Inject(method = "pick(F)V", at = @At("HEAD"))
    private void placementtweaks$beforePick(float partialTick, CallbackInfo ci) {
        var use = ((Minecraft) (Object) this).options.keyUse;
        InteractionGuard.beforePick(use.isDown(), ((KeyMappingAccessor) use).placementtweaks$clickCount());
    }

    // Covers the game's own repeat and other mods that call the same method.
    @Inject(method = "startUseItem", at = @At("HEAD"), cancellable = true)
    private void placementtweaks$guardUse(CallbackInfo ci) {
        if (InteractionGuard.blocks((Minecraft) (Object) this)) ci.cancel();
    }
}
