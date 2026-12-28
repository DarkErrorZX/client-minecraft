package ro.mayacraft.client.desk;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ResolvableProfile;
import ro.mayacraft.client.MayaCraftClient;
import ro.mayacraft.client.core.Module;
import ro.mayacraft.client.core.PanelClient;
import ro.mayacraft.client.core.PanelSocket;
import ro.mayacraft.client.core.PlayerLog;
import ro.mayacraft.client.ui.Ui;

/** Jucatorii de pe server: viata, inventar si actiuni rapide, fara plugin. Totul trece prin consola. */
final class PlayersWindow extends Window implements PanelSocket.Listener {
    private static final int ROW = 16;
    private static final String[] KEYS = {"Health", "foodLevel", "XpLevel", "playerGameType", "Dimension", "Pos", "Inventory"};
    private static final String[] MODES = {"Survival", "Creative", "Adventure", "Spectator"};
    /** In meniu, fara nicio lume, jocul nu poate face un ItemStack: stack este null si desenam textura. */
    private record Slot(ItemStack stack, Identifier texture, String name, int count) {}

    private final PlayerLog log = new PlayerLog();
    private final PanelSocket socket;
    private final Map<String, ResolvableProfile> faces = new HashMap<>();
    private final Field search = new Field("Caută jucător", 40, null, null);
    private String selected = "";
    private String error = "Mă conectez la consolă...";
    private boolean ready;
    private int first;
    private int visible = 1;
    private String parsed = "";
    private boolean inWorld;
    private Slot[] items = new Slot[36];

    PlayersWindow(PanelClient client, PanelClient.Server server) {
        super(client, server, "players");
        socket = new PanelSocket(client, server.id(), this);
    }

    @Override
    String title() {
        return "Jucători: " + server.name();
    }

    @Override
    void dispose() {
        socket.close();
    }

    @Override
    public void line(String text) {
        Minecraft.getInstance().execute(() -> log.line(text));
    }

    @Override
    public void stats(PanelClient.Stats s) {}

    @Override
    public void status(String s) {
        Minecraft.getInstance().execute(() -> {
            if (s.equals("offline")) log.clear();
        });
    }

    @Override
    public void link(String why) {
        Minecraft.getInstance().execute(() -> {
            error = why == null ? "" : why;
            ready = why == null;
            if (ready) {
                log.clear();
                socket.command("list");
            }
        });
    }

    private void run(String command) {
        if (!PlayerLog.valid(selected) || !ready) return;
        socket.command(command.replace("{}", selected));
        Desk.toast("Trimis: " + command.replace("{}", selected), false);
    }

    @Override
    void wheel(int d) {
        first = Math.max(0, first - d * 2);
    }

    private void face(Paint p, String name, int x, int y, int size) {
        // Capul vine dupa numele Java; jucatorii Bedrock primesc unul obisnuit.
        String java = name.replaceAll("^[.*]", "");
        PlayerFaceExtractor.extractRenderState(p.g, faces.computeIfAbsent(java, ResolvableProfile::createUnresolved), x, y, size);
    }

    @Override
    void body(Paint p, int x, int y, int w, int h) {
        int lw = Math.min(120, w / 3);
        search.draw(p, this, x, y, lw - 18, 15);
        p.tool("restart", "Reîncarcă lista", x + lw - 16, y, 15, Paint.EDGE, ready, () -> socket.command("list"));
        String need = search.get().strip().toLowerCase(Locale.ROOT);
        List<String> all = new ArrayList<>(log.names());
        all.removeIf(n -> !n.toLowerCase(Locale.ROOT).contains(need));
        visible = Math.max(1, (h - 30) / ROW);
        first = Math.clamp(first, 0, Math.max(0, all.size() - visible));
        for (int i = first; i < Math.min(all.size(), first + visible); i++) {
            String n = all.get(i);
            int ry = y + 18 + (i - first) * ROW;
            boolean on = n.equals(selected);
            p.box(x, ry, lw, ROW - 2, p.over(x, ry, lw, ROW - 2) ? Paint.HOVER : Paint.BAR, on ? Ui.GOLD : Paint.EDGE);
            face(p, n, x + 3, ry + 3, 8);
            p.text(n, x + 15, ry + 3, lw - 18, on ? Ui.GOLD : Ui.WHITE);
            p.hit(x, ry, lw, ROW - 2, "Jucător " + n, (e, twice) -> selected = n);
        }
        p.text(error.isEmpty() ? log.names().size() + (log.max() > 0 ? "/" + log.max() : "") + " online" : error, x + 1, y + h - 8, lw, error.isEmpty() ? Ui.GREEN : Ui.RED);
        int dx = x + lw + 6;
        int dw = w - lw - 6;
        p.g.fill(dx - 3, y, dx - 2, y + h, Paint.EDGE);
        if (!log.names().contains(selected)) {
            p.text(log.names().isEmpty() ? "Nu e nimeni pe server." : "Alege un jucător.", dx + 4, y + 6, dw - 8, Ui.MUTED);
            return;
        }
        details(p, dx, y, dw, h);
    }

    private void details(Paint p, int x, int y, int w, int h) {
        Map<String, String> d = log.data(selected);
        face(p, selected, x + 2, y, 24);
        p.text(selected, x + 32, y + 2, w - 110, Ui.GOLD);
        int mode = (int) number(d, "playerGameType", -1);
        p.text(mode >= 0 && mode < 4 ? MODES[mode] : "Apasă pe Citește date", x + 32, y + 13, w - 110, Ui.MUTED);
        p.button("Citește date", "restart", x + w - 82, y + 3, 82, 15, Paint.BLUE, ready, () -> log.ask(selected, KEYS).forEach(socket::command));
        int cy = y + 29;
        int cw = (w - 6) / 3;
        meter(p, x, cy, cw, number(d, "Health", 0) / 20, Ui.RED, "Viață " + shown(d, "Health"));
        meter(p, x + cw + 3, cy, cw, number(d, "foodLevel", 0) / 20, Ui.GOLD, "Foame " + shown(d, "foodLevel"));
        meter(p, x + 2 * cw + 6, cy, cw, 0, Ui.GREEN, "Nivel " + shown(d, "XpLevel"));
        boolean hide = MayaCraftClient.config().on(Module.STREAMER);
        String pos = d.getOrDefault("Pos", "").replaceAll("(-?\\d+)(?:\\.\\d+)?d", "$1").replaceAll("[\\[\\],]", "");
        String world = d.getOrDefault("Dimension", "").replaceAll("\"|minecraft:", "");
        p.text(pos.isEmpty() ? "" : world + "  " + (hide ? "poziție ascunsă" : pos), x + 1, cy + 14, w - 2, Ui.MUTED);

        inventory(d.getOrDefault("Inventory", ""));
        int size = 14;
        int gx = x + (w - 9 * size) / 2;
        int gy = cy + 26;
        for (int i = 0; i < 36; i++) {
            // Sloturile 0-8 sunt bara de jos, ca in joc.
            int col = i % 9;
            int row = i < 9 ? 3 : i / 9 - 1;
            int sx = gx + col * size;
            int sy = gy + row * size + (i < 9 ? 3 : 0);
            p.box(sx, sy, size, size, Paint.FIELD, Paint.EDGE);
            Slot s = items[i];
            if (s == null) continue;
            p.g.pose().pushMatrix();
            p.g.pose().translate(sx + 1, sy + 1);
            p.g.pose().scale(0.75f, 0.75f);
            if (s.stack() != null) p.g.item(s.stack(), 0, 0);
            else Ui.image(p.g, s.texture(), 0, 0, 16, 16, 16, 16);
            p.g.pose().popMatrix();
            if (s.count() > 1) {
                String n = String.valueOf(s.count());
                p.g.text(p.font, n, sx + size - p.font.width(n), sy + size - 8, Ui.WHITE);
            }
            String label = s.name() + (s.count() > 1 ? " x" + s.count() : "");
            if (p.over(sx, sy, size, size)) p.tip = label;
            p.hit(sx, sy, size, size, label, (e, twice) -> { });
        }

        Minecraft mc = Minecraft.getInstance();
        String me = mc.getUser().getName();
        boolean here = mc.player != null && log.names().contains(me) && !me.equals(selected);
        int by = gy + 4 * size + 9;
        int bw = (w - 6) / 3;
        p.button("Creative", null, x, by, bw, 14, Paint.EDGE, ready, () -> run("gamemode creative {}"));
        p.button("Survival", null, x + bw + 3, by, bw, 14, Paint.EDGE, ready, () -> run("gamemode survival {}"));
        p.button("Adu la mine", null, x + 2 * bw + 6, by, bw, 14, Paint.BLUE, ready && here, () -> run("tp {} " + me));
        p.button("Dă OP", null, x, by + 17, bw, 14, Ui.GOLD, ready, () -> ask("Dai drepturi de operator lui " + selected + "?", "Dă OP", () -> run("op {}")));
        p.button("Scoate OP", null, x + bw + 3, by + 17, bw, 14, Paint.EDGE, ready, () -> run("deop {}"));
        p.button("Vindecă", null, x + 2 * bw + 6, by + 17, bw, 14, Ui.GREEN, ready, () -> run("effect give {} minecraft:instant_health 1 10"));
        p.button("Kick", null, x, by + 34, bw, 14, Ui.RED, ready, () -> prompt("Motiv pentru kick (poate fi gol)", "Kick", "", why -> run("kick {} " + why)));
        p.button("Ban", null, x + bw + 3, by + 34, bw, 14, Ui.RED, ready, () -> prompt("Motiv pentru ban (poate fi gol)", "Ban", "", why -> run("ban {} " + why)));
    }

    private static void meter(Paint p, int x, int y, int w, double k, int color, String label) {
        p.g.fill(x, y, x + w, y + 11, Paint.FIELD);
        p.g.fill(x, y, x + (int) (w * Math.clamp(k, 0, 1)), y + 11, color & 0xFFFFFF | 0x68000000);
        p.text(label, x + 3, y + 2, w - 6, Ui.WHITE);
    }

    private static double number(Map<String, String> d, String key, double fallback) {
        try {
            return Double.parseDouble(d.getOrDefault(key, "").replaceAll("[fdbs]$", ""));
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static String shown(Map<String, String> d, String key) {
        double v = number(d, key, -1);
        return v < 0 ? "-" : String.valueOf(Math.round(v));
    }

    private static Identifier texture(Identifier id) {
        for (String path : new String[] {"item/" + id.getPath(), "block/" + id.getPath(), "block/" + id.getPath() + "_side", "block/" + id.getPath() + "_front"}) {
            Identifier t = Identifier.fromNamespaceAndPath(id.getNamespace(), "textures/" + path + ".png");
            if (Minecraft.getInstance().getResourceManager().getResource(t).isPresent()) return t;
        }
        return Ui.gui("icons/armor");
    }

    private void inventory(String snbt) {
        boolean world = Minecraft.getInstance().level != null;
        if (snbt.equals(parsed) && world == inWorld) return;
        parsed = snbt;
        inWorld = world;
        items = new Slot[36];
        if (snbt.isEmpty()) return;
        try {
            for (var t : TagParser.parseCompoundFully("{a:" + snbt + "}").getListOrEmpty("a")) {
                if (!(t instanceof CompoundTag c)) continue;
                int slot = c.getIntOr("Slot", -1);
                Identifier id = Identifier.tryParse(c.getStringOr("id", ""));
                if (slot < 0 || slot >= 36 || id == null) continue;
                var item = BuiltInRegistries.ITEM.getValue(id);
                int count = Math.clamp(c.getIntOr("count", c.getIntOr("Count", 1)), 1, 99);
                items[slot] = new Slot(world ? new ItemStack(item, count) : null, texture(id), Component.translatable(item.getDescriptionId()).getString(), count);
            }
        } catch (Exception e) {
            MayaCraftClient.LOG.warn("Inventar necitit", e);
            Desk.toast("Inventarul nu a putut fi citit.", true);
        }
    }
}
