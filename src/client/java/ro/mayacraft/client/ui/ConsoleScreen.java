package ro.mayacraft.client.ui;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.FormattedCharSequence;
import ro.mayacraft.client.Host;
import ro.mayacraft.client.MayaCraftClient;
import ro.mayacraft.client.core.Ansi;
import ro.mayacraft.client.core.Module;
import ro.mayacraft.client.core.PanelClient;
import ro.mayacraft.client.core.PanelSocket;

/** Un server din host: consola live, comenzi, grafice CPU si RAM, pornire si oprire. */
public final class ConsoleScreen extends MayaScreen implements PanelSocket.Listener {
    private static final int MAX_LINES = 600;
    private static final int LINE = 9;
    private static final int SAMPLES = 60;
    private final PanelClient.Server server;
    private final Deque<String> raw = new ArrayDeque<>();
    private final List<FormattedCharSequence> lines = new ArrayList<>();
    private final Deque<PanelClient.Stats> samples = new ArrayDeque<>();
    private final List<String> history = new ArrayList<>();
    private int historyAt;
    private PanelSocket socket;
    private EditBox input;
    private String error = "Mă conectez la consolă...";
    private String state = "";
    private int scroll;
    private int top;
    private int bottom;

    public ConsoleScreen(Screen parent, PanelClient.Server server) {
        super(server.name(), parent);
        this.server = server;
        PanelClient.Stats st = Host.stats(server.id());
        if (st != null) state = st.state();
    }

    @Override
    protected void init() {
        layout(520, 300);
        if (socket == null) socket = new PanelSocket(Host.client(), server.id(), this);
        top = py + 60;
        bottom = py + ph - 32;
        String typed = input == null ? "" : input.getValue();
        input = new EditBox(font, px + 10, py + ph - 26, pw - 20, 18, Component.literal("Comandă"));
        input.setMaxLength(1000);
        input.setHint(Component.literal("Scrie o comandă și apasă Enter"));
        input.setValue(typed);
        addRenderableWidget(input);
        setInitialFocus(input);
        int x = px + pw - 10;
        x = icon(x, "Oprește", "stop", () -> socket.power(PanelClient.Power.STOP));
        x = icon(x, "Repornește", "restart", () -> socket.power(PanelClient.Power.RESTART));
        x = icon(x, "Pornește", "start", () -> socket.power(PanelClient.Power.START));
        boolean on = Host.isMinecraft(server);
        icon(x, on ? "Apare la Multiplayer" : "Nu apare la Multiplayer", on ? "on" : "off", () -> {
            Host.show(server, !on);
            rebuildWidgets();
        });
        wrapAll();
    }

    private int icon(int right, String text, String icon, Runnable action) {
        addRenderableWidget(new MayaButton(right - 22, py + 30, 22, 22, text, icon, MayaButton.Style.ICON, action));
        return right - 25;
    }

    @Override
    public void removed() {
        // Se redeschide in init() daca ecranul revine.
        if (socket != null) socket.close();
        socket = null;
    }

    private void onGame(Runnable r) {
        minecraft.execute(r);
    }

    @Override
    public void line(String text) {
        onGame(() -> {
            raw.add(text);
            if (raw.size() > MAX_LINES) {
                for (int i = 0; i < MAX_LINES / 4; i++) raw.removeFirst();
                wrapAll();
            } else {
                int before = lines.size();
                wrap(text);
                if (scroll > 0) scroll += lines.size() - before;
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
                lines.clear();
                scroll = 0;
            }
            error = why == null ? "" : why;
        });
    }

    private void wrapAll() {
        lines.clear();
        raw.forEach(this::wrap);
        scroll = Math.clamp(scroll, 0, maxScroll());
    }

    private void wrap(String text) {
        // Pe stream nu aratam adresele IP ale jucatorilor.
        if (MayaCraftClient.config().on(Module.STREAMER)) text = text.replaceAll("\\b\\d{1,3}(\\.\\d{1,3}){3}\\b|(?i)\\b([0-9a-f]{1,4}:){4,7}[0-9a-f]{0,4}\\b", "***");
        MutableComponent c = Component.empty();
        for (Ansi.Run r : Ansi.parse(text)) c.append(Component.literal(r.text()).withColor(r.rgb()));
        lines.addAll(font.split(c, pw - 28));
    }

    private int rows() {
        return Math.max(1, (bottom - top - 6) / LINE);
    }

    private int maxScroll() {
        return Math.max(0, lines.size() - rows());
    }

    @Override
    public boolean mouseScrolled(double x, double y, double dx, double dy) {
        scroll = Math.clamp(scroll + (int) Math.signum(dy) * 3, 0, maxScroll());
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent e) {
        if (input.isFocused()) {
            if (e.key() == InputConstants.KEY_RETURN || e.key() == InputConstants.KEY_NUMPADENTER) {
                String text = input.getValue().strip();
                if (text.startsWith("/")) text = text.substring(1);
                if (!text.isEmpty() && error.isEmpty()) {
                    socket.command(text);
                    history.add(text);
                    historyAt = history.size();
                    input.setValue("");
                    scroll = 0;
                }
                return true;
            }
            if ((e.key() == InputConstants.KEY_UP || e.key() == InputConstants.KEY_DOWN) && !history.isEmpty()) {
                historyAt = Math.clamp(historyAt + (e.key() == InputConstants.KEY_UP ? -1 : 1), 0, history.size());
                input.setValue(historyAt == history.size() ? "" : history.get(historyAt));
                return true;
            }
        }
        return super.keyPressed(e);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        int mouseX = g.mouseX();
        int mouseY = g.mouseY();
        super.extractRenderState(g);
        g.fill(px + 10, py + 37, px + 16, py + 43, HostScreen.dot(state));
        g.text(font, HostScreen.stateText(state), px + 20, py + 36, Ui.WHITE);
        PanelClient.Stats last = samples.peekLast();
        int gw = Math.min(110, (pw - 200) / 2);
        double cpuTop = 100;
        for (PanelClient.Stats s : samples) cpuTop = Math.max(cpuTop, s.cpu());
        double limit = server.memoryMb() * 1048576.0;
        double memTop = limit;
        for (PanelClient.Stats s : samples) memTop = Math.max(memTop, s.memoryBytes());
        graph(g, px + 72, gw, Ui.GOLD, cpuTop, true, last == null ? "CPU" : String.format(Locale.ROOT, "CPU %.0f%%", last.cpu()));
        graph(g, px + 78 + gw, gw, Ui.GREEN, memTop, false, last == null ? "RAM" : String.format(Locale.ROOT, "%.1f", last.memoryBytes() / 1073741824.0)
                + (limit > 0 ? String.format(Locale.ROOT, "/%.0f GB", limit / 1073741824.0) : " GB"));

        g.fill(px + 10, top, px + pw - 10, bottom, 0xF0080B12);
        int rows = rows();
        int end = lines.size() - Math.min(scroll, maxScroll());
        int start = Math.max(0, end - rows);
        g.enableScissor(px + 10, top, px + pw - 10, bottom);
        for (int i = start; i < end; i++) g.text(font, lines.get(i), px + 14, top + 4 + (i - start) * LINE, 0xFF000000 | Ansi.PLAIN, false);
        g.disableScissor();
        if (lines.size() > rows) {
            int h = bottom - top;
            int size = Math.max(8, h * rows / lines.size());
            int y = bottom - size - (h - size) * Math.min(scroll, maxScroll()) / maxScroll();
            g.fill(px + pw - 13, y, px + pw - 11, y + size, 0xFF6B7280);
        }
        if (!error.isEmpty()) g.text(font, Ui.fit(font, error, pw - 32), px + 14, bottom - 12, Ui.RED);
    }

    private void graph(GuiGraphicsExtractor g, int x, int w, int color, double max, boolean cpu, String label) {
        int y = py + 30;
        int h = 24;
        g.fill(x, y, x + w, y + h, 0xF0080B12);
        int i = SAMPLES - samples.size();
        for (PanelClient.Stats s : samples) {
            double v = max <= 0 ? 0 : (cpu ? s.cpu() : s.memoryBytes()) / max;
            int bar = (int) Math.round(Math.clamp(v, 0, 1) * (h - 2));
            int from = x + i * w / SAMPLES;
            g.fill(from, y + h - bar, x + (i + 1) * w / SAMPLES, y + h, color & 0xFFFFFF | 0x70000000);
            if (bar > 0) g.fill(from, y + h - bar, x + (i + 1) * w / SAMPLES, y + h - bar + 1, color);
            i++;
        }
        g.text(font, Ui.fit(font, label, w - 6), x + 3, y + 3, Ui.WHITE);
    }
}
