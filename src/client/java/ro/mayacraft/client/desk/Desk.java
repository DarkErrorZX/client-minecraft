package ro.mayacraft.client.desk;

import static ro.mayacraft.client.core.Lang.t;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import ro.mayacraft.client.Host;
import ro.mayacraft.client.MayaCraftClient;
import ro.mayacraft.client.core.Lang;
import ro.mayacraft.client.core.PanelClient;
import ro.mayacraft.client.ui.HostScreen;

/** Ferestrele biroului. Traiesc separat de ecran, ca sa le gasesti la loc si sa poata fi fixate peste joc. */
public final class Desk {
    record Toast(String text, boolean bad, long at) {}

    static final long TOAST_MS = 3500;
    /** Ultima este deasupra. */
    static final List<Window> WINDOWS = new ArrayList<>();
    static final List<Toast> TOASTS = new ArrayList<>();
    private static final int MIN_WIDTH = 640;
    private static final int MIN_HEIGHT = 350;

    private Desk() {}

    /** Cati pixeli reali are un punct din birou: mai putini decat in joc, ca sa incapa mai multe ferestre. */
    static int scale() {
        var w = Minecraft.getInstance().getWindow();
        int wanted = MayaCraftClient.config().deskScale;
        if (wanted > 0 && fits(wanted)) return wanted;
        int s = Math.max(1, (int) w.getGuiScale());
        while (s > 1 && (w.getWidth() / s < MIN_WIDTH || w.getHeight() / s < MIN_HEIGHT)) s--;
        return s;
    }

    static boolean fits(int s) {
        var w = Minecraft.getInstance().getWindow();
        return s >= 1 && w.getWidth() / s >= 400 && w.getHeight() / s >= 230;
    }

    static void zoom(int by) {
        int s = scale() + by;
        if (!fits(s)) return;
        MayaCraftClient.config().deskScale = s;
        MayaCraftClient.saveConfig();
    }

    static float factor() {
        return scale() / (float) Minecraft.getInstance().getWindow().getGuiScale();
    }

    static int width() {
        return Minecraft.getInstance().getWindow().getWidth() / scale();
    }

    static int height() {
        return Minecraft.getInstance().getWindow().getHeight() / scale();
    }

    private static void show(Predicate<Window> same, Supplier<Window> make, int w, int h) {
        for (Window o : WINDOWS) {
            if (same.test(o)) {
                front(o);
                return;
            }
        }
        Window n = make.get();
        n.w = Math.min(w, width() - 8);
        n.h = Math.min(h, height() - DeskScreen.TASKBAR - 8);
        int step = WINDOWS.size() % 6 * 14;
        n.x = Math.min(86 + step, width() - n.w - 4);
        n.y = Math.min(10 + step, height() - DeskScreen.TASKBAR - n.h - 4);
        WINDOWS.add(n);
    }

    private static boolean same(Window w, Class<?> type, PanelClient.Server s) {
        return type.isInstance(w) && w.server.id().equals(s.id());
    }

    public static void console(PanelClient.Server s) {
        show(w -> same(w, ConsoleWindow.class, s), () -> new ConsoleWindow(Host.client(), s), 450, 262);
    }

    static void files(PanelClient.Server s) {
        show(w -> same(w, FilesWindow.class, s), () -> new FilesWindow(Host.client(), s), 410, 266);
    }

    static void shop(PanelClient.Server s) {
        show(w -> same(w, ShopWindow.class, s), () -> new ShopWindow(Host.client(), s), 420, 270);
    }

    static void players(PanelClient.Server s) {
        show(w -> same(w, PlayersWindow.class, s), () -> new PlayersWindow(Host.client(), s), 410, 266);
    }

    static void ai(PanelClient.Server s, String path) {
        show(w -> same(w, AiWindow.class, s), () -> new AiWindow(Host.client(), s), 430, 280);
        Host.refreshAi(true);
        if (path != null) ((AiWindow) top()).about(path);
    }

    static void billing() {
        show(BillingWindow.class::isInstance, BillingWindow::new, 440, 280);
    }

    static void edit(PanelClient.Server s, String path) {
        show(w -> same(w, EditorWindow.class, s) && ((EditorWindow) w).path.equals(path), () -> new EditorWindow(Host.client(), s, path), 440, 262);
    }

    /** Editorul deschis pentru calea asta sau pentru ceva din folderul ei. */
    static boolean editing(PanelClient.Server s, String path) {
        return WINDOWS.stream().anyMatch(w -> same(w, EditorWindow.class, s) && (((EditorWindow) w).path + "/").startsWith(path + "/"));
    }

    static boolean unsaved(PanelClient.Server s, String path) {
        return WINDOWS.stream().anyMatch(w -> same(w, EditorWindow.class, s) && ((EditorWindow) w).path.equals(path) && w.dirty());
    }

    /** Fisierul s-a scris din alta parte: editorul deschis il citeste din nou. */
    static void reload(PanelClient.Server s, String path) {
        for (Window w : WINDOWS) if (same(w, EditorWindow.class, s) && ((EditorWindow) w).path.equals(path) && !w.dirty()) ((EditorWindow) w).load();
    }

    static void front(Window w) {
        w.minimized = false;
        WINDOWS.remove(w);
        WINDOWS.add(w);
    }

    static Window top() {
        for (int i = WINDOWS.size() - 1; i >= 0; i--) if (!WINDOWS.get(i).minimized) return WINDOWS.get(i);
        return null;
    }

    static void close(Window w) {
        WINDOWS.remove(w);
        w.closed = true;
        w.dispose();
    }

    static void maximize(Window w) {
        if (w.before != null) {
            w.x = w.before[0];
            w.y = w.before[1];
            w.w = w.before[2];
            w.h = w.before[3];
            w.before = null;
        } else {
            snap(w, 0, width());
        }
    }

    /** Lipeste fereastra pe toata inaltimea; revine la marimea veche cand o tragi. */
    static void snap(Window w, int x, int width) {
        if (w.before == null) w.before = new int[] {w.x, w.y, w.w, w.h};
        w.x = x;
        w.y = 0;
        w.w = width;
        w.h = height() - DeskScreen.TASKBAR;
    }

    static void toast(String text, boolean bad) {
        TOASTS.add(new Toast(text, bad, System.currentTimeMillis()));
        if (TOASTS.size() > 4) TOASTS.removeFirst();
    }

    static void power(PanelClient.Server s, PanelClient.Power p) {
        PanelClient c = Host.client();
        if (c == null) return;
        Host.async(() -> {
            c.power(s.id(), p);
            return true;
        }, ok -> {
            toast(switch (p) {
                case START -> t("{0}: pornește", s.name());
                case STOP -> t("{0}: se oprește", s.name());
                case RESTART -> t("{0}: repornește", s.name());
            }, false);
            Host.refreshStats(true);
        }, why -> toast(Lang.error(why), true));
    }

    public static boolean dirty() {
        return WINDOWS.stream().anyMatch(Window::dirty);
    }

    /** La deconectarea contului: inchide tot, inclusiv legaturile cu consolele. */
    public static void clear() {
        for (Window w : List.copyOf(WINDOWS)) close(w);
        TOASTS.clear();
    }

    /** Din meniul Host: deschide biroul direct pe consola serverului. */
    public static void open(Screen parent, PanelClient.Server s) {
        if (s != null) console(s);
        Minecraft.getInstance().gui.setScreen(new DeskScreen(parent));
    }

    public static void openShop(Screen parent, PanelClient.Server s) {
        shop(s);
        Minecraft.getInstance().gui.setScreen(new DeskScreen(parent));
    }

    public static void openFiles(Screen parent, PanelClient.Server s) {
        files(s);
        Minecraft.getInstance().gui.setScreen(new DeskScreen(parent));
    }

    public static void openBilling(Screen parent) {
        billing();
        Minecraft.getInstance().gui.setScreen(new DeskScreen(parent));
    }

    public static void tick() {
        TOASTS.removeIf(t -> System.currentTimeMillis() - t.at() > TOAST_MS);
    }

    static void keepInside(Window w) {
        int sw = width();
        int sh = height() - DeskScreen.TASKBAR;
        w.w = Math.clamp(w.w, Math.min(Window.MIN_W, sw), sw);
        w.h = Math.clamp(w.h, Math.min(Window.MIN_H, sh), sh);
        w.x = Math.clamp(w.x, 0, sw - w.w);
        w.y = Math.clamp(w.y, 0, sh - w.h);
    }

    /** Ferestrele fixate, peste joc, cat timp joci. */
    public static void renderPinned(GuiGraphicsExtractor g) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.gui.hud.isHidden() || mc.gui.screen() instanceof DeskScreen || WINDOWS.stream().noneMatch(w -> w.pinned)) return;
        g.pose().pushMatrix();
        g.pose().scale(factor(), factor());
        Paint p = new Paint(g, -1, -1);
        for (Window w : WINDOWS) {
            if (!w.pinned || w.minimized) continue;
            g.nextStratum();
            keepInside(w);
            w.draw(p, false, true);
        }
        g.pose().popMatrix();
    }

    static int stateColor(PanelClient.Server s) {
        PanelClient.Stats st = Host.stats(s.id());
        return HostScreen.dot(st == null ? "" : st.state());
    }
}
