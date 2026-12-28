package ro.mayacraft.client;

import static ro.mayacraft.client.core.Lang.t;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.regex.Pattern;
import net.minecraft.client.Minecraft;
import ro.mayacraft.client.core.DiscordIpc;
import ro.mayacraft.client.core.Module;

/** Arata pe profilul Discord ca joci pe MayaCraft, cu butoane spre server si host. Adresa altor servere nu se trimite. */
public final class Discord {
    private static final Pattern WEB = Pattern.compile("https://[^\\s]{3,500}");
    private static final long PERIOD_MS = 15_000; // limita Discord pentru schimbari
    private static volatile String wanted = "";
    private static long started;
    private static long lastTick;

    private Discord() {}

    public static void start() {
        String app = MayaCraftClient.setting("discord");
        if (!app.matches("\\d{15,22}")) return;
        started = System.currentTimeMillis();
        Thread t = new Thread(() -> loop(app), "MayaCraft Discord");
        t.setDaemon(true);
        t.start();
    }

    private static void loop(String app) {
        DiscordIpc ipc = null;
        String shown = "";
        try {
            while (true) {
                String now = wanted;
                try {
                    if (ipc == null && !now.isEmpty()) {
                        ipc = DiscordIpc.open(app);
                        shown = "";
                    }
                    if (ipc != null && !now.equals(shown)) {
                        ipc.activity(now.isEmpty() ? null : activity(now));
                        shown = now;
                    }
                } catch (java.io.IOException e) {
                    if (ipc != null) try {
                        ipc.close();
                    } catch (java.io.IOException ignored) {
                        // Discord s-a inchis; incercam iar mai tarziu.
                    }
                    ipc = null;
                }
                Thread.sleep(PERIOD_MS);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** Text gol = nu arata nimic. Prima linie este ce face, a doua un detaliu. */
    public static void tick(Minecraft mc) {
        long now = System.currentTimeMillis();
        if (now - lastTick < 1000) return;
        lastTick = now;
        var c = MayaCraftClient.config();
        if (!c.on(Module.DISCORD)) wanted = "";
        else if (mc.player == null) wanted = t("În meniu") + "\n";
        else if (mc.isLocalServer()) wanted = t("Joacă singur") + "\n";
        else {
            var server = mc.getCurrentServer();
            String home = MayaCraftClient.setting("server");
            boolean ours = server != null && !home.isEmpty() && (server.ip.equalsIgnoreCase(home) || server.ip.toLowerCase(java.util.Locale.ROOT).endsWith("." + home));
            int online = mc.getConnection() == null ? 0 : mc.getConnection().getOnlinePlayers().size();
            wanted = ours && !c.on(Module.STREAMER) ? t("Pe {0}", home) + "\n" + (online == 1 ? t("1 jucător online") : t("{0} jucători online", online)) : t("În multiplayer") + "\n";
        }
    }

    static JsonObject activity(String text) {
        String[] lines = text.split("\n", -1);
        JsonObject a = new JsonObject();
        a.addProperty("details", lines[0]);
        if (!lines[1].isEmpty()) a.addProperty("state", lines[1]);
        JsonObject time = new JsonObject();
        time.addProperty("start", started);
        a.add("timestamps", time);
        JsonObject art = new JsonObject();
        art.addProperty("large_image", "logo");
        art.addProperty("large_text", "MayaCraft Client " + MayaCraftClient.version());
        a.add("assets", art);
        JsonArray buttons = new JsonArray();
        button(buttons, t("Intră pe server"), MayaCraftClient.setting("discord_server"));
        button(buttons, t("Cumpără host"), MayaCraftClient.setting("discord_host"));
        if (!buttons.isEmpty()) a.add("buttons", buttons);
        return a;
    }

    private static void button(JsonArray list, String label, String url) {
        if (!WEB.matcher(url).matches()) return;
        JsonObject b = new JsonObject();
        b.addProperty("label", label);
        b.addProperty("url", url);
        list.add(b);
    }
}
