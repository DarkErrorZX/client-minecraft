package ro.mayacraft.client.ui;

import static ro.mayacraft.client.core.Lang.t;

import java.io.IOException;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import ro.mayacraft.client.Host;
import ro.mayacraft.client.MayaCraftClient;
import ro.mayacraft.client.PanelStore;
import ro.mayacraft.client.core.Lang;
import ro.mayacraft.client.core.PanelClient;
import ro.mayacraft.client.desk.Desk;

/** Serverele din panelul Pterodactyl: stare, pornire, oprire, consola, intrare directa. */
public final class HostScreen extends MayaScreen {
    private static final int ROW = 34;
    private EditBox url;
    private EditBox key;
    private String message = "";
    private boolean failed;
    private boolean busy;
    private boolean all;
    private int page;
    private List<PanelClient.Server> shown = List.of();

    public HostScreen(Screen parent) {
        super("Hostul meu", parent);
    }

    public static int dot(String state) {
        return switch (state) {
            case "running" -> Ui.GREEN;
            case "starting", "stopping" -> Ui.GOLD;
            case "offline" -> Ui.RED;
            default -> Ui.MUTED;
        };
    }

    public static String stateText(String state) {
        return switch (state) {
            case "running" -> "Pornit";
            case "starting" -> "Pornește...";
            case "stopping" -> "Se oprește...";
            case "offline" -> "Oprit";
            default -> "...";
        };
    }

    /** Randul din Multiplayer: iconita de host pe imaginea serverului si starea dupa nume. */
    public static void badge(GuiGraphicsExtractor g, net.minecraft.client.gui.Font font, PanelClient.Server s, int x, int y, int w, String name) {
        PanelClient.Stats st = Host.stats(s.id());
        String state = st == null ? "" : st.state();
        g.fill(x + 18, y + 18, x + 32, y + 32, 0xD0080B12);
        Ui.icon(g, "host", x + 19, y + 19, 12);
        if (state.isEmpty()) return;
        String text = state.equals("offline") ? t("Oprit: intră ca să-l pornești") : t(stateText(state));
        int tx = x + 35 + font.width(name) + 10;
        int room = x + w - 70 - tx;
        if (room < 20) return;
        g.fill(tx - 6, y + 3, tx - 2, y + 7, dot(state));
        g.text(font, Ui.fit(font, text, room), tx, y + 1, dot(state));
    }

    private void say(String text, boolean error) {
        message = text;
        failed = error;
    }

    @Override
    protected void init() {
        layout(420, 220);
        shown = Host.servers();
        if (Host.client() == null) form();
        else list();
    }

    private void form() {
        String oldUrl = url == null ? MayaCraftClient.setting("panel") : url.getValue();
        String oldKey = key == null ? "" : key.getValue();
        url = new EditBox(font, px + 10, py + 44, pw - 20, 20, Component.literal(t("Adresa panelului")));
        url.setMaxLength(255);
        url.setHint(Component.literal("https://panel.mayacraft.biz"));
        url.setValue(oldUrl);
        key = new EditBox(font, px + 10, py + 84, pw - 20, 20, Component.literal(t("Cheia API")));
        key.setMaxLength(255);
        key.setHint(Component.literal("ptlc_..."));
        key.setValue(oldKey);
        // Cheia nu apare pe ecran, ca sa nu fie vazuta pe stream sau in capturi.
        key.addFormatter((text, offset) -> Component.literal("*".repeat(text.length())).getVisualOrderText());
        addRenderableWidget(url);
        addRenderableWidget(key);
        int bw = (pw - 26) / 2;
        addRenderableWidget(new MayaButton(px + 10, py + ph - 28, bw, 20, "Fă o cheie", "keystrokes", MayaButton.Style.DARK, this::openKeys));
        addRenderableWidget(new MayaButton(px + 16 + bw, py + ph - 28, bw, 20, "Conectează", "host", MayaButton.Style.DARK, this::login));
    }

    private void openKeys() {
        try {
            ConfirmLinkScreen.confirmLinkNow(this, new PanelClient(url.getValue(), "x").keysPage());
        } catch (IOException e) {
            say("Scrie întâi adresa panelului.", true);
        }
    }

    private void login() {
        if (busy) return;
        busy = true;
        say("Se conectează...", false);
        Host.login(new PanelStore.Login(url.getValue().strip(), key.getValue().strip()), true, why -> {
            busy = false;
            if (Host.client() == null) {
                say(why, true);
                return;
            }
            key = null;
            Host.refreshStats(true);
            long n = Host.servers().stream().filter(Host::isMinecraft).count();
            if (why != null) say(why, true);
            else say(n == 0 ? "Nu am găsit servere Minecraft în cont." : "Gata! Serverele Minecraft sunt acum și la Multiplayer.", false);
            if (minecraft.gui.screen() == this) rebuildWidgets();
        });
    }

    private List<PanelClient.Server> chosen() {
        return all ? shown : shown.stream().filter(Host::isMinecraft).toList();
    }

    private int perPage() {
        return Math.max(1, (ph - 66) / ROW);
    }

    private List<PanelClient.Server> visible() {
        List<PanelClient.Server> list = chosen();
        int from = Math.min(page * perPage(), list.size());
        return list.subList(from, Math.min(from + perPage(), list.size()));
    }

    private void list() {
        int total = chosen().size();
        page = Math.clamp(page, 0, Math.max(0, (total - 1) / perPage()));
        int y = py + 28;
        for (PanelClient.Server s : visible()) {
            int bx = px + pw - 12 - 7 * 24;
            row(bx, y, t("Consola {0}", s.name()), "console", s, () -> Desk.open(this, s));
            row(bx + 24, y, t("Fișiere: {0}", s.name()), "folder", s, () -> Desk.openFiles(this, s));
            row(bx + 48, y, t("Magazin: {0}", s.name()), "item/bundle", s, () -> Desk.openShop(this, s)).active = Host.isMinecraft(s);
            row(bx + 72, y, t("Pornește {0}", s.name()), "start", s, () -> power(s, PanelClient.Power.START));
            row(bx + 96, y, t("Repornește {0}", s.name()), "restart", s, () -> power(s, PanelClient.Power.RESTART));
            row(bx + 120, y, t("Oprește {0}", s.name()), "stop", s, () -> power(s, PanelClient.Power.STOP));
            row(bx + 144, y, t("Intră pe {0}", s.name()), "play", s, () -> Host.join(parent, s)).active = Host.isMinecraft(s) && !s.address().isEmpty() && minecraft.level == null;
            y += ROW;
        }
        addRenderableWidget(new MayaButton(px + 10, py + ph - 26, 112, 20, "Deconectează", "quit", MayaButton.Style.DARK, this::logout));
        int others = shown.size() - (int) shown.stream().filter(Host::isMinecraft).count();
        if (others > 0) {
            addRenderableWidget(new MayaButton(px + 126, py + ph - 26, 130, 20, all ? "Doar Minecraft" : t("Arată toate ({0})", shown.size()), null, MayaButton.Style.DARK, () -> {
                all = !all;
                page = 0;
                rebuildWidgets();
            }));
        }
        if (total > perPage()) {
            addRenderableWidget(new MayaButton(px + pw - 110, py + ph - 26, 100, 20, "Mai multe", null, MayaButton.Style.DARK, () -> {
                page = (page + 1) * perPage() >= total ? 0 : page + 1;
                rebuildWidgets();
            }));
        }
    }

    private MayaButton row(int x, int y, String what, String icon, PanelClient.Server s, Runnable action) {
        return addRenderableWidget(new MayaButton(x, y + 5, 22, 22, what, icon, MayaButton.Style.ICON, action));
    }

    private void power(PanelClient.Server s, PanelClient.Power p) {
        if (busy) return;
        busy = true;
        PanelClient c = Host.client();
        say("Trimit comanda...", false);
        Host.async(() -> {
            c.power(s.id(), p);
            return true;
        }, ok -> {
            busy = false;
            say(t("Comandă trimisă către {0}.", s.name()), false);
            Host.refreshStats(true);
        }, why -> {
            busy = false;
            say(why, true);
        });
    }

    private void logout() {
        if (Desk.dirty()) {
            say("Ai fișiere nesalvate în Birou.", true);
            return;
        }
        try {
            Host.logout();
        } catch (IOException e) {
            say("Nu am putut șterge datele salvate.", true);
            return;
        }
        say("", false);
        rebuildWidgets();
    }

    @Override
    public void tick() {
        Host.refresh();
        Host.refreshStats(false);
        if (shown != Host.servers()) rebuildWidgets();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        int mouseX = g.mouseX();
        int mouseY = g.mouseY();
        super.extractRenderState(g);
        int color = failed ? Ui.RED : Ui.GREEN;
        if (Host.client() == null) {
            g.text(font, t("Adresa panelului Pterodactyl"), px + 10, py + 32, Ui.MUTED);
            g.text(font, t("Cheia API a contului (Account > API Credentials)"), px + 10, py + 72, Ui.MUTED);
            int y = py + 112;
            for (var line : font.split(Component.literal(t("Serverele tale Minecraft apar apoi singure la Multiplayer. Cheia rămâne doar pe calculatorul tău. Nu o da nimănui.")), pw - 20)) {
                g.text(font, line, px + 10, y, Ui.MUTED);
                y += 10;
            }
            g.text(font, Ui.fit(font, Lang.error(message), pw - 20), px + 10, y + 4, color);
            return;
        }
        int y = py + 28;
        for (PanelClient.Server s : visible()) {
            PanelClient.Stats st = Host.stats(s.id());
            int tw = pw - 224;
            Ui.icon(g, Host.isMinecraft(s) ? "singleplayer" : "server", px + 10, y + 6, 20);
            g.fill(px + 26, y + 21, px + 32, y + 27, 0xFF0A0E16);
            g.fill(px + 27, y + 22, px + 31, y + 26, dot(st == null ? "" : st.state()));
            g.text(font, Ui.fit(font, s.name(), tw), px + 36, y + 6, Ui.WHITE);
            String info = s.suspended() ? t("Suspendat") : st == null ? t("Se citește starea...") : t(stateText(st.state()));
            if (st != null && st.state().equals("running")) info += String.format(Locale.ROOT, "  CPU %.0f%%  RAM %.1f GB", st.cpu(), st.memoryBytes() / 1073741824.0);
            g.text(font, Ui.fit(font, info, tw), px + 36, y + 17, Ui.MUTED);
            g.fill(px + 10, y + ROW - 2, px + pw - 10, y + ROW - 1, 0x30FFFFFF);
            y += ROW;
        }
        g.text(font, Ui.fit(font, Lang.error(message), pw - 20), px + 10, py + ph - 37, color);
    }
}
