package dev.phonemod;

import com.google.gson.JsonObject;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.resources.Identifier;

/** In-game video call: your game view, never a real camera. */
public class Call {
    public enum State { NONE, OUTGOING, INCOMING, ACTIVE }

    public static State state = State.NONE;
    public static String peer = "";
    public static Media.Picture video;
    public static String snapTarget;
    private static int snapWait;
    private static long lastFrame;
    private static CameraType previousCamera;
    private static final Identifier VIDEO_ID = Identifier.fromNamespaceAndPath("phonemod", "call");

    public static void start(String friend) {
        if (state != State.NONE || !Net.loggedIn) return;
        peer = friend;
        state = State.OUTGOING;
        signal("invite");
    }

    public static void accept() {
        signal("accept");
        begin();
    }

    public static void end() {
        signal("end");
        reset();
    }

    private static void signal(String action) {
        JsonObject o = Net.packet("call", peer);
        o.addProperty("action", action);
        Net.send(o);
    }

    private static void begin() {
        state = State.ACTIVE;
    }

    public static void reset() {
        state = State.NONE;
        if (video != null) video.release();
        video = null;
        if (previousCamera != null) Minecraft.getInstance().options.setCameraType(previousCamera);
        previousCamera = null;
    }

    public static void toggleSelfie() {
        var options = Minecraft.getInstance().options;
        if (previousCamera == null) {
            previousCamera = options.getCameraType();
            options.setCameraType(CameraType.THIRD_PERSON_FRONT);
        } else {
            options.setCameraType(previousCamera);
            previousCamera = null;
        }
    }

    public static void onSignal(String from, String action) {
        if (action.equals("invite") && state == State.NONE) {
            peer = from;
            state = State.INCOMING;
            PhoneMod.notify(from + " is calling you. Hold your phone.");
        } else if (from.equalsIgnoreCase(peer)) {
            if (action.equals("accept") && state == State.OUTGOING) {
                begin();
                PhoneMod.notify("Call connected.");
            } else if (action.equals("end")) {
                reset();
                PhoneMod.notify("Call ended.");
            }
        }
    }

    public static void onFrame(String from, String data) {
        if (state != State.ACTIVE || !from.equalsIgnoreCase(peer) || data.length() > 30_000) return;
        Media.Picture next = Media.load(data, VIDEO_ID);
        if (next != null) video = next;
    }

    public static void snap(String friend) {
        snapTarget = friend;
        snapWait = 10;
    }

    public static boolean selfie() {
        return previousCamera != null;
    }

    /** Runs every frame once the world is drawn, before the hand and HUD. */
    public static void capture() {
        Minecraft mc = Minecraft.getInstance();
        if (snapTarget != null && --snapWait <= 0) {
            String to = snapTarget;
            snapTarget = null;
            Screenshot.takeScreenshot(mc.getMainRenderTarget(), image -> {
                String data = Media.encode(image, 320);
                image.close();
                if (data != null) mc.execute(() -> Net.sendMessage(to, "image", data));
            });
        }
        if (state != State.ACTIVE) return;
        long now = System.currentTimeMillis();
        if (now - lastFrame < 333) return;
        lastFrame = now;
        String to = peer;
        Screenshot.takeScreenshot(mc.getMainRenderTarget(), image -> {
            String data = Media.encode(image, 240);
            image.close();
            if (data == null) return;
            JsonObject o = Net.packet("frame", to);
            o.addProperty("data", data);
            Net.send(o);
        });
    }
}
