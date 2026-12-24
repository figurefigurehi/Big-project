package dev.phonemod.mixin;

import dev.phonemod.Config;
import dev.phonemod.PhoneMod;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Swaps the model of the chosen item for the phone model (only on your screen). */
@Mixin(ItemModelResolver.class)
public class ItemModelResolverMixin {
    @ModifyVariable(method = "appendItemLayers", at = @At("STORE"), ordinal = 0)
    private Identifier phonemod$swap(Identifier model, ItemStackRenderState state, ItemStack stack) {
        return Config.isPhone(stack) ? PhoneMod.PHONE_MODEL : model;
    }
}
