package dev.phonemod.mixin;

import dev.phonemod.Call;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Captures the world before the hand, phone and HUD are drawn on top of it. */
@Mixin(GameRenderer.class)
public class GameRendererMixin {
    @Inject(method = "renderItemInHand", at = @At("HEAD"))
    private void phonemod$capture(CallbackInfo ci) {
        Call.capture();
    }
}
