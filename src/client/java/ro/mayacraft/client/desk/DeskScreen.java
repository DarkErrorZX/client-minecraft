package ro.mayacraft.client.desk;

import static ro.mayacraft.client.core.Lang.t;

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
import ro.mayacraft.client.MayaCraftClient;
import ro.mayacraft.client.core.Anim;
import ro.mayacraft.client.core.Lang;
import ro.mayacraft.client.core.PanelClient;
import ro.mayacraft.client.ui.HostScreen;
import ro.mayacraft.client.ui.MayaScreen;
import ro.mayacraft.client.ui.Ui;

/** Biroul MayaCraft: serverele tale ca iconite, ferestre si widgeturi, peste joc sau din meniu. */
public final class DeskScreen extends MayaScreen {
    static final int TASKBAR = 24;
    private static final int CELL_W = 76;
    private static final int CELL_H = 64;
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");
    private static final String[] BLOCKS = {"grass_block_side", "crafting_table_front", "furnace_front_on", "bookshelf", "tnt_side", "diamond_ore", "amethyst_block"};
    private final long opened = System.nanoTime();
    private List<Paint.Hit> hits = new ArrayList<>();
    private String selected = "";
    private Window moving;
    private Window sizing;
    private Window holding;
    /** Lista de limbi, cat timp este deschisa: x, y, latime, inaltime. */
    private int[] menu;
    private double grabX;
    private double grabY;

    public DeskScreen(Screen parent) {
        super("Birou", parent);
    }

    @Override
    public void removed() {
        minecraft.textInputManager().stopTextInput(this);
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
        // Campurile cer si opresc singure literele; aici le cerem pentru editor si consola, cand niciun camp nu este activ.
        Window writer = Desk.top();
        if (writer != null && writer.writes() && !writer.typing()) minecraft.textInputManager().startTextInput(this);
        else minecraft.textInputManager().stopTextInput(this);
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
        Window over = onMenu(mx, my) ? null : at(mx, my);
        p.live = over == null && !onMenu(mx, my);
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
        p.live = my >= h - TASKBAR || onMenu(mx, my);
        taskbar(p, w, h);
        languages(p, w, h);
        toasts(p, w, h);
        g.pose().popMatrix();
        if (p.tip != null) g.setTooltipForNextFrame(font, Component.literal(p.tip), g.mouseX(), g.mouseY());
    }

    private void welcome(Paint p, int w, int h) {
        int x = w / 2 - 110;
        int y = h / 2 - 40;
        p.toast(x, y, 220, 70, Paint.SHADE);
        p.g.centeredText(font, t("Biroul serverelor tale"), w / 2, y + 10, Ui.GOLD);
        p.g.centeredText(font, t("Leagă întâi contul de host."), w / 2, y + 26, Ui.MUTED);
        p.button(t("Leagă hostul"), "host", x + 45, y + 42, 130, 18, Ui.GREEN, true, () -> minecraft.gui.setScreen(new HostScreen(this)));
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
            if (on) p.g.outline(x + 17, y - 1, 38, 38, Ui.WHITE);
            p.slot(x + 18, y, 36, 36, hot ? 0xFFB5B5B5 : Paint.SLOT);
            p.icon("block/" + (Host.isMinecraft(s) ? BLOCKS[Math.floorMod(s.id().hashCode(), BLOCKS.length)] : "observer_front"), x + 20, y + 2, 32);
            p.g.fill(x + 45, y + 27, x + 53, y + 35, 0xFF000000);
            p.g.fill(x + 46, y + 28, x + 52, y + 34, Desk.stateColor(s));
            var lines = font.split(Component.literal(s.name()), CELL_W - 4);
            for (int k = 0; k < Math.min(2, lines.size()); k++) p.g.text(font, lines.get(k), x + 36 - font.width(lines.get(k)) / 2, y + 40 + 9 * k, on ? Ui.GOLD : Ui.WHITE);
            p.hit(x, y, CELL_W - 4, CELL_H - 2, "Server " + s.name(), (e, twice) -> {
                selected = on && !twice && !e.isRightMouse() ? "" : s.id();
                if (twice) Desk.console(s);
            });
            if (on) {
                open = s;
                ox = x + 57;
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
        p.container(x, y, 9 * 19 + 7, 26, 0xFF);
        // Un click gresit in bara nu trebuie sa ajunga la iconita de dedesubt.
        p.hit(x, y, 9 * 19 + 7, 26, "Acțiuni", (e, twice) -> { });
        x += 4;
        y += 4;
        p.tool("item/command_block_minecart", t("Consolă"), x, y, 18, true, () -> Desk.console(s));
        p.tool("folder", t("Fișiere"), x + 19, y, 18, true, () -> Desk.files(s));
        p.tool("item/totem_of_undying", t("Jucători"), x + 38, y, 18, mine, () -> Desk.players(s));
        p.tool("item/bundle", t("Magazin"), x + 57, y, 18, mine, () -> Desk.shop(s));
        p.tool("item/nether_star", t("Asistent AI"), x + 76, y, 18, true, () -> Desk.ai(s, null));
        p.tool("power_on", t("Pornește"), x + 95, y, 18, stopped, () -> Desk.power(s, PanelClient.Power.START));
        p.tool("restart", t("Repornește"), x + 114, y, 18, !stopped, () -> Desk.power(s, PanelClient.Power.RESTART));
        p.tool("power_off", t("Oprește"), x + 133, y, 18, !stopped, () -> Desk.power(s, PanelClient.Power.STOP));
        p.tool("play", t("Intră pe server"), x + 152, y, 18, mine && !s.address().isEmpty() && minecraft.level == null, () -> Host.join(this, s));
    }

    private void widgets(Paint p, int w, int h) {
        int ww = 132;
        int x = w - ww - 6;
        LocalDateTime now = LocalDateTime.now();
        p.toast(x, 6, ww, 48, Paint.SHADE);
        // Ceasul din joc: soarele este sus la pranz.
        p.icon(String.format(Locale.ROOT, "item/clock_%02d", Math.floorMod((now.getHour() * 60 + now.getMinute() - 720) * 64 / 1440, 64)), x + 8, 11, 24);
        String time = TIME.format(now);
        p.g.pose().pushMatrix();
        p.g.pose().translate(x + 39, 13);
        p.g.pose().scale(2.5f, 2.5f);
        p.g.text(font, time, 0, 0, Ui.WHITE);
        p.g.pose().popMatrix();
        p.g.centeredText(font, Ui.fit(font, DateTimeFormatter.ofPattern("EEE, d MMMM", Locale.forLanguageTag(Lang.code())).format(now), ww - 8), x + ww / 2, 40, Ui.MUTED);
        int y = 58;
        for (PanelClient.Server s : Host.servers()) {
            if (!Host.isMinecraft(s)) continue;
            if (y + 54 > h - TASKBAR) break;
            PanelClient.Stats st = Host.stats(s.id());
            String state = st == null ? "" : st.state();
            boolean stopped = state.equals("offline");
            boolean hot = p.over(x, y, ww, 52);
            p.toast(x, y, ww, 52, hot ? Paint.SLOT : Paint.SHADE);
            p.hit(x, y, ww, 52, "Card " + s.name(), (e, twice) -> Desk.console(s));
            p.text(s.name(), x + 7, y + 7, ww - 36, Ui.WHITE);
            p.text(t(HostScreen.stateText(state)), x + 7, y + 17, ww - 36, Desk.stateColor(s));
            if (stopped) p.tool("power_on", t("Pornește {0}", s.name()), x + ww - 21, y + 4, 17, true, () -> Desk.power(s, PanelClient.Power.START));
            else p.tool("power_off", t("Oprește {0}", s.name()), x + ww - 21, y + 4, 17, st != null, () -> Desk.power(s, PanelClient.Power.STOP));
            double cpu = st == null || stopped ? 0 : st.cpu();
            double ram = st == null || stopped ? 0 : st.memoryBytes() / 1048576.0;
            int half = (ww - 18) / 2;
            p.text(String.format(Locale.ROOT, "CPU %.0f%%", cpu), x + 7, y + 30, half, Ui.MUTED);
            p.bar(x + 7, y + 40, half, cpu / 100, 0xFFFFB13B);
            p.text(String.format(Locale.ROOT, "RAM %.1fG", ram / 1024), x + 11 + half, y + 30, half, Ui.MUTED);
            p.bar(x + 11 + half, y + 40, half, s.memoryMb() > 0 ? ram / s.memoryMb() : 0, 0xFF80FF20);
            y += 55;
        }
    }

    private boolean onMenu(double mx, double my) {
        return menu != null && mx >= menu[0] && mx < menu[0] + menu[2] && my >= menu[1] && my < menu[1] + menu[3];
    }

    private void languages(Paint p, int w, int h) {
        if (menu == null) return;
        int n = Lang.CODES.size();
        menu = new int[] {w - 102, h - TASKBAR - n * 16 - 10, 98, n * 16 + 8};
        p.container(menu[0], menu[1], menu[2], menu[3], 0xFF);
        for (int i = 0; i < n; i++) {
            String code = Lang.CODES.get(i);
            p.button(Lang.NAMES.get(i), null, menu[0] + 4, menu[1] + 4 + i * 16, menu[2] - 8, 16, code.equals(Lang.code()) ? Ui.GREEN : Paint.EDGE, true, () -> {
                MayaCraftClient.language(code);
                menu = null;
            });
        }
    }

    private void taskbar(Paint p, int w, int h) {
        int y = h - TASKBAR;
        p.g.fill(0, y, w, h, 0xFF000000);
        p.g.fill(0, y + 1, w, h, Ui.WHITE);
        p.g.fill(0, y + 3, w, h, Paint.STONE);
        p.hit(0, y, w, TASKBAR, "Bara", (e, twice) -> { });
        p.tool("back", t("Înapoi"), 3, y + 5, 18, true, this::onClose);
        p.tool("host", t("Hostul meu"), 23, y + 5, 18, true, () -> minecraft.gui.setScreen(new HostScreen(this)));
        p.tool("item/emerald", "MayaBill", 43, y + 5, 18, true, Desk::billing);
        int right = w - 40;
        p.tool("minus", t("Mai mic"), right, y + 5, 18, Desk.fits(Desk.scale() - 1), () -> Desk.zoom(-1));
        p.tool("plus", t("Mai mare"), right + 19, y + 5, 18, Desk.fits(Desk.scale() + 1), () -> Desk.zoom(1));
        p.button(Lang.code().toUpperCase(Locale.ROOT), "item/globe_banner_pattern", right - 46, y + 5, 44, 18, menu == null ? Paint.EDGE : Ui.GREEN, true, () -> menu = menu == null ? new int[4] : null);
        if (menu == null && p.over(right - 46, y + 5, 44, 18)) p.tip = t("Limba");
        int n = Desk.WINDOWS.size();
        if (n == 0) return;
        List<Window> stable = new ArrayList<>(Desk.WINDOWS);
        stable.sort(java.util.Comparator.comparingInt(System::identityHashCode));
        int each = Math.min(118, (right - 114) / n);
        int x = 65;
        Window top = Desk.top();
        for (Window o : stable) {
            boolean on = o == top;
            boolean hot = p.over(x, y + 5, each - 2, 18);
            p.slot(x, y + 5, each - 2, 18, hot ? 0xFFA0A0A0 : on ? 0xFF5E5E5E : Paint.SLOT);
            if (on) p.g.outline(x, y + 5, each - 2, 18, Ui.WHITE);
            p.icon(o.icon, x + 1, y + 6, 16);
            if (each > 34) p.g.text(font, Ui.fit(font, o.title(), each - 24), x + 19, y + 10, o.minimized ? 0xFFD0D0D0 : Ui.WHITE);
            if (hot) p.tip = o.title();
            p.hit(x, y + 5, each - 2, 18, "Fereastra " + o.title(), (e, twice) -> {
                if (on) o.minimized = true;
                else Desk.front(o);
            });
            x += each;
        }
    }

    private void toasts(Paint p, int w, int h) {
        int y = h - TASKBAR - 25;
        for (int i = Desk.TOASTS.size() - 1; i >= 0; i--) {
            Desk.Toast t = Desk.TOASTS.get(i);
            float age = System.currentTimeMillis() - t.at();
            float k = Math.min(Anim.easeOutCubic(age / 250f), Math.clamp((Desk.TOAST_MS - age) / 300f, 0f, 1f));
            String text = Ui.fit(font, t.text(), 230);
            int tw = font.width(text) + 16;
            int x = w - Math.round((tw + 6) * k);
            p.toast(x, y, tw, 22, t.bad() ? 0xFFA33A32 : 0xFF3C8527);
            p.g.text(font, text, x + 8, y + 7, Ui.WHITE, false);
            y -= 24;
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
        boolean listed = onMenu(e.x(), e.y());
        if (menu != null && !listed && e.y() < Desk.height() - TASKBAR) menu = null;
        Window o = listed ? null : at(e.x(), e.y());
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
        if (left && grabX > o.w - 12 && grabY > o.h - 6) {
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
