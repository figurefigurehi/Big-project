package dev.phonemod;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;

/** The phone itself: its menus and how it is drawn on the model in your hand. */
public class PhoneUI {
    private enum View { HOME, REQUEST, CHAT }

    private record Row(String label, Runnable action) {}

    private static final int W = 110, H = 190, FULL_BRIGHT = 0xF000F0;
    private static final Identifier WHITE = Identifier.fromNamespaceAndPath("phonemod", "white");
    private static boolean whiteReady;
    private static View view = View.HOME;
    public static String friend = "";
    private static int selected;
    private static Call.State lastState = Call.State.NONE;
    /** Text to open the chat box with on the next tick (used for typing). */
    public static String pendingChat;

    private static void go(View next) {
        view = next;
        selected = 0;
    }

    private static List<Row> rows() {
        if (Call.state != lastState) {
            lastState = Call.state;
            selected = 0;
        }
        List<Row> rows = new ArrayList<>();
        if (Config.INSTANCE.username.isEmpty()) {
            rows.add(new Row("Set username", () -> pendingChat = "/phone name "));
        } else if (Call.state == Call.State.INCOMING) {
            rows.add(new Row("Accept", Call::accept));
            rows.add(new Row("Decline", Call::end));
        } else if (Call.state == Call.State.OUTGOING) {
            rows.add(new Row("Cancel", Call::end));
        } else if (Call.state == Call.State.ACTIVE) {
            rows.add(new Row("Selfie cam", Call::toggleSelfie));
            rows.add(new Row("Hang up", Call::end));
        } else if (view == View.CHAT) {
            rows.add(new Row("Type message", () -> pendingChat = "/phone say "));
            rows.add(new Row("Snap photo", () -> Call.snap(friend)));
            rows.add(new Row("Send F2 pic", () -> {
                String data = Media.latestScreenshot();
                if (data != null) Net.sendMessage(friend, "image", data);
                else PhoneMod.notify("No screenshot found. Press F2 first.");
            }));
            rows.add(new Row("FaceTime", () -> Call.start(friend)));
            rows.add(new Row("Back", () -> go(View.HOME)));
        } else if (view == View.REQUEST) {
            rows.add(new Row("Accept", () -> {
                Net.action("friend_accept", friend);
                go(View.HOME);
            }));
            rows.add(new Row("Decline", () -> {
                Net.action("friend_decline", friend);
                go(View.HOME);
            }));
        } else {
            for (String name : Net.REQUESTS) {
                rows.add(new Row("+ " + name, () -> {
                    friend = name;
                    go(View.REQUEST);
                }));
            }
            Net.FRIENDS.forEach((name, online) -> rows.add(new Row((online ? "§a● §r" : "§7○ §r") + name, () -> {
                friend = name;
                go(View.CHAT);
            })));
            rows.add(new Row("Add friend", () -> pendingChat = "/phone add "));
        }
        selected = Math.max(0, Math.min(selected, rows.size() - 1));
        return rows;
    }

    public static void move(int step) {
        int size = rows().size();
        selected = Math.floorMod(selected + step, size);
    }

    public static void select() {
        List<Row> rows = rows();
        rows.get(selected).action().run();
    }

    public static void back() {
        if (Call.selfie()) Call.toggleSelfie();
        else if (Call.state == Call.State.NONE) go(View.HOME);
    }

    private static void quad(PoseStack pose, SubmitNodeCollector out, Identifier texture,
            float x, float y, float w, float h, float z, int color) {
        out.submitCustomGeometry(pose, RenderTypes.text(texture), (p, vc) -> {
            vc.addVertex(p, x, y, z).setColor(color).setUv(0, 0).setLight(FULL_BRIGHT);
            vc.addVertex(p, x, y + h, z).setColor(color).setUv(0, 1).setLight(FULL_BRIGHT);
            vc.addVertex(p, x + w, y + h, z).setColor(color).setUv(1, 1).setLight(FULL_BRIGHT);
            vc.addVertex(p, x + w, y, z).setColor(color).setUv(1, 0).setLight(FULL_BRIGHT);
        });
    }

    private static void rect(PoseStack pose, SubmitNodeCollector out, float x, float y, float w, float h,
            float z, int color) {
        quad(pose, out, WHITE, x, y, w, h, z, color);
    }

    private static void text(PoseStack pose, SubmitNodeCollector out, FormattedCharSequence line,
            float x, float y, int color) {
        pose.pushPose();
        pose.translate(0, 0, 2.4f);
        out.submitText(pose, x, y, line, false, Font.DisplayMode.NORMAL, FULL_BRIGHT, color, 0, 0);
        pose.popPose();
    }

    private static void text(PoseStack pose, SubmitNodeCollector out, String s, float x, float y, int color) {
        Font font = Minecraft.getInstance().font;
        text(pose, out, Component.literal(font.plainSubstrByWidth(s, 98)).getVisualOrderText(), x, y, color);
    }

    public static void render(PoseStack pose, SubmitNodeCollector out, int side, float equip) {
        if (!whiteReady) {
            NativeImage image = new NativeImage(1, 1, false);
            image.setPixel(0, 0, 0xFFFFFFFF);
            Minecraft.getInstance().getTextureManager().register(WHITE, new DynamicTexture(WHITE::toString, image));
            whiteReady = true;
        }
        pose.pushPose();
        pose.translate(side * 0.44f, -0.17f - equip * 0.8f, -0.72f);
        pose.mulPose(Axis.YP.rotationDegrees(side * -10f));
        pose.scale(0.0032f, -0.0032f, 0.0032f);
        pose.translate(-W / 2f, -H / 2f, 0);

        // the body, with cut corners, then the screen and notch
        rect(pose, out, -4, 0, W + 8, H, 0, 0xFF0B0B0F);
        rect(pose, out, -1, -3, W + 2, H + 6, 0, 0xFF0B0B0F);
        rect(pose, out, 0, 3, W, H - 6, 0.6f, 0xFF1D1F2B);
        rect(pose, out, W / 2f - 18, 3, 36, 6, 1.2f, 0xFF0B0B0F);

        List<Row> rows = rows();
        int top;
        if (Config.INSTANCE.username.isEmpty()) {
            text(pose, out, "Welcome!", 6, 30, 0xFFFFFFFF);
            text(pose, out, "Pick a username", 6, 44, 0xFFAAAAAA);
            top = 80;
        } else if (Call.state != Call.State.NONE) {
            String label = Call.state == Call.State.INCOMING ? "Incoming call"
                    : Call.state == Call.State.OUTGOING ? "Calling..." : "FaceTime";
            text(pose, out, label, 6, 14, 0xFF88FF99);
            text(pose, out, Call.peer, 6, 26, 0xFFFFFFFF);
            rect(pose, out, 2, 40, 106, 60, 1.2f, 0xFF000000);
            if (Call.video != null) quad(pose, out, Call.video.id(), 2, 40, 106, 60, 1.8f, 0xFFFFFFFF);
            top = 140;
        } else if (view == View.CHAT) {
            text(pose, out, friend, 6, 14, 0xFFFFFFFF);
            top = 128;
            chat(pose, out, top - 3);
        } else {
            text(pose, out, Net.status, 6, 14, 0xFF88FF99);
            if (view == View.REQUEST) text(pose, out, friend + "?", 6, 30, 0xFFFFFFFF);
            top = view == View.REQUEST ? 60 : 28;
        }

        int visible = Math.max(1, (H - 8 - top) / 11);
        int first = Math.max(0, Math.min(selected - visible / 2, rows.size() - visible));
        for (int i = first; i < Math.min(rows.size(), first + visible); i++) {
            int y = top + (i - first) * 11;
            if (i == selected) rect(pose, out, 2, y - 1, 106, 11, 1.2f, 0xFF3A6FD8);
            text(pose, out, rows.get(i).label(), 6, y + 1, 0xFFFFFFFF);
        }
        pose.popPose();
    }

    /** Newest messages at the bottom. */
    private static void chat(PoseStack pose, SubmitNodeCollector out, int bottom) {
        Font font = Minecraft.getInstance().font;
        List<Msg> list = Net.chat(friend);
        int y = bottom;
        for (int i = list.size() - 1; i >= 0; i--) {
            Msg m = list.get(i);
            if (m.kind.equals("image")) {
                y -= 46;
                if (y < 26) break;
                Media.Picture p = m.picture();
                if (p != null) quad(pose, out, p.id(), m.mine ? 32 : 4, y, 74, 42, 1.8f, 0xFFFFFFFF);
            } else {
                List<FormattedCharSequence> lines = font.split(Component.literal(m.data), 100);
                int shown = Math.min(lines.size(), 8);
                y -= shown * 10 + 2;
                if (y < 26) break;
                for (int line = 0; line < shown; line++) {
                    text(pose, out, lines.get(line), 5, y + line * 10, m.mine ? 0xFF7FC4FF : 0xFFFFFFFF);
                }
            }
        }
    }
}
