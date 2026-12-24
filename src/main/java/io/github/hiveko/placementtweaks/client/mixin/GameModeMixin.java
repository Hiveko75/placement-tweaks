package io.github.hiveko.placementtweaks.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.sugar.Local;
import io.github.hiveko.placementtweaks.PlacementTweaks;
import io.github.hiveko.placementtweaks.client.feature.InteractionGuard;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

// Applied late, so that the guard is around Convenience Tweaks' double doors, whichever mod loads first: the click on the
// second door then comes from inside the first and is let through.
@Mixin(value = MultiPlayerGameMode.class, priority = 1100)
abstract class GameModeMixin {
    // Around the whole method, for mods that do not go through startUseItem.
    @WrapMethod(method = "useItemOn")
    private InteractionResult placementtweaks$click(LocalPlayer player, InteractionHand hand, BlockHitResult hit,
            Operation<InteractionResult> original) {
        if (!InteractionGuard.enterClick(hit.getBlockPos())) return InteractionResult.FAIL;
        try {
            return original.call(player, hand, hit);
        } finally {
            InteractionGuard.leaveClick();
        }
    }

    // Doors, trapdoors, buttons, crafting tables. Filling a composter uses useItemOn and may repeat.
    @ModifyExpressionValue(method = "performUseItemOn", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/state/BlockState;useWithoutItem(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/phys/BlockHitResult;)Lnet/minecraft/world/InteractionResult;"))
    private InteractionResult placementtweaks$used(InteractionResult result, @Local(argsOnly = true) BlockHitResult hit) {
        if (result.consumesAction()) InteractionGuard.interacted(hit.getBlockPos());
        return result;
    }

    // Fast breaking. The pause after the first block, set in startDestroyBlock, stays: without it one click in
    // Creative would take several blocks.
    @ModifyExpressionValue(method = "continueDestroyBlock", at = @At(value = "CONSTANT", args = "intValue=5"))
    private int placementtweaks$pause(int ticks) {
        var config = PlacementTweaks.getInstance().config;
        return config.enabled && config.fastBreaking ? 0 : ticks;
    }
}
