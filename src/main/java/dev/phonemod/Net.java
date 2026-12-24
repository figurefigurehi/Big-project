package dev.phonemod;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

/** Talks to the Minecraft server you are on. All state is touched on the game thread only. */
public class Net {
    public static final Map<String, Boolean> FRIENDS = new LinkedHashMap<>();
    public static final List<String> REQUESTS = new ArrayList<>();
    private static final Map<String, List<Msg>> CHATS = new HashMap<>();
    public static String status = "Offline";
    public static boolean loggedIn;

    public static List<Msg> chat(String friend) {
        return CHATS.computeIfAbsent(friend.toLowerCase(Locale.ROOT), k -> new ArrayList<>());
    }

    private static void add(String friend, Msg msg) {
        List<Msg> list = chat(friend);
        list.add(msg);
        if (list.size() > 100) list.remove(0).release();
    }

    public static void ensureConnected() {
        // also a heartbeat: repeating it lets both sides repair stale online or call status
        if (Config.INSTANCE.username.isEmpty()) return;
        if (!ClientPlayNetworking.canSend(PhonePayload.TYPE)) {
            status = "No Phone Mod on this server";
            return;
        }
        JsonObject o = packet("login", null);
        o.addProperty("name", Config.INSTANCE.username);
        o.addProperty("incall", Call.state != Call.State.NONE);
        send(o);
    }

    /** Called when you leave a server. */
    public static void drop() {
        loggedIn = false;
        status = "Offline";
        Call.reset();
        FRIENDS.clear();
        REQUESTS.clear();
        CHATS.values().forEach(list -> list.forEach(Msg::release));
        CHATS.clear();
    }

    public static JsonObject packet(String type, String to) {
        JsonObject o = new JsonObject();
        o.addProperty("type", type);
        if (to != null) o.addProperty("to", to);
        return o;
    }

    public static void send(JsonObject o) {
        if (ClientPlayNetworking.canSend(PhonePayload.TYPE)) {
            ClientPlayNetworking.send(new PhonePayload(o.toString()));
        }
    }

    public static void action(String type, String to) {
        send(packet(type, to));
    }

    public static void sendMessage(String to, String kind, String data) {
        if (!loggedIn) {
            PhoneMod.notify("Not connected.");
            return;
        }
        JsonObject o = packet("msg", to);
        o.addProperty("kind", kind);
        o.addProperty("data", data);
        send(o);
        add(to, new Msg(true, kind, data));
    }

    private static String str(JsonObject o, String key) {
        return o.has(key) ? o.get(key).getAsString() : "";
    }

    public static void handle(String json) {
        JsonObject o = JsonParser.parseString(json).getAsJsonObject();
        String from = str(o, "from");
        switch (str(o, "type")) {
            case "ok" -> {
                loggedIn = true;
                status = "Online as " + str(o, "name");
            }
            case "error" -> {
                status = str(o, "text");
                PhoneMod.notify(status);
                if (status.startsWith("Username")) {
                    Config.INSTANCE.username = "";
                    Config.save();
                }
            }
            case "state" -> {
                FRIENDS.clear();
                for (JsonElement e : o.getAsJsonArray("friends")) {
                    JsonObject f = e.getAsJsonObject();
                    FRIENDS.put(f.get("name").getAsString(), f.get("online").getAsBoolean());
                }
                int before = REQUESTS.size();
                REQUESTS.clear();
                for (JsonElement e : o.getAsJsonArray("requests")) REQUESTS.add(e.getAsString());
                if (REQUESTS.size() > before) PhoneMod.notify("New friend request. Hold your phone.");
            }
            case "msg" -> {
                add(from, new Msg(false, str(o, "kind"), str(o, "data")));
                PhoneMod.notify("New " + str(o, "kind") + " from " + from);
            }
            case "call" -> Call.onSignal(from, str(o, "action"));
            case "frame" -> {
                Call.onFrame(from, str(o, "data"));
            }
            default -> {
            }
        }
    }
}
