package dev.phonemod;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

public class PhoneMod implements ClientModInitializer {
    public static final Identifier PHONE_MODEL = Identifier.fromNamespaceAndPath("phonemod", "phone");
    private boolean prompted;
    private static boolean openRequested;
    private int ticks;

    @Override
    public void onInitializeClient() {
        Config.load();
        KeyMapping key = KeyBindingHelper.registerKeyBinding(new KeyMapping(
                "key.phonemod.open", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_P, KeyMapping.Category.MISC));

        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (ticks++ % 40 == 0) Net.ensureConnected();
            boolean pressed = false;
            while (key.consumeClick()) pressed = true;
            if (mc.player == null) return;
            boolean firstEquip = !prompted && Config.INSTANCE.username.isEmpty()
                    && (Config.isPhone(mc.player.getMainHandItem()) || Config.isPhone(mc.player.getOffhandItem()));
            if ((pressed || firstEquip || openRequested) && mc.screen == null) {
                prompted = true;
                openRequested = false;
                mc.setScreen(new PhoneScreen());
            }
        });

        ClientPlayNetworking.registerGlobalReceiver(PhonePayload.TYPE,
                (payload, context) -> Net.handle(payload.json()));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(Net::drop));

        UseItemCallback.EVENT.register((player, world, hand) -> {
            if (world.isClientSide() && Config.isPhone(player.getItemInHand(hand))) {
                openRequested = true;
                return InteractionResult.FAIL;
            }
            return InteractionResult.PASS;
        });

        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("phonemod", "call"),
                (graphics, delta) -> Call.hud(graphics));

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, access) -> dispatcher.register(
                ClientCommandManager.literal("phone")
                        .executes(ctx -> {
                            openRequested = true;
                            return 1;
                        })
                        .then(ClientCommandManager.literal("item").executes(ctx -> {
                            ItemStack held = ctx.getSource().getPlayer().getMainHandItem();
                            if (held.isEmpty()) {
                                ctx.getSource().sendError(Component.literal("Hold an item first."));
                                return 0;
                            }
                            Config.INSTANCE.phoneItem = BuiltInRegistries.ITEM.getKey(held.getItem()).toString();
                            Config.save();
                            ctx.getSource().sendFeedback(Component.literal("Phone item: " + Config.INSTANCE.phoneItem));
                            return 1;
                        }))));
    }

    public static void notify(String text) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) mc.player.displayClientMessage(Component.literal("[Phone] " + text), false);
    }

    public static void refresh() {
        if (Minecraft.getInstance().screen instanceof PhoneScreen screen) screen.refresh();
    }
}
