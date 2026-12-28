package ro.mayacraft.client.desk;

import static ro.mayacraft.client.core.Lang.t;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.FormattedCharSequence;
import ro.mayacraft.client.Host;
import ro.mayacraft.client.MayaCraftClient;
import ro.mayacraft.client.core.Ansi;
import ro.mayacraft.client.core.Lang;
import ro.mayacraft.client.core.Module;
import ro.mayacraft.client.core.PanelClient;
import ro.mayacraft.client.core.PanelSocket;
import ro.mayacraft.client.core.PlayerLog;
import ro.mayacraft.client.ui.HostScreen;
import ro.mayacraft.client.ui.Ui;

/** Consola live: cautare, completare cu Tab, istoric, grafice CPU si RAM. */
final class ConsoleWindow extends Window implements PanelSocket.Listener {
    private static final int MAX_LINES = 600;
    private static final int MAX_SHOWN = 2000;
    private static final int LINE = 9;
    private static final int SAMPLES = 60;
    private static final List<String> COMMANDS = List.of("advancement", "attribute", "ban", "ban-ip", "banlist", "clear", "clone", "damage", "data", "deop", "difficulty", "effect",
            "enchant", "execute", "experience", "fill", "forceload", "gamemode", "gamerule", "give", "help", "item", "kick", "kill", "list", "locate", "loot", "msg", "op", "pardon",
            "particle", "place", "playsound", "plugins", "reload", "ride", "save-all", "save-off", "save-on", "say", "scoreboard", "seed", "setblock", "setidletimeout", "setworldspawn",
            "spawnpoint", "spectate", "spreadplayers", "stop", "stopsound", "summon", "tag", "team", "teleport", "tell", "tellraw", "tick", "time", "title", "tp", "tps", "transfer",
            "version", "weather", "whitelist", "worldborder", "xp");

    private record Row(FormattedCharSequence text, String source) {}

    private final Deque<String> raw = new ArrayDeque<>();
    private final List<Row> rows = new ArrayList<>();
    private final Deque<PanelClient.Stats> samples = new ArrayDeque<>();
    private final List<String> history = new ArrayList<>();
    private final PlayerLog log = new PlayerLog();
    private final PanelSocket socket;
    private final Field input = new Field("Scrie o comandă; Tab completează", 1000, s -> { }, this::send);
    private final Field search = new Field("Caută", 100, s -> wrapWidth = 0, null);
    private int historyAt;
    private String error = "Mă conectez la consolă...";
    private String state = "";
    private int scroll;
    private int visible = 1;
    private int wrapWidth;
    private boolean streamer;
    private String tabBase;
    private String tabLast = "";
    private int tabAt;

    ConsoleWindow(PanelClient client, PanelClient.Server server) {
        super(client, server, "item/command_block_minecart");
        PanelClient.Stats st = Host.stats(server.id());
        if (st != null) state = st.state();
        focus(input);
        socket = new PanelSocket(client, server.id(), this);
    }

    @Override
    String title() {
        return t("Consolă: {0}", server.name());
    }

    @Override
    void dispose() {
        socket.close();
    }

    private static void onGame(Runnable r) {
        Minecraft.getInstance().execute(r);
    }

    @Override
    public void line(String text) {
        onGame(() -> {
            log.line(text);
            raw.add(text.length() > MAX_SHOWN ? text.substring(0, MAX_SHOWN) : text);
            if (raw.size() > MAX_LINES) {
                for (int i = 0; i < MAX_LINES / 4; i++) raw.removeFirst();
                wrapWidth = 0;
            } else if (wrapWidth > 0) {
                int before = rows.size();
                wrap(raw.getLast());
                if (scroll > 0) scroll += rows.size() - before;
            }
        });
    }

    @Override
    public void stats(PanelClient.Stats s) {
        onGame(() -> {
            state = s.state();
            samples.add(s);
            if (samples.size() > SAMPLES) samples.removeFirst();
        });
    }

    @Override
    public void status(String s) {
        onGame(() -> state = s);
    }

    @Override
    public void link(String why) {
        onGame(() -> {
            // Dupa fiecare conectare panelul retrimite jurnalul de la inceput.
            if (why == null) {
                raw.clear();
                rows.clear();
                log.clear();
                scroll = 0;
            }
            error = why == null ? "" : why;
        });
    }

    private void wrap(String text) {
        // Pe stream nu aratam adresele IP ale jucatorilor.
        if (streamer) text = text.replaceAll("\\b\\d{1,3}(\\.\\d{1,3}){3}\\b|(?i)\\b([0-9a-f]{1,4}:){4,7}[0-9a-f]{0,4}\\b", "***");
        String plain = Ansi.plain(text);
        if (!plain.toLowerCase(Locale.ROOT).contains(search.get().strip().toLowerCase(Locale.ROOT))) return;
        MutableComponent c = Component.empty();
        for (Ansi.Run r : Ansi.parse(text)) c.append(Component.literal(r.text()).withColor(r.rgb()));
        for (FormattedCharSequence l : Minecraft.getInstance().font.split(c, wrapWidth)) rows.add(new Row(l, plain));
    }

    private void send() {
        String text = input.get().strip();
        if (text.startsWith("/")) text = text.substring(1);
        if (text.isEmpty() || !error.isEmpty()) return;
        socket.command(text);
        history.add(text);
        historyAt = history.size();
        input.box.setValue("");
        scroll = 0;
    }

    /** Ce se potriveste cu ultimul cuvant: comenzi la inceput, apoi jucatorii de pe server. */
    private List<String> matches(String typed) {
        String text = typed.startsWith("/") ? typed.substring(1) : typed;
        int space = text.lastIndexOf(' ');
        String last = text.substring(space + 1).toLowerCase(Locale.ROOT);
        Collection<String> from = space < 0 ? COMMANDS : log.names();
        return typed.isEmpty() ? List.of() : from.stream().filter(s -> s.toLowerCase(Locale.ROOT).startsWith(last) && s.length() > last.length()).toList();
    }

    private String base() {
        // Dupa primul Tab, urmatoarele trec prin aceleasi variante.
        if (tabBase != null && input.get().equals(tabLast)) return tabBase;
        tabBase = null;
        return input.get();
    }

    private void complete(String word) {
        tabBase = base();
        String text = tabBase.startsWith("/") ? tabBase.substring(1) : tabBase;
        tabLast = text.substring(0, text.lastIndexOf(' ') + 1) + word;
        input.box.setValue(tabLast);
        focus(input);
    }

    @Override
    boolean key(KeyEvent e) {
        if (e.hasControlDownWithQuirk() && e.shortcutKey() == 'f') {
            focus(search);
            return true;
        }
        if (!typingIn(input)) return false;
        if (e.key() == InputConstants.KEY_TAB) {
            List<String> all = matches(base());
            tabAt = tabBase == null ? 0 : tabAt + 1;
            if (!all.isEmpty()) complete(all.get(tabAt % all.size()));
            return true;
        }
        if ((e.key() == InputConstants.KEY_UP || e.key() == InputConstants.KEY_DOWN) && !history.isEmpty()) {
            historyAt = Math.clamp(historyAt + (e.key() == InputConstants.KEY_UP ? -1 : 1), 0, history.size());
            input.box.setValue(historyAt == history.size() ? "" : history.get(historyAt));
            return true;
        }
        return false;
    }

    @Override
    boolean writes() {
        return true;
    }

    @Override
    void typed(String s) {
        focus(input);
        input.box.insertText(s);
    }

    @Override
    void wheel(int d) {
        scroll = Math.clamp(scroll + d * 3, 0, Math.max(0, rows.size() - visible));
    }

    @Override
    void body(Paint p, int x, int y, int w, int h) {
        boolean stopped = state.equals("offline");
        if (stopped) p.button(t("Pornește"), "power_on", x, y, 92, 18, Ui.GREEN, true, () -> Desk.power(server, PanelClient.Power.START));
        else p.button(t("Oprește"), "power_off", x, y, 92, 18, Ui.RED, !state.isEmpty(), () -> Desk.power(server, PanelClient.Power.STOP));
        p.tool("restart", t("Repornește"), x + 94, y, 18, !stopped, () -> Desk.power(server, PanelClient.Power.RESTART));
        p.text(t(HostScreen.stateText(state)), x + 116, y + 5, 74, HostScreen.dot(state));
        boolean listed = Host.isMinecraft(server);
        p.tool("folder", t("Fișiere"), x + w - 18, y, 18, true, () -> Desk.files(server));
        p.tool("item/totem_of_undying", t("Jucători"), x + w - 37, y, 18, listed, () -> Desk.players(server));
        p.tool("item/bundle", t("Magazin"), x + w - 56, y, 18, listed, () -> Desk.shop(server));
        p.tool(listed ? "on" : "off", listed ? t("Apare la Multiplayer") : t("Nu apare la Multiplayer"), x + w - 75, y, 18, true, () -> Host.show(server, !listed));
        int sx = x + 192;
        if (x + w - 78 - sx > 40) search.draw(p, this, sx, y + 1, x + w - 78 - sx, 16);

        int top = y + 21;
        int bottom = y + h - 33;
        boolean hide = MayaCraftClient.config().on(Module.STREAMER);
        if (wrapWidth != w - 10 || streamer != hide) {
            wrapWidth = w - 10;
            streamer = hide;
            rows.clear();
            raw.forEach(this::wrap);
        }
        p.g.fill(x, top, x + w, bottom, 0xFF08080A);
        visible = Math.max(1, (bottom - top - 4) / LINE);
        scroll = Math.clamp(scroll, 0, Math.max(0, rows.size() - visible));
        int end = rows.size() - scroll;
        int start = Math.max(0, end - visible);
        for (int i = start; i < end; i++) {
            Row r = rows.get(i);
            int ry = top + 3 + (i - start) * LINE;
            if (p.over(x, ry, w, LINE)) p.g.fill(x, ry - 1, x + w, ry + LINE - 1, 0x18FFFFFF);
            p.g.text(p.font, r.text(), x + 3, ry, 0xFF000000 | Ansi.PLAIN, false);
            p.hit(x, ry, w, LINE, "Rând " + i, (e, twice) -> {
                focus(input);
                if (!e.isRightMouse()) return;
                Minecraft.getInstance().keyboardHandler.setClipboard(r.source());
                Desk.toast(t("Rândul a fost copiat"), false);
            });
        }
        p.scrollbar(x + w - 3, top, bottom - top, start, visible, rows.size());
        if (!error.isEmpty()) p.text(Lang.error(error), x + 4, bottom - 11, w - 8, Ui.RED);
        input.draw(p, this, x, y + h - 31, w, 15);
        if (typingIn(input) && p.live) suggestions(p, x, bottom, w);
        footer(p, x, y + h - 13, w);
    }

    private void suggestions(Paint p, int x, int bottom, int w) {
        int at = x + 2;
        for (String s : matches(base())) {
            int sw = p.font.width(s) + 8;
            if (at + sw > x + w) break;
            boolean hot = p.over(at, bottom - 13, sw, 12);
            p.box(at, bottom - 13, sw, 12, Paint.BAR, hot || input.get().endsWith(s) ? Ui.GOLD : Paint.EDGE);
            p.g.text(p.font, s, at + 4, bottom - 11, 0xFF7FE3F0, false);
            p.hit(at, bottom - 13, sw, 12, "Completează " + s, (e, twice) -> complete(s));
            at += sw + 2;
        }
    }

    private void footer(Paint p, int x, int y, int w) {
        PanelClient.Stats last = samples.peekLast();
        double cpuTop = 100;
        double memTop = server.memoryMb() * 1048576.0;
        for (PanelClient.Stats s : samples) {
            cpuTop = Math.max(cpuTop, s.cpu());
            memTop = Math.max(memTop, s.memoryBytes());
        }
        int gw = Math.min(110, w / 3);
        graph(p, x + w - gw, y, gw, Ui.GREEN, memTop, false, last == null ? "RAM" : String.format(Locale.ROOT, "RAM %.1f", last.memoryBytes() / 1073741824.0)
                + (server.memoryMb() > 0 ? String.format(Locale.ROOT, "/%.0f GB", server.memoryMb() / 1024.0) : " GB"));
        graph(p, x + w - 2 * gw - 4, y, gw, Ui.GOLD, cpuTop, true, last == null ? "CPU" : String.format(Locale.ROOT, "CPU %.0f%%", last.cpu()));
        String up = last == null || last.uptimeMs() < 60_000 ? "" : t("Pornit de {0}", (last.uptimeMs() / 3_600_000 > 0 ? last.uptimeMs() / 3_600_000 + "h " : "") + last.uptimeMs() / 60_000 % 60 + "m");
        p.text(up.isEmpty() ? streamer ? "" : server.address() : up, x + 1, y + 3, w - 2 * gw - 10, Paint.DIM);
    }

    private void graph(Paint p, int x, int y, int w, int color, double max, boolean cpu, String label) {
        int h = 13;
        p.g.fill(x, y, x + w, y + h, 0xFF08080A);
        int i = SAMPLES - samples.size();
        for (PanelClient.Stats s : samples) {
            double v = max <= 0 ? 0 : (cpu ? s.cpu() : s.memoryBytes()) / max;
            int bar = (int) Math.round(Math.clamp(v, 0, 1) * h);
            p.g.fill(x + i * w / SAMPLES, y + h - bar, x + (i + 1) * w / SAMPLES, y + h, color & 0xFFFFFF | 0x58000000);
            i++;
        }
        p.text(label, x + 3, y + 3, w - 6, Ui.WHITE);
    }
}
