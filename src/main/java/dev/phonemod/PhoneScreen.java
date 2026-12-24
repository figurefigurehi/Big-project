package dev.phonemod;

import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

public class PhoneScreen extends Screen {
    private enum View { HOME, CHAT, SETTINGS, PICTURE }

    private static final int W = 180, H = 232;
    private static View view = View.HOME;
    private static String friend = "";
    private static Msg shown;
    private String draft = "", nameDraft = Config.INSTANCE.username, itemDraft = Config.INSTANCE.phoneItem;
    private EditBox input;
    private int left, top, scroll, page;

    public PhoneScreen() {
        super(Component.literal("Phone"));
    }

    public void refresh() {
        boolean focused = input != null && input.isFocused();
        rebuildWidgets();
        if (focused && input != null) setFocused(input);
    }

    private void go(View next) {
        view = next;
        draft = "";
        scroll = 0;
        rebuildWidgets();
    }

    private Button button(String label, int x, int y, int w, Runnable action) {
        return addRenderableWidget(Button.builder(Component.literal(label), b -> action.run())
                .bounds(left + x, top + y, w, 16).build());
    }

    private EditBox box(int x, int y, int w, int max, String value, java.util.function.Consumer<String> onChange) {
        EditBox e = new EditBox(font, left + x, top + y, w, 16, Component.literal(""));
        e.setMaxLength(max);
        e.setValue(value);
        e.setResponder(onChange);
        return addRenderableWidget(e);
    }

    private boolean setup() {
        return Config.INSTANCE.username.isEmpty();
    }

    @Override
    protected void init() {
        left = (width - W) / 2;
        top = Math.max(0, (height - H) / 2);
        input = null;
        if (setup()) {
            input = box(10, 96, 160, 16, nameDraft, s -> nameDraft = s);
            button("Create account", 10, 120, 160, this::register);
        } else if (Call.state != Call.State.NONE) {
            initCall();
        } else {
            switch (view) {
                case HOME -> initHome();
                case CHAT -> initChat();
                case SETTINGS -> initSettings();
                case PICTURE -> button("Back", 10, 208, 160, () -> go(View.CHAT));
            }
        }
    }

    private void register() {
        if (!nameDraft.matches("[A-Za-z0-9_]{3,16}")) {
            Net.status = "Use 3-16 letters, numbers or _";
            return;
        }
        Config.INSTANCE.username = nameDraft;
        Config.save();
        view = View.HOME;
        Net.ensureConnected();
        rebuildWidgets();
    }

    private void initHome() {
        input = box(10, 34, 118, 16, draft, s -> draft = s);
        button("Add", 132, 34, 38, () -> {
            if (draft.isBlank()) return;
            Net.action("friend_request", draft.trim());
            draft = "";
            rebuildWidgets();
        });
        int rows = Net.REQUESTS.size() + Net.FRIENDS.size();
        int perPage = 7;
        if (page * perPage >= rows) page = 0;
        int i = 0, y = 56;
        for (String name : Net.REQUESTS) {
            if (i++ / perPage != page) continue;
            button("Accept " + name, 10, y, 130, () -> Net.action("friend_accept", name));
            button("X", 144, y, 26, () -> Net.action("friend_decline", name));
            y += 20;
        }
        for (var entry : Net.FRIENDS.entrySet()) {
            if (i++ / perPage != page) continue;
            String name = entry.getKey();
            button((entry.getValue() ? "§a● §r" : "§7○ §r") + name, 10, y, 160, () -> {
                friend = name;
                go(View.CHAT);
            });
            y += 20;
        }
        button("Settings", 10, 208, 100, () -> go(View.SETTINGS));
        if (rows > perPage) button("More", 114, 208, 56, () -> {
            page++;
            rebuildWidgets();
        });
    }

    private void initSettings() {
        box(10, 48, 160, 100, itemDraft, s -> itemDraft = s);
        button("Save item", 10, 68, 78, () -> {
            Identifier id = Identifier.tryParse(itemDraft.trim());
            if (id != null && BuiltInRegistries.ITEM.containsKey(id)) {
                Config.INSTANCE.phoneItem = id.toString();
                Config.save();
                Net.status = "Phone item saved";
            } else {
                Net.status = "Unknown item id";
            }
        });
        button("Use offhand", 92, 68, 78, () -> {
            if (minecraft.player == null) return;
            ItemStack held = minecraft.player.getOffhandItem();
            if (held.isEmpty()) return;
            itemDraft = Config.INSTANCE.phoneItem = BuiltInRegistries.ITEM.getKey(held.getItem()).toString();
            Config.save();
            rebuildWidgets();
        });
        button("Back", 10, 208, 160, () -> go(View.HOME));
    }

    private int height(Msg m) {
        if (m.kind.equals("image")) return 58;
        return font.split(Component.literal(m.data), 156).size() * 10 + 4;
    }

    private void initChat() {
        button("<", 8, 18, 16, () -> go(View.HOME));
        button("Call", 108, 18, 34, () -> {
            Call.start(friend);
            rebuildWidgets();
        });
        button("Del", 144, 18, 28, () -> {
            Net.action("friend_remove", friend);
            go(View.HOME);
        });
        List<Msg> list = Net.chat(friend);
        int y = 188;
        for (int i = list.size() - 1 - scroll; i >= 0; i--) {
            Msg m = list.get(i);
            y -= height(m);
            if (y < 36) break;
            if (m.kind.equals("image")) button("View", m.mine ? 50 : 96, y + 20, 34, () -> {
                shown = m;
                go(View.PICTURE);
            });
        }
        button("▲", 8, 190, 20, () -> {
            scroll = Math.min(scroll + 1, Math.max(0, list.size() - 1));
            rebuildWidgets();
        });
        button("▼", 30, 190, 20, () -> {
            scroll = Math.max(0, scroll - 1);
            rebuildWidgets();
        });
        button("Snap", 60, 190, 44, () -> {
            Call.snap(friend);
            onClose();
        });
        button("F2 pic", 110, 190, 62, () -> {
            String data = Media.latestScreenshot();
            if (data != null) Net.sendMessage(friend, "image", data);
            else PhoneMod.notify("No screenshot found. Press F2 first.");
        });
        input = box(8, 210, 126, 256, draft, s -> draft = s);
        button("Send", 136, 210, 36, this::sendText);
    }

    private void sendText() {
        if (draft.isBlank()) return;
        Net.sendMessage(friend, "text", draft);
        draft = "";
        refresh();
    }

    private void initCall() {
        if (Call.state == Call.State.INCOMING) {
            button("§aAccept", 10, 170, 78, () -> {
                Call.accept();
                rebuildWidgets();
            });
        }
        if (Call.state == Call.State.ACTIVE) {
            button("Selfie cam", 10, 148, 160, () -> {
                Call.toggleSelfie();
                onClose();
            });
            button("Play while calling", 10, 170, 160, this::onClose);
        }
        boolean incoming = Call.state == Call.State.INCOMING;
        button("§cHang up", incoming ? 92 : 10, incoming ? 170 : 196, incoming ? 78 : 160, () -> {
            Call.end();
            rebuildWidgets();
        });
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        boolean enter = event.key() == GLFW.GLFW_KEY_ENTER || event.key() == GLFW.GLFW_KEY_KP_ENTER;
        if (enter && view == View.CHAT && input != null && input.isFocused()) {
            sendText();
            return true;
        }
        return super.keyPressed(event);
    }

    private void text(GuiGraphics g, String s, int x, int y, int color) {
        g.drawString(font, s, left + x, top + y, color);
    }

    private void picture(GuiGraphics g, Media.Picture p, int x, int y, int maxW, int maxH) {
        if (p == null) return;
        float scale = Math.min((float) maxW / p.width(), (float) maxH / p.height());
        int w = (int) (p.width() * scale), h = (int) (p.height() * scale);
        g.blit(RenderPipelines.GUI_TEXTURED, p.id(), left + x, top + y, 0f, 0f, w, h,
                p.width(), p.height(), p.width(), p.height());
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        g.fill(left - 4, top, left + W + 4, top + H, 0xFF08080A);
        g.fill(left, top + 4, left + W, top + H - 2, 0xFF1D1F2B);
        g.fill(left + 60, top + 4, left + 120, top + 10, 0xFF08080A);
        if (setup()) {
            text(g, "Welcome to your phone", 10, 24, 0xFFFFFFFF);
            text(g, "Pick a username", 10, 84, 0xFFAAAAAA);
            text(g, Net.status, 10, 144, 0xFFFFCC55);
        } else if (Call.state != Call.State.NONE) {
            String label = Call.state == Call.State.INCOMING ? "Incoming call"
                    : Call.state == Call.State.OUTGOING ? "Calling..." : "In call";
            text(g, label + ": " + Call.peer, 10, 20, 0xFFFFFFFF);
            picture(g, Call.video, 10, 36, 160, 100);
        } else if (view == View.HOME) {
            text(g, Net.status, 10, 16, 0xFF88FF99);
        } else if (view == View.SETTINGS) {
            text(g, "Phone item id", 10, 36, 0xFFAAAAAA);
            text(g, Net.status, 10, 154, 0xFFFFCC55);
        } else if (view == View.PICTURE) {
            picture(g, shown == null ? null : shown.picture(), 6, 30, 168, 170);
        } else {
            text(g, friend.length() > 12 ? friend.substring(0, 12) : friend.toUpperCase(Locale.ROOT), 28, 22, 0xFFFFFFFF);
            List<Msg> list = Net.chat(friend);
            int y = 188;
            for (int i = list.size() - 1 - scroll; i >= 0; i--) {
                Msg m = list.get(i);
                y -= height(m);
                if (y < 36) break;
                if (m.kind.equals("image")) {
                    picture(g, m.picture(), m.mine ? 88 : 10, y, 82, 54);
                } else if (m.kind.equals("text")) {
                    int line = y;
                    for (FormattedCharSequence part : font.split(Component.literal(m.data), 156)) {
                        g.drawString(font, part, left + 12, top + line, m.mine ? 0xFF7FC4FF : 0xFFFFFFFF);
                        line += 10;
                    }
                }
            }
        }
        super.render(g, mouseX, mouseY, delta);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
