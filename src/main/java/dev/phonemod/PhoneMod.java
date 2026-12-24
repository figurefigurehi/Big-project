package dev.phonemod;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.arguments.StringArgumentType;
import java.util.function.Consumer;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

public class PhoneMod implements ClientModInitializer {
    public static final Identifier PHONE_MODEL = Identifier.fromNamespaceAndPath("phonemod", "phone");
    private boolean useHeld;
    private int ticks;

    private static KeyMapping key(String name, int code) {
        return KeyBindingHelper.registerKeyBinding(new KeyMapping(
                "key.phonemod." + name, InputConstants.Type.KEYSYM, code, KeyMapping.Category.MISC));
    }

    private static void onPress(KeyMapping key, boolean active, Runnable action) {
        while (key.consumeClick()) {
            if (active) action.run();
        }
    }

    private static void command(String name, Consumer<String> action) {
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, access) -> dispatcher.register(
                ClientCommandManager.literal("phone").then(ClientCommandManager.literal(name)
                        .then(ClientCommandManager.argument("text", StringArgumentType.greedyString())
                                .executes(ctx -> {
                                    action.accept(StringArgumentType.getString(ctx, "text").trim());
                                    return 1;
                                })))));
    }

    @Override
    public void onInitializeClient() {
        Config.load();
        KeyMapping up = key("up", GLFW.GLFW_KEY_UP);
        KeyMapping down = key("down", GLFW.GLFW_KEY_DOWN);
        KeyMapping select = key("select", GLFW.GLFW_KEY_RIGHT);
        KeyMapping back = key("back", GLFW.GLFW_KEY_LEFT);

        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (ticks++ % 40 == 0) Net.ensureConnected();
            if (mc.player == null) return;
            if (!mc.options.keyUse.isDown()) useHeld = false;
            boolean holding = Config.isPhone(mc.player.getMainHandItem())
                    || Config.isPhone(mc.player.getOffhandItem());
            boolean active = mc.screen == null && (holding || Call.selfie());
            onPress(up, active, () -> PhoneUI.move(-1));
            onPress(down, active, () -> PhoneUI.move(1));
            onPress(select, active, PhoneUI::select);
            onPress(back, active, PhoneUI::back);
            if (PhoneUI.pendingChat != null && mc.screen == null) {
                mc.setScreen(new ChatScreen(PhoneUI.pendingChat, false));
                PhoneUI.pendingChat = null;
            }
        });

        ClientPlayNetworking.registerGlobalReceiver(PhonePayload.TYPE,
                (payload, context) -> Net.handle(payload.json()));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(Net::drop));

        UseItemCallback.EVENT.register((player, world, hand) -> {
            if (world.isClientSide() && Config.isPhone(player.getItemInHand(hand))) {
                if (!useHeld) PhoneUI.select();
                useHeld = true;
                return InteractionResult.FAIL;
            }
            return InteractionResult.PASS;
        });

        command("name", name -> {
            if (!name.matches("[A-Za-z0-9_]{3,16}")) {
                notify("Use 3-16 letters, numbers or _");
            } else if (!Config.INSTANCE.username.isEmpty()) {
                notify("You are already " + Config.INSTANCE.username);
            } else {
                Config.INSTANCE.username = name;
                Config.save();
                Net.ensureConnected();
            }
        });
        command("add", name -> Net.action("friend_request", name));
        command("say", message -> {
            if (PhoneUI.friend.isEmpty()) notify("Open a chat on your phone first.");
            else Net.sendMessage(PhoneUI.friend, "text", message);
        });

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, access) -> dispatcher.register(
                ClientCommandManager.literal("phone")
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
                        }))
                        .then(ClientCommandManager.literal("remove").executes(ctx -> {
                            if (!PhoneUI.friend.isEmpty()) Net.action("friend_remove", PhoneUI.friend);
                            PhoneUI.back();
                            return 1;
                        }))));
    }

    public static void notify(String text) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) mc.player.displayClientMessage(Component.literal("[Phone] " + text), false);
    }
}
