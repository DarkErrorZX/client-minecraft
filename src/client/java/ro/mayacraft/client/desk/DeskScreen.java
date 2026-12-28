package ro.mayacraft.client.desk;

import com.mojang.blaze3d.platform.InputConstants;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import ro.mayacraft.client.Host;
import ro.mayacraft.client.core.Anim;
import ro.mayacraft.client.core.PanelClient;
import ro.mayacraft.client.ui.HostScreen;
import ro.mayacraft.client.ui.MayaScreen;
import ro.mayacraft.client.ui.Ui;

/** Biroul MayaCraft: serverele tale ca iconite, ferestre si widgeturi, peste joc sau din meniu. */
public final class DeskScreen extends MayaScreen {
    static final int TASKBAR = 20;
    private static final int CELL_W = 72;
    private static final int CELL_H = 58;
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.forLanguageTag("ro"));
    private final long opened = System.nanoTime();
    private List<Paint.Hit> hits = new ArrayList<>();
    private String selected = "";
    private Window moving;
    private Window sizing;
    private Window holding;
    private double grabX;
    private double grabY;

    public DeskScreen(Screen parent) {
        super("Birou", parent);
    }

    @Override
    public void tick() {
        Host.refresh();
        Host.refreshStats(false);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g) {
        if (minecraft.level == null) Ui.background(g, width, height, g.mouseX(), g.mouseY());
        g.fill(0, 0, width, height, Ui.alpha(0x080A10, 0.35f * Anim.easeOutCubic((System.nanoTime() - opened) / 2e8f)));
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        float f = Desk.factor();
        int mx = (int) (g.mouseX() / f);
        int my = (int) (g.mouseY() / f);
        int w = Desk.width();
        int h = Desk.height();
        g.pose().pushMatrix();
        g.pose().scale(f, f);
        Paint p = new Paint(g, mx, my);
        hits = p.hits;
        for (Window o : Desk.WINDOWS) Desk.keepInside(o);
        Window over = at(mx, my);
        p.live = over == null;
        if (Host.client() == null) {
            welcome(p, w, h);
        } else {
            widgets(p, w, h);
            tiles(p, h);
        }
        Window top = Desk.top();
        for (Window o : List.copyOf(Desk.WINDOWS)) {
            if (o.minimized) continue;
            g.nextStratum();
            p.live = over == o && moving == null && sizing == null;
            o.draw(p, o == top, false);
        }
        g.nextStratum();
        if (moving != null) preview(g, mx, my, w, h);
        p.hits = hits;
        p.live = my >= h - TASKBAR;
        taskbar(p, w, h);
        toasts(p, w, h);
        g.pose().popMatrix();
        if (p.tip != null) g.setTooltipForNextFrame(font, Component.literal(p.tip), g.mouseX(), g.mouseY());
    }

    private void welcome(Paint p, int w, int h) {
        int x = w / 2 - 110;
        int y = h / 2 - 40;
        p.box(x, y, 220, 70, Paint.BODY, Ui.GOLD);
        p.g.centeredText(font, "Biroul serverelor tale", w / 2, y + 10, Ui.GOLD);
        p.g.centeredText(font, "Leagă întâi contul de host.", w / 2, y + 26, Ui.MUTED);
        p.button("Leagă hostul", "host", x + 50, y + 44, 120, 16, Ui.GREEN, true, () -> minecraft.gui.setScreen(new HostScreen(this)));
    }

    private void tiles(Paint p, int h) {
        int perColumn = Math.max(1, (h - TASKBAR - 6) / CELL_H);
        int i = 0;
        List<PanelClient.Server> all = new ArrayList<>(Host.servers());
        all.sort(java.util.Comparator.comparing((PanelClient.Server s) -> !Host.isMinecraft(s)));
        PanelClient.Server open = null;
        int ox = 0;
        int oy = 0;
        for (PanelClient.Server s : all) {
            int x = 4 + i / perColumn * CELL_W;
            int y = 6 + i % perColumn * CELL_H;
            i++;
            boolean on = selected.equals(s.id());
            boolean hot = p.over(x, y, CELL_W - 4, CELL_H - 2);
            p.box(x + 18, y, 32, 32, hot ? Paint.HOVER : 0xE0141926, on ? Ui.GOLD : Desk.stateColor(s));
            Ui.icon(p.g, Host.isMinecraft(s) ? "singleplayer" : "server", x + 24, y + 6, 20);
            var lines = font.split(Component.literal(s.name()), CELL_W - 4);
            for (int k = 0; k < Math.min(2, lines.size()); k++) p.g.text(font, lines.get(k), x + 34 - font.width(lines.get(k)) / 2, y + 35 + 9 * k, on ? Ui.GOLD : Ui.WHITE);
            p.hit(x, y, CELL_W - 4, CELL_H - 2, "Server " + s.name(), (e, twice) -> {
                selected = on && !twice && !e.isRightMouse() ? "" : s.id();
                if (twice) Desk.console(s);
            });
            if (on) {
                open = s;
                ox = x + 53;
                oy = y + 6;
            }
        }
        if (open != null) actions(p, open, ox, oy);
    }

    /** Bara cu actiuni de langa serverul ales. */
    private void actions(Paint p, PanelClient.Server s, int x, int y) {
        boolean mine = Host.isMinecraft(s);
        PanelClient.Stats st = Host.stats(s.id());
        boolean stopped = st != null && st.state().equals("offline");
        p.g.nextStratum();
        p.box(x, y, 7 * 19 + 3, 22, Paint.BODY, Ui.GOLD);
        // Un click gresit in bara nu trebuie sa ajunga la iconita de dedesubt.
        p.hit(x, y, 7 * 19 + 3, 22, "Acțiuni", (e, twice) -> { });
        x += 2;
        y += 2;
        p.tool("console", "Consolă", x, y, 18, Paint.EDGE, true, () -> Desk.console(s));
        p.tool("folder", "Fișiere", x + 19, y, 18, Paint.EDGE, true, () -> Desk.files(s));
        p.tool("players", "Jucători", x + 38, y, 18, Paint.EDGE, mine, () -> Desk.players(s));
        p.tool("power_on", "Pornește", x + 57, y, 18, Ui.GREEN, stopped, () -> Desk.power(s, PanelClient.Power.START));
        p.tool("restart", "Repornește", x + 76, y, 18, Ui.GOLD, !stopped, () -> Desk.power(s, PanelClient.Power.RESTART));
        p.tool("power_off", "Oprește", x + 95, y, 18, Ui.RED, !stopped, () -> Desk.power(s, PanelClient.Power.STOP));
        p.tool("play", "Intră pe server", x + 114, y, 18, Paint.EDGE, mine && !s.address().isEmpty() && minecraft.level == null, () -> Host.join(this, s));
    }

    private void widgets(Paint p, int w, int h) {
        int ww = 126;
        int x = w - ww - 6;
        LocalDateTime now = LocalDateTime.now();
        p.box(x, 6, ww, 44, 0xE0121620, Paint.EDGE);
        String time = TIME.format(now);
        p.g.pose().pushMatrix();
        p.g.pose().translate(x + (ww - font.width(time) * 3) / 2f, 12);
        p.g.pose().scale(3, 3);
        p.g.text(font, time, 0, 0, Ui.WHITE);
        p.g.pose().popMatrix();
        p.g.centeredText(font, Ui.fit(font, DATE.format(now), ww - 6), x + ww / 2, 38, Ui.MUTED);
        int y = 55;
        for (PanelClient.Server s : Host.servers()) {
            if (!Host.isMinecraft(s)) continue;
            if (y + 50 > h - TASKBAR) break;
            PanelClient.Stats st = Host.stats(s.id());
            String state = st == null ? "" : st.state();
            boolean stopped = state.equals("offline");
            boolean hot = p.over(x, y, ww, 48);
            p.box(x, y, ww, 48, hot ? 0xF01B2130 : 0xE0121620, Desk.stateColor(s) & 0xFFFFFF | 0xA0000000);
            p.hit(x, y, ww, 48, "Card " + s.name(), (e, twice) -> Desk.console(s));
            p.text(s.name(), x + 6, y + 5, ww - 30, Ui.WHITE);
            p.text(HostScreen.stateText(state), x + 6, y + 15, ww - 30, Desk.stateColor(s));
            if (stopped) p.tool("power_on", "Pornește " + s.name(), x + ww - 21, y + 4, 17, Ui.GREEN, true, () -> Desk.power(s, PanelClient.Power.START));
            else p.tool("power_off", "Oprește " + s.name(), x + ww - 21, y + 4, 17, Ui.RED, st != null, () -> Desk.power(s, PanelClient.Power.STOP));
            double cpu = st == null || stopped ? 0 : st.cpu();
            double ram = st == null || stopped ? 0 : st.memoryBytes() / 1048576.0;
            bar(p, x + 6, y + 27, ww - 12, cpu / 100, Ui.GOLD, String.format(Locale.ROOT, "CPU %.0f%%", cpu));
            bar(p, x + 6, y + 37, ww - 12, s.memoryMb() > 0 ? ram / s.memoryMb() : 0, Ui.GREEN, String.format(Locale.ROOT, "RAM %.1f GB", ram / 1024));
            y += 53;
        }
    }

    private void bar(Paint p, int x, int y, int w, double k, int color, String label) {
        p.g.fill(x, y, x + w, y + 9, Paint.FIELD);
        p.g.fill(x, y, x + (int) (w * Math.clamp(k, 0, 1)), y + 9, color & 0xFFFFFF | 0x60000000);
        p.text(label, x + 3, y + 1, w - 6, Ui.WHITE);
    }

    private void taskbar(Paint p, int w, int h) {
        int y = h - TASKBAR;
        p.g.fill(0, y, w, h, 0xF6121620);
        p.g.fill(0, y, w, y + 1, Paint.EDGE);
        p.hit(0, y, w, TASKBAR, "Bara", (e, twice) -> { });
        p.tool("back", "Înapoi", 3, y + 2, 17, Paint.EDGE, true, this::onClose);
        p.tool("host", "Hostul meu", 22, y + 2, 17, Paint.EDGE, true, () -> minecraft.gui.setScreen(new HostScreen(this)));
        int right = w - 40;
        p.tool("minus", "Mai mic", right, y + 2, 17, Paint.EDGE, Desk.fits(Desk.scale() - 1), () -> Desk.zoom(-1));
        p.tool("plus", "Mai mare", right + 19, y + 2, 17, Paint.EDGE, Desk.fits(Desk.scale() + 1), () -> Desk.zoom(1));
        int n = Desk.WINDOWS.size();
        if (n == 0) return;
        List<Window> stable = new ArrayList<>(Desk.WINDOWS);
        stable.sort(java.util.Comparator.comparingInt(System::identityHashCode));
        int each = Math.min(110, (right - 48) / n);
        int x = 44;
        Window top = Desk.top();
        for (Window o : stable) {
            boolean on = o == top;
            boolean hot = p.over(x, y + 2, each - 2, 17);
            p.box(x, y + 2, each - 2, 17, hot ? Paint.HOVER : Paint.BAR, on ? Ui.GOLD : Paint.EDGE);
            Ui.icon(p.g, o.icon, x + 3, y + 5, 11);
            if (each > 34) p.text(o.title(), x + 17, y + 7, each - 22, o.minimized ? Paint.DIM : on ? Ui.GOLD : Ui.WHITE);
            if (hot) p.tip = o.title();
            p.hit(x, y + 2, each - 2, 17, "Fereastra " + o.title(), (e, twice) -> {
                if (on) o.minimized = true;
                else Desk.front(o);
            });
            x += each;
        }
    }

    private void toasts(Paint p, int w, int h) {
        int y = h - TASKBAR - 22;
        for (int i = Desk.TOASTS.size() - 1; i >= 0; i--) {
            Desk.Toast t = Desk.TOASTS.get(i);
            float age = System.currentTimeMillis() - t.at();
            float k = Math.min(Anim.easeOutCubic(age / 250f), Math.clamp((Desk.TOAST_MS - age) / 300f, 0f, 1f));
            String text = Ui.fit(font, t.text(), 230);
            int tw = font.width(text) + 16;
            int x = w - Math.round((tw + 6) * k);
            p.box(x, y, tw, 18, t.bad() ? 0xF03A1418 : 0xF0123022, t.bad() ? Ui.RED : Ui.GREEN);
            p.g.text(font, text, x + 8, y + 5, Ui.WHITE, false);
            y -= 21;
        }
    }

    private static int edge(double mx, double my, int w) {
        return my <= 1 ? 3 : mx <= 2 ? 1 : mx >= w - 3 ? 2 : 0;
    }

    private void preview(GuiGraphicsExtractor g, int mx, int my, int w, int h) {
        int e = edge(mx, my, w);
        if (e != 0) g.fill(e == 2 ? w / 2 : 0, 0, e == 1 ? w / 2 : w, h - TASKBAR, 0x30FFCE6E);
    }

    private static Window at(double mx, double my) {
        if (my >= Desk.height() - TASKBAR) return null;
        for (int i = Desk.WINDOWS.size() - 1; i >= 0; i--) {
            Window o = Desk.WINDOWS.get(i);
            if (!o.minimized && mx >= o.x && mx < o.x + o.w && my >= o.y && my < o.y + o.h) return o;
        }
        return null;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent real, boolean twice) {
        float f = Desk.factor();
        MouseButtonEvent e = new MouseButtonEvent(real.x() / f, real.y() / f, real.buttonInfo());
        Window o = at(e.x(), e.y());
        if (o == null) {
            for (int i = hits.size() - 1; i >= 0; i--) {
                if (hits.get(i).contains(e.x(), e.y())) {
                    hits.get(i).click().run(e, twice);
                    return true;
                }
            }
            selected = "";
            return true;
        }
        Desk.front(o);
        grabX = e.x() - o.x;
        grabY = e.y() - o.y;
        boolean left = e.isLeftMouse();
        if (left && grabX > o.w - 9 && grabY > o.h - 7) {
            sizing = o;
        } else if (left && grabY < Window.TITLE && o.hits.stream().noneMatch(k -> k.contains(e.x(), e.y()))) {
            if (twice) Desk.maximize(o);
            else moving = o;
        } else {
            o.click(e, twice);
            holding = left ? o : null;
        }
        return true;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent real, double dx, double dy) {
        float f = Desk.factor();
        double mx = real.x() / f;
        double my = real.y() / f;
        if (moving != null) {
            if (moving.before != null) {
                // Tragi o fereastra marita: revine la marimea ei, sub mouse.
                grabX = Math.min(grabX, moving.before[2] - 60);
                moving.w = moving.before[2];
                moving.h = moving.before[3];
                moving.before = null;
            }
            moving.x = (int) (mx - grabX);
            moving.y = (int) (my - grabY);
            Desk.keepInside(moving);
        } else if (sizing != null) {
            sizing.before = null;
            sizing.w = Math.clamp((int) (mx - sizing.x) + 3, Math.min(Window.MIN_W, Desk.width() - sizing.x), Desk.width() - sizing.x);
            sizing.h = Math.clamp((int) (my - sizing.y) + 3, Math.min(Window.MIN_H, Desk.height() - TASKBAR - sizing.y), Desk.height() - TASKBAR - sizing.y);
        } else if (holding != null) {
            holding.drag(mx, my);
        }
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent real) {
        float f = Desk.factor();
        if (moving != null) {
            int w = Desk.width();
            int e = edge(real.x() / f, real.y() / f, w);
            if (e != 0) Desk.snap(moving, e == 2 ? w / 2 : 0, e == 3 ? w : e == 1 ? w / 2 : w - w / 2);
        }
        moving = null;
        sizing = null;
        holding = null;
        return true;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        float f = Desk.factor();
        Window o = at(mx / f, my / f);
        if (o != null && sy != 0) o.wheel(sy > 0 ? 1 : -1);
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent e) {
        Window o = Desk.top();
        if (o != null && o.keyDown(e)) return true;
        if (e.key() == InputConstants.KEY_ESCAPE) onClose();
        return true;
    }

    @Override
    public boolean charTyped(CharacterEvent e) {
        Window o = Desk.top();
        return o != null && o.charDown(e);
    }

    /** Pentru teste: centrul zonei cu numele dat, in coordonatele jocului. */
    public double[] find(String label) {
        List<Paint.Hit> all = new ArrayList<>(hits);
        for (Window o : Desk.WINDOWS) if (!o.minimized) all.addAll(o.hits);
        for (int i = all.size() - 1; i >= 0; i--) {
            Paint.Hit k = all.get(i);
            if (k.label().equals(label)) return new double[] {(k.x() + k.w() / 2.0) * Desk.factor(), (k.y() + k.h() / 2.0) * Desk.factor()};
        }
        throw new AssertionError("Lipseste din birou: " + label + " din " + all.stream().map(Paint.Hit::label).toList());
    }
}
