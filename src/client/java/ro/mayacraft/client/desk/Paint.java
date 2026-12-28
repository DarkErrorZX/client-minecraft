package ro.mayacraft.client.desk;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.MouseButtonEvent;
import ro.mayacraft.client.ui.Ui;

/** Deseneaza elementele biroului si tine minte unde se poate da click in cadrul curent. */
final class Paint {
    static final int BODY = 0xFF12161F;
    static final int BAR = 0xFF1B2130;
    static final int FIELD = 0xFF0A0D14;
    static final int EDGE = 0xFF39445A;
    static final int HOVER = 0xFF2A3347;
    static final int DIM = 0xFF7F8A9C;
    static final int BLUE = 0xFF7DA8FF;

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

    void text(String s, int x, int y, int w, int color) {
        g.text(font, Ui.fit(font, s, w), x, y, color, false);
    }

    /** Buton mic cu iconita; numele apare la hover. */
    void tool(String icon, String label, int x, int y, int size, int edge, boolean active, Runnable action) {
        boolean hot = active && over(x, y, size, size);
        box(x, y, size, size, hot ? HOVER : BAR, hot ? Ui.GOLD : edge);
        Ui.icon(g, icon, x + 2, y + 2, size - 4);
        if (!active) g.fill(x + 1, y + 1, x + size - 1, y + size - 1, 0xA0121620);
        if (over(x, y, size, size)) tip = label;
        if (active) hit(x, y, size, size, label, (e, twice) -> action.run());
    }

    void button(String text, String icon, int x, int y, int w, int h, int tone, boolean active, Runnable action) {
        boolean hot = active && over(x, y, w, h);
        g.fill(x, y, x + w, y + h, BAR);
        box(x, y, w, h, active ? (tone & 0xFFFFFF) | (hot ? 0x60000000 : 0x28000000) : BAR, active ? tone : EDGE);
        int is = icon == null ? 0 : h - 4;
        String shown = Ui.fit(font, text, w - 6 - is);
        int left = x + (w - font.width(shown) - (is == 0 ? 0 : is + 2)) / 2;
        if (icon != null) Ui.icon(g, icon, left, y + 2, is);
        g.text(font, shown, left + (is == 0 ? 0 : is + 2), y + (h - 8) / 2 + (h % 2), active ? Ui.WHITE : DIM, false);
        if (active) hit(x, y, w, h, text, (e, twice) -> action.run());
    }

    /** Bara de derulare; first = primul rand vizibil. */
    void scrollbar(int x, int y, int h, int first, int rows, int total) {
        if (total <= rows) return;
        int size = Math.max(8, h * rows / total);
        int at = y + (h - size) * Math.min(first, total - rows) / (total - rows);
        g.fill(x, at, x + 2, at + size, 0xFF5B6880);
    }
}
