package ro.mayacraft.client.core;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.net.http.WebSocket;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.TimeUnit;

/** Consola live a unui server din panel. Se reconecteaza singura pana la close(). */
public final class PanelSocket implements AutoCloseable {
    public interface Listener {
        void line(String text);

        void stats(PanelClient.Stats stats);

        void status(String state);

        /** error == null cand legatura merge. */
        void link(String error);
    }

    private static final int MAX_MESSAGE = 1 << 20;
    private static final int MAX_LINES = 500;
    private static final int MAX_LINE = 32_000; // un inventar plin incape
    private static final long RETRY_MS = 4000;
    private final PanelClient client;
    private final String id;
    private final Listener listener;
    private volatile boolean closed;
    private volatile WebSocket socket;
    private CompletableFuture<?> sending = CompletableFuture.completedFuture(null);

    public PanelSocket(PanelClient client, String id, Listener listener) {
        this.client = client;
        this.id = id;
        this.listener = listener;
        Thread.ofVirtual().start(this::connect);
    }

    private void connect() {
        if (closed) return;
        try {
            PanelClient.SocketLogin login = client.socketLogin(id);
            WebSocket ws = client.openSocket(login.url(), new Handler());
            if (closed) {
                ws.abort();
                return;
            }
            socket = ws;
            send("auth", login.token());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            lost(e instanceof PanelClient.PanelException ? e.getMessage() : "Consola nu răspunde. Încerc din nou...");
        }
    }

    private void lost(String why) {
        socket = null;
        if (closed) return;
        listener.link(why);
        CompletableFuture.delayedExecutor(RETRY_MS, TimeUnit.MILLISECONDS).execute(() -> Thread.ofVirtual().start(this::connect));
    }

    public void command(String text) {
        send("send command", text);
    }

    public void power(PanelClient.Power p) {
        send("set state", p.name().toLowerCase(java.util.Locale.ROOT));
    }

    /** Mesajele pleaca pe rand, altfel WebSocket arunca eroare. */
    private synchronized void send(String event, String arg) {
        WebSocket ws = socket;
        if (ws == null) return;
        JsonArray args = new JsonArray();
        args.add(arg == null ? JsonNull.INSTANCE : new com.google.gson.JsonPrimitive(arg));
        JsonObject o = new JsonObject();
        o.addProperty("event", event);
        o.add("args", args);
        sending = sending.handle((a, b) -> null).thenCompose(x -> ws.sendText(o.toString(), true));
    }

    private void handle(String message) {
        JsonObject o = JsonParser.parseString(message).getAsJsonObject();
        JsonElement first = o.has("args") && !o.get("args").isJsonNull() && !o.getAsJsonArray("args").isEmpty() ? o.getAsJsonArray("args").get(0) : JsonNull.INSTANCE;
        String arg = first.isJsonPrimitive() ? first.getAsString() : "";
        switch (o.get("event").getAsString()) {
            case "auth success" -> {
                listener.link(null);
                send("send stats", null);
                send("send logs", null);
            }
            case "console output", "install output", "daemon message" -> {
                String[] all = arg.split("\r?\n");
                for (int i = Math.max(0, all.length - MAX_LINES); i < all.length; i++) listener.line(all[i].length() > MAX_LINE ? all[i].substring(0, MAX_LINE) : all[i]);
            }
            case "daemon error" -> listener.line("\u001b[31m" + arg);
            case "status" -> listener.status(arg);
            case "stats" -> {
                JsonObject s = JsonParser.parseString(arg).getAsJsonObject();
                listener.stats(new PanelClient.Stats(s.get("state").getAsString(), s.get("cpu_absolute").getAsDouble(),
                        s.get("memory_bytes").getAsLong(), s.has("uptime") ? s.get("uptime").getAsLong() : 0));
            }
            case "token expiring", "token expired" -> Thread.ofVirtual().start(() -> {
                try {
                    send("auth", client.socketLogin(id).token());
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } catch (Exception e) {
                    listener.link("Consola nu a putut reînnoi accesul.");
                }
            });
            case "jwt error" -> listener.link("Panelul nu acceptă accesul la consolă.");
            default -> { }
        }
    }

    @Override
    public void close() {
        closed = true;
        WebSocket ws = socket;
        socket = null;
        if (ws != null) ws.abort();
    }

    private final class Handler implements WebSocket.Listener {
        private final StringBuilder buffer = new StringBuilder();

        @Override
        public CompletionStage<?> onText(WebSocket ws, CharSequence data, boolean last) {
            if (buffer.length() + data.length() <= MAX_MESSAGE) buffer.append(data);
            if (last) {
                String message = buffer.toString();
                buffer.setLength(0);
                try {
                    if (!closed) handle(message);
                } catch (RuntimeException e) {
                    // Un mesaj pe care nu il intelegem nu opreste consola.
                }
            }
            ws.request(1);
            return null;
        }

        @Override
        public CompletionStage<?> onClose(WebSocket ws, int code, String reason) {
            lost("Consola s-a închis. Încerc din nou...");
            return null;
        }

        @Override
        public void onError(WebSocket ws, Throwable error) {
            lost("Consola s-a întrerupt. Încerc din nou...");
        }
    }
}
