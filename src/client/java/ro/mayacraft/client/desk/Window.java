package ro.mayacraft.client.desk;

import static ro.mayacraft.client.core.Lang.t;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import ro.mayacraft.client.core.PanelClient;
import ro.mayacraft.client.ui.Ui;

/** O fereastra din birou. Ramane deschisa si dupa ce inchizi biroul. */
abstract class Window {
    static final int TITLE = 17;
    static final int MIN_W = 240;
    static final int MIN_H = 140;

    private record Dialog(String question, String yes, Field field, Consumer<String> done) {}

    final PanelClient client;
    final PanelClient.Server server;
    final String icon;
    int x;
    int y;
    int w;
    int h;
    boolean minimized;
    boolean pinned;
    boolean closed;
    /** Marimea dinainte de maximizare. */
    int[] before;
    List<Paint.Hit> hits = new ArrayList<>();
    private Field focused;
    private Dialog dialog;

    Window(PanelClient client, PanelClient.Server server, String icon) {
        this.client = client;
        this.server = server;
        this.icon = icon;
    }

    abstract String title();

    /** Deseneaza continutul in dreptunghiul dat. */
    abstract void body(Paint p, int x, int y, int w, int h);


    void wheel(int direction) {}

    boolean key(KeyEvent e) {
        return false;
    }

    void typed(String s) {}

    /** Primeste litere si fara un camp activ. Jocul le trimite doar daca le cere cineva. */
    boolean writes() {
        return false;
    }

    void drag(double mx, double my) {}

    void dispose() {}

    boolean dirty() {
        return false;
    }

    void focus(Field f) {
        if (focused != null) focused.box.setFocused(false);
        focused = f;
        if (f != null) f.box.setFocused(true);
    }

    void ask(String question, String yes, Runnable done) {
        dialog = new Dialog(question, yes, null, s -> done.run());
        focus(null);
    }

    void prompt(String question, String yes, String value, Consumer<String> done) {
        Field f = new Field(question, 120, null, this::accept);
        f.box.setValue(value);
        dialog = new Dialog(question, yes, f, done);
        focus(f);
    }

    private void accept() {
        Dialog d = dialog;
        if (d == null) return;
        dialog = null;
        focus(null);
        d.done().accept(d.field() == null ? "" : d.field().get().strip());
    }

    void requestClose() {
        if (dirty()) ask(t("Închizi fără să salvezi?"), t("Închide"), () -> Desk.close(this));
        else Desk.close(this);
    }

    void draw(Paint p, boolean top, boolean glass) {
        hits = new ArrayList<>();
        p.hits = hits;
        p.g.fill(x + 3, y + 3, x + w + 3, y + h + 3, 0x50000000);
        p.container(x, y, w, h, glass ? 0xA0 : 0xFF);
        p.icon(icon, x + 5, y + 4, 12);
        p.text(title() + (dirty() ? " *" : ""), x + 20, y + 6, w - 76, top ? Paint.INK : 0xFF7A7A7A);
        int cx = x + w - 16;
        cx = control(p, cx, t("Închide fereastra"), 'x', false, this::requestClose);
        cx = control(p, cx, t("Mărește"), '+', before != null, () -> Desk.maximize(this));
        cx = control(p, cx, t("Ascunde"), '-', false, () -> minimized = true);
        control(p, cx, t("Ține pe ecran când joci"), '.', pinned, () -> pinned = !pinned);
        int bx = x + 5;
        int by = y + TITLE;
        int bw = w - 10;
        int bh = h - TITLE - 6;
        if (glass) p.g.fill(bx, by, bx + bw, by + bh, 0x90101014);
        else p.slot(bx - 1, by - 1, bw + 2, bh + 2, Paint.BODY);
        p.g.enableScissor(bx, by, bx + bw, by + bh);
        boolean live = p.live;
        if (dialog != null) p.live = false;
        body(p, bx + 4, by + 4, bw - 8, bh - 8);
        p.live = live;
        if (dialog != null) dialog(p, bx, by, bw, bh);
        p.g.disableScissor();
        for (int i = 0; i < 3; i++) p.g.fill(x + w - 5 - 2 * i, y + h - 4, x + w - 4 - 2 * i, y + h - 3, Paint.INK);
    }

    private int control(Paint p, int cx, String label, char glyph, boolean on, Runnable action) {
        int cy = y + 4;
        boolean hot = p.over(cx, cy, 11, 11);
        p.raised(cx, cy, 11, 11, on ? 0xFF3C8527 : glyph == 'x' && hot ? 0xFFA33A32 : 0xFF6C6C6C, hot, true);
        int c = Ui.WHITE;
        switch (glyph) {
            case 'x' -> {
                for (int i = 0; i < 5; i++) {
                    p.g.fill(cx + 3 + i, cy + 3 + i, cx + 4 + i, cy + 4 + i, c);
                    p.g.fill(cx + 7 - i, cy + 3 + i, cx + 8 - i, cy + 4 + i, c);
                }
            }
            case '+' -> p.g.outline(cx + 3, cy + 3, 5, 5, c);
            case '-' -> p.g.fill(cx + 3, cy + 6, cx + 8, cy + 7, c);
            default -> {
                p.g.fill(cx + 4, cy + 3, cx + 7, cy + 6, c);
                p.g.fill(cx + 5, cy + 6, cx + 6, cy + 8, c);
            }
        }
        if (hot) p.tip = label;
        p.hit(cx, cy, 11, 11, label, (e, twice) -> action.run());
        return cx - 13;
    }

    private void dialog(Paint p, int bx, int by, int bw, int bh) {
        Dialog d = dialog;
        // Sub intrebare nu se mai poate apasa nimic din fereastra.
        hits.removeIf(k -> k.y() >= by);
        p.g.fill(bx, by, bx + bw, by + bh, 0xB0080A10);
        int dw = Math.min(230, bw - 12);
        var lines = p.font.split(Component.literal(d.question()), dw - 16);
        int dh = 34 + lines.size() * 10 + (d.field() == null ? 0 : 18);
        int dx = bx + (bw - dw) / 2;
        int dy = by + (bh - dh) / 2;
        p.toast(dx, dy, dw, dh, Ui.GOLD);
        int ty = dy + 7;
        for (var l : lines) {
            p.g.text(p.font, l, dx + 8, ty, Ui.WHITE, false);
            ty += 10;
        }
        if (d.field() != null) d.field().draw(p, this, dx + 8, ty + 1, dw - 16, 14);
        int half = (dw - 20) / 2;
        p.button(t("Renunță"), null, dx + 8, dy + dh - 20, half, 14, Paint.EDGE, true, this::cancel);
        p.button(d.yes(), null, dx + 12 + half, dy + dh - 20, half, 14, Ui.GOLD, true, this::accept);
    }

    private void cancel() {
        dialog = null;
        focus(null);
    }

    void click(MouseButtonEvent e, boolean twice) {
        focus(null);
        for (int i = hits.size() - 1; i >= 0; i--) {
            if (hits.get(i).contains(e.x(), e.y())) {
                hits.get(i).click().run(e, twice);
                return;
            }
        }
    }

    boolean keyDown(KeyEvent e) {
        if (dialog != null && e.key() == InputConstants.KEY_ESCAPE) {
            cancel();
            return true;
        }
        boolean enter = e.key() == InputConstants.KEY_RETURN || e.key() == InputConstants.KEY_NUMPADENTER;
        if (dialog != null && dialog.field() == null) {
            if (enter) accept();
            return true;
        }
        if (focused != null && enter && focused.enter != null) {
            focused.enter.run();
            return true;
        }
        if (dialog == null && key(e)) return true;
        return focused != null && focused.box.keyPressed(e);
    }

    boolean charDown(CharacterEvent e) {
        if (focused != null) return focused.box.charTyped(e);
        if (dialog != null) return false;
        if (e.codepoint() >= 32 && e.codepoint() != 127) typed(e.codepointAsString());
        return true;
    }

    boolean typingIn(Field f) {
        return focused == f;
    }

    boolean typing() {
        return focused != null;
    }
}
