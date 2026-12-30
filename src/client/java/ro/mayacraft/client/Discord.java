package ro.mayacraft.client;

import static ro.mayacraft.client.core.Lang.t;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.util.Locale;
import java.util.regex.Pattern;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.Level;
import ro.mayacraft.client.core.BillingClient;
import ro.mayacraft.client.core.DiscordIpc;
import ro.mayacraft.client.core.Module;
import ro.mayacraft.client.desk.DeskScreen;

/**
 * Arata pe profilul Discord ce faci in joc, cu butoane spre server si host. Adresa altor servere nu se trimite.
 * ID-ul aplicatiei vine din gradle.properties sau, daca lipseste, de pe site (Admin > MayaClient).
 */
public final class Discord {
    private static final Pattern APP = Pattern.compile("\\d{15,22}");
    private static final Pattern WEB = Pattern.compile("https://[^\\s]{3,500}");
    private static final String LOGO = "https://raw.githubusercontent.com/DarkErrorZX/client-minecraft/main/docs/discord-logo.png";
    private static final long PERIOD_MS = 15_000; // limita Discord pentru schimbari
    private static final long ASK_MS = 10 * 60_000;
    private static volatile String wanted = "";
    private static long started;
    private static long lastTick;
    /** Doar pentru teste: site fals. */
    public static volatile String test;

    private Discord() {}

    public static void start() {
        started = System.currentTimeMillis();
        Thread t = new Thread(Discord::loop, "MayaCraft Discord");
        t.setDaemon(true);
        t.start();
    }

    private static void loop() {
        String app = MayaCraftClient.setting("discord");
        BillingClient.Info info = new BillingClient.Info("", "", "");
        DiscordIpc ipc = null;
        String shown = "";
        String asked = null;
        long askAt = 0;
        long next = 0;
        try {
            while (true) {
                Thread.sleep(1000);
                String now = wanted;
                long time = System.currentTimeMillis();
                String site = test != null ? test : MayaCraftClient.setting("billing");
                if (!now.isEmpty() && !site.isEmpty() && (time >= askAt || !site.equals(asked)) && info.app().isEmpty()) {
                    asked = site;
                    askAt = time + ASK_MS;
                    try {
                        info = new BillingClient(site, "").info();
                    } catch (IOException e) {
                        MayaCraftClient.LOG.info("Datele pentru Discord nu sunt disponibile: {}", e.getMessage());
                    }
                }
                String id = APP.matcher(app).matches() ? app : info.app();
                if (time < next || !APP.matcher(id).matches() || now.equals(shown) && ipc != null || now.isEmpty() && ipc == null) continue;
                next = time + PERIOD_MS;
                try {
                    if (ipc == null) ipc = DiscordIpc.open(id);
                    if (ipc != null) {
                        ipc.activity(now.isEmpty() ? null : activity(now, info));
                        shown = now;
                    }
                } catch (IOException e) {
                    if (ipc != null) try {
                        ipc.close();
                    } catch (IOException ignored) {
                        // Discord s-a inchis; incercam iar mai tarziu.
                    }
                    ipc = null;
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** Text gol = nu arata nimic. Prima linie este unde joaca, a doua ce face. */
    public static void tick(Minecraft mc) {
        long now = System.currentTimeMillis();
        if (now - lastTick < 1000) return;
        lastTick = now;
        var c = MayaCraftClient.config();
        if (!c.on(Module.DISCORD)) {
            wanted = "";
            return;
        }
        boolean desk = mc.gui.screen() instanceof DeskScreen;
        if (mc.player == null || mc.level == null) {
            wanted = (desk ? t("Administrează serverele") : t("În meniu")) + "\n";
            return;
        }
        String where;
        String online = "";
        if (mc.isLocalServer()) {
            where = t("Joacă singur");
        } else {
            var server = mc.getCurrentServer();
            String ip = server == null ? "" : server.ip.toLowerCase(Locale.ROOT);
            String home = MayaCraftClient.setting("server");
            boolean hide = c.on(Module.STREAMER);
            if (!hide && !home.isEmpty() && (ip.equals(home) || ip.endsWith("." + home))) {
                int n = mc.getConnection() == null ? 0 : mc.getConnection().getOnlinePlayers().size();
                where = t("Pe {0}", home);
                online = n == 1 ? t("1 jucător online") : t("{0} jucători online", n);
            } else if (!hide && !ip.isEmpty() && c.hostServers.values().stream().anyMatch(e -> e.ip().equalsIgnoreCase(ip))) {
                where = t("Pe serverul propriu");
            } else {
                where = t("În multiplayer");
            }
        }
        String doing = desk ? t("Administrează serverele") : mode(mc);
        String world = world(mc);
        if (!world.isEmpty()) doing += " - " + world;
        if (!online.isEmpty()) doing += " - " + online;
        wanted = where + "\n" + doing;
    }

    private static String mode(Minecraft mc) {
        var mode = mc.gameMode == null ? null : mc.gameMode.getPlayerMode();
        if (mode == null) return t("Supraviețuire");
        return switch (mode) {
            case SURVIVAL -> t("Supraviețuire");
            case CREATIVE -> t("Creativ");
            case ADVENTURE -> t("Aventură");
            case SPECTATOR -> t("Spectator");
        };
    }

    /** Lumile facute de servere au nume alese de ele, deci nu se trimit. */
    private static String world(Minecraft mc) {
        var d = mc.level.dimension();
        return d == Level.NETHER ? t("Nether") : d == Level.END ? t("End") : d == Level.OVERWORLD ? t("Lumea normală") : "";
    }

    private static JsonObject activity(String text, BillingClient.Info info) {
        String[] lines = text.split("\n", -1);
        JsonObject a = new JsonObject();
        a.addProperty("details", cut(lines[0]));
        if (!lines[1].isEmpty()) a.addProperty("state", cut(lines[1]));
        JsonObject time = new JsonObject();
        time.addProperty("start", started);
        a.add("timestamps", time);
        JsonObject art = new JsonObject();
        art.addProperty("large_image", LOGO);
        art.addProperty("large_text", "MayaCraft Client " + MayaCraftClient.version() + " - Minecraft " + SharedConstants.getCurrentVersion().name());
        a.add("assets", art);
        JsonArray buttons = new JsonArray();
        button(buttons, t("Intră pe server"), info.server().isEmpty() ? MayaCraftClient.setting("discord_server") : info.server());
        button(buttons, t("Cumpără host"), info.host().isEmpty() ? MayaCraftClient.setting("discord_host") : info.host());
        if (!buttons.isEmpty()) a.add("buttons", buttons);
        return a;
    }

    private static String cut(String s) {
        return s.length() > 120 ? s.substring(0, 120) : s;
    }

    private static void button(JsonArray list, String label, String url) {
        if (!WEB.matcher(url).matches()) return;
        JsonObject b = new JsonObject();
        b.addProperty("label", label);
        b.addProperty("url", url);
        list.add(b);
    }
}
