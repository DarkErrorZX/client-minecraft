package ro.mayacraft.client.desk;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.resources.Identifier;
import ro.mayacraft.client.ui.Ui;

/** Deseneaza elementele biroului si tine minte unde se poate da click in cadrul curent. */
final class Paint {
    static final int BODY = 0xFF1D1D22;
    static final int BAR = 0xFF2C2C33;
    static final int FIELD = 0xFF08080A;
    static final int EDGE = 0xFF6A6A72;
    static final int HOVER = 0xFF3E3E48;
    static final int DIM = 0xFF9A9AA4;
    static final int BLUE = 0xFF7DA8FF;
    /** Griul containerelor din joc, cu marginea luminata, cea umbrita si textul de pe el. */
    static final int STONE = 0xFFC6C6C6;
    static final int SHADE = 0xFF555555;
    static final int SLOT = 0xFF8B8B8B;
    static final int SLOT_SHADE = 0xFF373737;
    static final int INK = 0xFF404040;

    interface Click {
        void run(MouseButtonEvent e, boolean twice);
    }

    record Hit(int x, int y, int w, int h, String label, Click click) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    final GuiGraphicsExtractor g;
    final Font font = Minecraft.getInstance().font;
    final int mx;
    final int my;
    /** Unde se inregistreaza clickurile; se schimba la fiecare fereastra. */
    List<Hit> hits = new ArrayList<>();
    /** Mouse-ul este deasupra partii desenate acum. */
    boolean live;
    String tip;

    Paint(GuiGraphicsExtractor g, int mx, int my) {
        this.g = g;
        this.mx = mx;
        this.my = my;
    }

    boolean over(int x, int y, int w, int h) {
        return live && mx >= x && mx < x + w && my >= y && my < y + h;
    }

    void hit(int x, int y, int w, int h, String label, Click click) {
        hits.add(new Hit(x, y, w, h, label, click));
    }

    void box(int x, int y, int w, int h, int fill, int edge) {
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, fill);
        g.outline(x, y, w, h, edge);
    }

    /** Rama ca la cufar: contur negru cu colturi taiate, lumina sus si umbra jos. */
    void container(int x, int y, int w, int h, int alpha) {
        int a = alpha << 24 | 0xFFFFFF;
        g.fill(x + 1, y, x + w - 1, y + h, alpha << 24);
        g.fill(x, y + 1, x + w, y + h - 1, alpha << 24);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, SHADE & a);
        g.fill(x + 1, y + 1, x + w - 3, y + h - 3, a);
        g.fill(x + 3, y + 3, x + w - 3, y + h - 3, STONE & a);
    }

    /** Loc scufundat in rama, ca sloturile din inventar. */
    void slot(int x, int y, int w, int h, int fill) {
        g.fill(x, y, x + w, y + h, 0xFFFFFFFF);
        g.fill(x, y, x + w - 1, y + h - 1, SLOT_SHADE);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, fill);
    }

    /** Panou inchis, ca mesajele de realizari din joc. */
    void toast(int x, int y, int w, int h, int ring) {
        g.fill(x + 1, y, x + w - 1, y + h, 0xFF000000);
        g.fill(x, y + 1, x + w, y + h - 1, 0xFF000000);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, ring);
        g.fill(x + 3, y + 3, x + w - 3, y + h - 3, 0xFF212121);
    }

    /** Buton in relief, ca ale jocului. */
    void raised(int x, int y, int w, int h, int base, boolean hot, boolean active) {
        g.fill(x, y, x + w, y + h, hot ? 0xFFFFFFFF : 0xFF000000);
        int c = active ? hot ? mix(base, 0xFFFFFF, 0.18f) : base : 0xFF303034;
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, mix(c, 0xFFFFFF, active ? 0.35f : 0.08f));
        g.fill(x + 2, y + 2, x + w - 1, y + h - 1, mix(c, 0, 0.35f));
        g.fill(x + 2, y + 2, x + w - 2, y + h - 3, c);
    }

    static int mix(int a, int b, float k) {
        int out = 0xFF;
        for (int s = 16; s >= 0; s -= 8) out = out << 8 | Math.round((a >> s & 255) * (1 - k) + (b >> s & 255) * k);
        return out;
    }

    private static int base(int tone) {
        return switch (tone) {
            case Ui.GREEN -> 0xFF3C8527;
            case Ui.RED -> 0xFFA33A32;
            case Ui.GOLD -> 0xFFB07A22;
            case BLUE -> 0xFF4565A5;
            default -> 0xFF6C6C6C;
        };
    }

    /** "item/..." si "block/..." sunt texturile jocului, deci arata ca in pachetul de texturi al jucatorului. */
    void icon(String name, int x, int y, int size) {
        if (name.indexOf('/') < 0) Ui.icon(g, name, x, y, size);
        else Ui.image(g, Identifier.withDefaultNamespace("textures/" + name + ".png"), x, y, size, size, 16, 16);
    }

    void text(String s, int x, int y, int w, int color) {
        g.text(font, Ui.fit(font, s, w), x, y, color, false);
    }

    /** Buton mic cu iconita; numele apare la hover. */
    void tool(String icon, String label, int x, int y, int size, boolean active, Runnable action) {
        boolean hot = active && over(x, y, size, size);
        raised(x, y, size, size, 0xFF6C6C6C, hot, active);
        // Texturile jocului au 16 puncte: la marimea lor raman clare.
        int is = size >= 18 && icon.indexOf('/') > 0 ? 16 : size - 4;
        icon(icon, x + (size - is) / 2, y + (size - is) / 2, is);
        if (!active) g.fill(x + 1, y + 1, x + size - 1, y + size - 1, 0xA0202024);
        if (over(x, y, size, size)) tip = label;
        if (active) hit(x, y, size, size, label, (e, twice) -> action.run());
    }

    void button(String text, String icon, int x, int y, int w, int h, int tone, boolean active, Runnable action) {
        boolean hot = active && over(x, y, w, h);
        raised(x, y, w, h, base(tone), hot, active);
        int is = icon == null ? 0 : h - 5;
        int gap = is == 0 ? 0 : 3;
        String shown = Ui.fit(font, text, w - 6 - is - gap);
        if (!shown.equals(text) && over(x, y, w, h)) tip = text;
        int left = x + (w - font.width(shown) - is - gap) / 2;
        if (icon != null) icon(icon, left, y + 2, is);
        g.text(font, shown, left + is + gap, y + (h - 9) / 2, active ? hot ? 0xFFFFFFA0 : Ui.WHITE : 0xFF8A8A90, active);
        if (active) hit(x, y, w, h, text, (e, twice) -> action.run());
    }

    /** Bara ca aceea de experienta, impartita in bucati. */
    void bar(int x, int y, int w, double k, int color) {
        g.fill(x, y, x + w, y + 5, 0xFF000000);
        g.fill(x + 1, y + 1, x + w - 1, y + 4, 0xFF3A3A3F);
        int full = (int) ((w - 2) * Math.clamp(k, 0, 1));
        g.fill(x + 1, y + 1, x + 1 + full, y + 4, mix(color, 0, 0.25f));
        g.fill(x + 1, y + 1, x + 1 + full, y + 2, color);
        for (int i = 1; i < 10; i++) g.fill(x + w * i / 10, y + 1, x + w * i / 10 + 1, y + 4, 0x80000000);
    }

    /** Bara de derulare; first = primul rand vizibil. */
    void scrollbar(int x, int y, int h, int first, int rows, int total) {
        if (total <= rows) return;
        int size = Math.max(8, h * rows / total);
        int at = y + (h - size) * Math.min(first, total - rows) / (total - rows);
        g.fill(x, at, x + 2, at + size, SLOT);
        g.fill(x, at, x + 1, at + size - 1, STONE);
    }
}
