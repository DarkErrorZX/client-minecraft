package ro.mayacraft.client.ui;

import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import ro.mayacraft.client.MayaCraftClient;
import ro.mayacraft.client.PanelStore;
import ro.mayacraft.client.ServerStatus;
import ro.mayacraft.client.core.PanelClient;

/** Serverele din panelul Pterodactyl: stare, pornire, oprire, intrare directa. */
public final class HostScreen extends MayaScreen {
    private static final int ROW = 34;
    private PanelClient client;
    private List<PanelClient.Server> servers = List.of();
    private final Map<String, PanelClient.Stats> stats = new ConcurrentHashMap<>();
    private EditBox url;
    private EditBox key;
    private String message = "";
    private boolean failed;
    private boolean busy;
    private boolean started;
    private int page;
    private int ticks;

    public HostScreen(Screen parent) {
        super("Hostul meu", parent);
    }

    private interface Job<T> {
        T run() throws IOException, InterruptedException;
    }

    private interface Done<T> {
        void accept(T value);
    }

    /** Ruleaza pe alt fir si revine pe firul jocului, doar daca ecranul este inca deschis. */
    private <T> void async(Job<T> job, Done<T> done) {
        Thread.ofVirtual().start(() -> {
            T value = null;
            String error = null;
            try {
                value = job.run();
            } catch (PanelClient.PanelException e) {
                error = e.getMessage();
            } catch (Exception e) {
                error = "Nu mă pot conecta la panel.";
            }
            T v = value;
            String err = error;
            minecraft.execute(() -> {
                if (minecraft.screen != this) return;
                busy = false;
                if (err != null) say(err, true);
                else done.accept(v);
            });
        });
    }

    private void say(String text, boolean error) {
        message = text;
        failed = error;
    }

    @Override
    protected void init() {
        layout(400, 220);
        if (!started) {
            started = true;
            PanelStore.Login saved = PanelStore.load();
            if (saved != null) login(saved, false);
        }
        if (client == null) form();
        else list();
    }

    private void form() {
        String oldUrl = url == null ? "" : url.getValue();
        String oldKey = key == null ? "" : key.getValue();
        url = new EditBox(font, px + 10, py + 44, pw - 20, 20, Component.literal("Adresa panelului"));
        url.setMaxLength(255);
        url.setHint(Component.literal("https://panel.mayacraft.biz"));
        url.setValue(oldUrl);
        key = new EditBox(font, px + 10, py + 84, pw - 20, 20, Component.literal("Cheia API"));
        key.setMaxLength(255);
        key.setHint(Component.literal("ptlc_..."));
        key.setValue(oldKey);
        // Cheia nu apare pe ecran, ca sa nu fie vazuta pe stream sau in capturi.
        key.addFormatter((text, offset) -> Component.literal("*".repeat(text.length())).getVisualOrderText());
        addRenderableWidget(url);
        addRenderableWidget(key);
        addRenderableWidget(new MayaButton(px + pw / 2 - 70, py + ph - 28, 140, 20, "Conectează", "host", MayaButton.Style.DARK,
                () -> login(new PanelStore.Login(url.getValue().strip(), key.getValue().strip()), true)));
    }

    private void login(PanelStore.Login login, boolean save) {
        if (busy) return;
        PanelClient c;
        try {
            c = new PanelClient(login.url(), login.key());
        } catch (IOException e) {
            say(e.getMessage(), true);
            return;
        }
        busy = true;
        say("Se conectează...", false);
        async(c::servers, list -> {
            client = c;
            servers = list;
            say(list.isEmpty() ? "Contul nu are servere." : "", false);
            if (save) {
                try {
                    PanelStore.save(login);
                } catch (IOException e) {
                    say("Conectat, dar nu am putut salva datele.", true);
                }
            }
            page = 0;
            refreshStats();
            rebuildWidgets();
        });
    }

    private int perPage() {
        return Math.max(1, (ph - 66) / ROW);
    }

    private List<PanelClient.Server> visible() {
        int from = Math.min(page * perPage(), servers.size());
        return servers.subList(from, Math.min(from + perPage(), servers.size()));
    }

    private void list() {
        page = Math.clamp(page, 0, Math.max(0, (servers.size() - 1) / perPage()));
        int y = py + 28;
        for (PanelClient.Server s : visible()) {
            int bx = px + pw - 12 - 4 * 24;
            addRenderableWidget(new MayaButton(bx, y + 5, 22, 22, "Pornește " + s.name(), "start", MayaButton.Style.ICON, () -> power(s, PanelClient.Power.START)));
            addRenderableWidget(new MayaButton(bx + 24, y + 5, 22, 22, "Repornește " + s.name(), "restart", MayaButton.Style.ICON, () -> power(s, PanelClient.Power.RESTART)));
            addRenderableWidget(new MayaButton(bx + 48, y + 5, 22, 22, "Oprește " + s.name(), "stop", MayaButton.Style.ICON, () -> power(s, PanelClient.Power.STOP)));
            MayaButton join = new MayaButton(bx + 72, y + 5, 22, 22, "Intră pe " + s.name(), "play", MayaButton.Style.ICON, () -> join(s));
            join.active = !s.address().isEmpty() && minecraft.level == null;
            addRenderableWidget(join);
            y += ROW;
        }
        addRenderableWidget(new MayaButton(px + 10, py + ph - 26, 100, 20, "Deconectează", "quit", MayaButton.Style.DARK, this::logout));
        if (servers.size() > perPage()) {
            addRenderableWidget(new MayaButton(px + pw - 110, py + ph - 26, 100, 20, "Mai multe", null, MayaButton.Style.DARK, () -> {
                page = (page + 1) * perPage() >= servers.size() ? 0 : page + 1;
                refreshStats();
                rebuildWidgets();
            }));
        }
    }

    private void join(PanelClient.Server s) {
        var c = MayaCraftClient.config();
        if (c.serverAddress.isBlank()) {
            c.serverAddress = s.address();
            MayaCraftClient.saveConfig();
        }
        ServerStatus.connect(parent, s.name(), s.address());
    }

    private void power(PanelClient.Server s, PanelClient.Power p) {
        if (busy) return;
        busy = true;
        PanelClient c = client;
        say("Trimit comanda...", false);
        async(() -> {
            c.power(s.id(), p);
            return true;
        }, ok -> {
            say("Comandă trimisă către " + s.name() + ".", false);
            refreshStats();
        });
    }

    private void logout() {
        try {
            PanelStore.clear();
        } catch (IOException e) {
            say("Nu am putut șterge datele salvate.", true);
            return;
        }
        client = null;
        servers = List.of();
        stats.clear();
        say("", false);
        rebuildWidgets();
    }

    private void refreshStats() {
        PanelClient c = client;
        for (PanelClient.Server s : List.copyOf(visible())) {
            Thread.ofVirtual().start(() -> {
                try {
                    stats.put(s.id(), c.stats(s.id()));
                } catch (Exception e) {
                    stats.remove(s.id());
                }
            });
        }
    }

    @Override
    public void tick() {
        if (client != null && ++ticks % 100 == 0) refreshStats();
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        super.render(g, mouseX, mouseY, delta);
        int color = failed ? Ui.RED : Ui.GREEN;
        if (client == null) {
            g.drawString(font, "Adresa panelului Pterodactyl", px + 10, py + 32, Ui.MUTED);
            g.drawString(font, "Cheia API a contului (Account > API Credentials)", px + 10, py + 72, Ui.MUTED);
            int y = py + 112;
            for (var line : font.split(Component.literal("Cheia rămâne doar pe calculatorul tău. Nu o da nimănui."), pw - 20)) {
                g.drawString(font, line, px + 10, y, Ui.MUTED);
                y += 10;
            }
            g.drawString(font, Ui.fit(font, message, pw - 20), px + 10, y + 4, color);
            return;
        }
        int y = py + 28;
        for (PanelClient.Server s : visible()) {
            PanelClient.Stats st = stats.get(s.id());
            String state = st == null ? "" : st.state();
            int dot = switch (state) {
                case "running" -> Ui.GREEN;
                case "starting", "stopping" -> Ui.GOLD;
                case "offline" -> Ui.RED;
                default -> Ui.MUTED;
            };
            int tw = pw - 150;
            Ui.icon(g, "server", px + 10, y + 6, 20);
            g.fill(px + 26, y + 21, px + 32, y + 27, 0xFF0A0E16);
            g.fill(px + 27, y + 22, px + 31, y + 26, dot);
            g.drawString(font, Ui.fit(font, s.name(), tw), px + 36, y + 6, Ui.WHITE);
            String info = st == null ? "Se citește starea..." : switch (state) {
                case "running" -> String.format(Locale.ROOT, "Pornit  CPU %.0f%%  RAM %.1f GB", st.cpu(), st.memoryBytes() / 1073741824.0);
                case "starting" -> "Pornește...";
                case "stopping" -> "Se oprește...";
                default -> "Oprit";
            };
            g.drawString(font, Ui.fit(font, info, tw), px + 36, y + 17, Ui.MUTED);
            g.fill(px + 10, y + ROW - 2, px + pw - 10, y + ROW - 1, 0x30FFFFFF);
            y += ROW;
        }
        g.drawString(font, Ui.fit(font, message, pw - 20), px + 10, py + ph - 37, color);
    }
}
