package dev.phonemod;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.reflect.TypeToken;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;

/** Runs on the server (or the LAN host): accounts, friends and passing things along. */
public class PhoneServer implements ModInitializer {
    private static class Account {
        String name;
        String owner;
        List<String> friends = new ArrayList<>();
        List<String> requests = new ArrayList<>();
    }

    private static class Session {
        String key;
        String peer;
        boolean caller, accepted;
        long second;
        int count;
        int idle;
    }

    private Map<String, Account> accounts = new HashMap<>();
    private final Map<UUID, Session> sessions = new HashMap<>();
    private final Map<String, ServerPlayer> online = new HashMap<>();
    private final Map<String, List<JsonObject>> queued = new HashMap<>();
    private Path file;

    @Override
    public void onInitialize() {
        PayloadTypeRegistry.playC2S().register(PhonePayload.TYPE, PhonePayload.CODEC);
        PayloadTypeRegistry.playS2C().register(PhonePayload.TYPE, PhonePayload.CODEC);
        ServerLifecycleEvents.SERVER_STARTED.register(this::load);
        ServerPlayNetworking.registerGlobalReceiver(PhonePayload.TYPE, (payload, context) -> {
            try {
                handle(context.player(), JsonParser.parseString(payload.json()).getAsJsonObject());
            } catch (Exception e) {
                e.printStackTrace();
            }
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> leave(handler.getPlayer()));
    }

    private void load(MinecraftServer server) {
        file = server.getWorldPath(LevelResource.ROOT).resolve("phonemod.json");
        accounts = new HashMap<>();
        sessions.clear();
        online.clear();
        queued.clear();
        try {
            if (Files.exists(file)) {
                Map<String, Account> saved = new Gson().fromJson(Files.readString(file),
                        new TypeToken<HashMap<String, Account>>() {}.getType());
                if (saved != null) accounts = saved;
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private void save() {
        try {
            Files.writeString(file, new Gson().toJson(accounts));
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private void send(String key, JsonObject o) {
        ServerPlayer player = online.get(key);
        if (player != null) ServerPlayNetworking.send(player, new PhonePayload(o.toString()));
    }

    private static JsonObject packet(String type) {
        JsonObject o = new JsonObject();
        o.addProperty("type", type);
        return o;
    }

    private void error(ServerPlayer player, String text) {
        JsonObject o = packet("error");
        o.addProperty("text", text);
        ServerPlayNetworking.send(player, new PhonePayload(o.toString()));
    }

    private void signal(String to, String from, String action) {
        JsonObject o = packet("call");
        o.addProperty("from", from);
        o.addProperty("action", action);
        send(to, o);
    }

    private void state(String key) {
        Account me = accounts.get(key);
        if (me == null || !online.containsKey(key)) return;
        JsonArray friends = new JsonArray();
        for (String f : me.friends) {
            JsonObject o = new JsonObject();
            o.addProperty("name", accounts.get(f).name);
            o.addProperty("online", online.containsKey(f));
            friends.add(o);
        }
        JsonArray requests = new JsonArray();
        for (String f : me.requests) requests.add(accounts.get(f).name);
        JsonObject o = packet("state");
        o.add("friends", friends);
        o.add("requests", requests);
        send(key, o);
    }

    private Session session(String key) {
        ServerPlayer player = online.get(key);
        return player == null ? null : sessions.get(player.getUUID());
    }

    private void hangUp(Session s) {
        if (s.peer == null) return;
        Session other = session(s.peer);
        if (other != null && s.key.equals(other.peer)) {
            other.peer = null;
            signal(s.peer, accounts.get(s.key).name, "end");
        }
        s.peer = null;
    }

    private void leave(ServerPlayer player) {
        Session s = sessions.get(player.getUUID());
        if (s == null || s.key == null) return;
        hangUp(s);
        sessions.remove(player.getUUID());
        online.remove(s.key);
        accounts.get(s.key).friends.forEach(this::state);
    }

    private static String str(JsonObject o, String key) {
        return o.has(key) ? o.get(key).getAsString() : "";
    }

    private void login(ServerPlayer player, Session s, String name) {
        if (!name.matches("[A-Za-z0-9_]{3,16}")) {
            error(player, "Username invalid");
            return;
        }
        String key = name.toLowerCase(Locale.ROOT);
        String owner = player.getUUID().toString();
        Account account = accounts.get(key);
        if (account == null) {
            account = new Account();
            account.name = name;
            account.owner = owner;
            accounts.put(key, account);
            save();
        } else if (!account.owner.equals(owner)) {
            error(player, "Username already taken");
            return;
        }
        s.key = key;
        online.put(key, player);
        JsonObject ok = packet("ok");
        ok.addProperty("name", account.name);
        send(key, ok);
        state(key);
        account.friends.forEach(this::state);
        List<JsonObject> waiting = queued.remove(key);
        if (waiting != null) waiting.forEach(o -> send(key, o));
    }

    private void refresh(ServerPlayer player, Session s, boolean inCall) {
        online.put(s.key, player);
        // two idle heartbeats in a row while we think there is a call: the call is stale
        s.idle = inCall || s.peer == null ? 0 : s.idle + 1;
        if (s.idle >= 2) {
            hangUp(s);
            s.idle = 0;
        }
        JsonObject ok = packet("ok");
        ok.addProperty("name", accounts.get(s.key).name);
        send(s.key, ok);
        state(s.key);
    }

    private void handle(ServerPlayer player, JsonObject m) {
        Session s = sessions.computeIfAbsent(player.getUUID(), id -> new Session());
        long second = System.currentTimeMillis() / 1000;
        if (second != s.second) {
            s.second = second;
            s.count = 0;
        }
        if (++s.count > 20) return;
        String type = str(m, "type");
        if (type.equals("login")) {
            if (s.key == null) {
                login(player, s, str(m, "name"));
            } else {
                refresh(player, s, m.has("incall") && m.get("incall").getAsBoolean());
            }
            return;
        }
        if (s.key == null) return;
        String to = str(m, "to").toLowerCase(Locale.ROOT);
        Account me = accounts.get(s.key);
        Account them = accounts.get(to);
        if (them == null || to.equals(s.key)) {
            error(player, "No such user on this server");
            return;
        }
        boolean friends = me.friends.contains(to);
        switch (type) {
            case "friend_request", "friend_accept" -> {
                if (friends) return;
                if (me.requests.remove(to)) {
                    me.friends.add(to);
                    them.friends.add(s.key);
                } else if (type.equals("friend_request")
                        && !them.requests.contains(s.key) && them.requests.size() < 50) {
                    them.requests.add(s.key);
                }
            }
            case "friend_decline" -> me.requests.remove(to);
            case "friend_remove" -> {
                if (to.equals(s.peer)) hangUp(s);
                me.friends.remove(to);
                them.friends.remove(s.key);
            }
            case "msg" -> {
                String kind = str(m, "kind");
                if (!friends || !(kind.equals("text") || kind.equals("image"))) return;
                JsonObject out = packet("msg");
                out.addProperty("from", me.name);
                out.addProperty("kind", kind);
                out.addProperty("data", str(m, "data"));
                if (online.containsKey(to)) {
                    send(to, out);
                } else {
                    List<JsonObject> list = queued.computeIfAbsent(to, k -> new ArrayList<>());
                    list.add(out);
                    if (list.size() > 20) list.remove(0);
                }
                return;
            }
            case "call" -> {
                if (!friends) return;
                String action = str(m, "action");
                Session other = session(to);
                if (action.equals("invite")) {
                    if (other == null || other.peer != null || s.peer != null) {
                        signal(s.key, them.name, "end");
                        return;
                    }
                    s.peer = to;
                    other.peer = s.key;
                    s.caller = true;
                    other.caller = false;
                    s.accepted = other.accepted = false;
                } else if (action.equals("accept")) {
                    if (other == null || s.caller || !to.equals(s.peer)) return;
                    s.accepted = other.accepted = true;
                } else {
                    if (action.equals("end") && to.equals(s.peer)) hangUp(s);
                    return;
                }
                signal(to, me.name, action);
                return;
            }
            case "frame" -> {
                // only between two people in an accepted call
                Session other = session(to);
                if (!to.equals(s.peer) || !s.accepted || other == null || !s.key.equals(other.peer)) return;
                JsonObject out = packet("frame");
                out.addProperty("from", me.name);
                out.addProperty("data", str(m, "data"));
                send(to, out);
                return;
            }
            default -> {
                return;
            }
        }
        save();
        state(s.key);
        state(to);
    }
}
