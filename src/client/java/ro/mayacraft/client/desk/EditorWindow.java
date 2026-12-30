package ro.mayacraft.client.desk;

import static ro.mayacraft.client.core.Lang.t;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import ro.mayacraft.client.Host;
import ro.mayacraft.client.core.Ansi;
import ro.mayacraft.client.core.Lang;
import ro.mayacraft.client.core.PanelClient;
import ro.mayacraft.client.core.Syntax;
import ro.mayacraft.client.core.TextBuffer;
import ro.mayacraft.client.ui.Ui;

/** Editor de text cu culori, undo, cautare si salvare direct pe server. */
final class EditorWindow extends Window {
    private static final int LINE = 10;
    private static final int MAX_DRAWN = 400;
    private static final int MAX_COLORED = 4000;
    final String path;
    private final String file;
    private final Field search = new Field("Caută, apoi Enter", 100, null, this::find);
    private TextBuffer text;
    /** Ce era pe server la ultima citire sau salvare. */
    private String original = "";
    private int savedVersion;
    private String message = "Se încarcă...";
    private boolean busy;
    private int first;
    private int firstCol;
    private int visible = 1;
    private int textX;
    private int textY;
    private int textW = 100;

    EditorWindow(PanelClient client, PanelClient.Server server, String path) {
        super(client, server, "item/writable_book");
        this.path = path;
        this.file = path.substring(path.lastIndexOf('/') + 1);
        load();
    }

    @Override
    String title() {
        return file.replaceAll("[\\p{Cntrl}\\p{Cf}\u00a7]", "") + " - " + server.name();
    }

    @Override
    boolean dirty() {
        return text != null && text.version() != savedVersion;
    }

    void load() {
        Host.async(() -> client.read(server.id(), path), s -> {
            original = s;
            text = new TextBuffer(s);
            savedVersion = text.version();
            message = "";
        }, why -> message = why);
    }

    private void save() {
        if (text == null || busy || !dirty()) return;
        busy = true;
        message = "Se salvează...";
        // Altcineva (sau serverul) poate schimba fisierul intre timp; nu il inlocuim pe ascuns.
        Host.async(() -> client.read(server.id(), path), now -> {
            busy = false;
            message = "";
            if (now.equals(original)) write();
            else ask(t("Fișierul s-a schimbat pe server între timp. Îl înlocuiești cu varianta ta?"), t("Înlocuiește"), this::write);
        }, why -> {
            busy = false;
            message = t("Nu s-a salvat: {0}", Lang.error(why));
            Desk.toast(message, true);
        });
    }

    private void write() {
        if (busy) return;
        busy = true;
        String now = text.text();
        int version = text.version();
        Host.async(() -> {
            client.write(server.id(), path, now);
            return true;
        }, ok -> {
            busy = false;
            original = now;
            savedVersion = version;
            message = "";
            Desk.toast(t("Salvat: {0}", title()), false);
        }, why -> {
            busy = false;
            message = t("Nu s-a salvat: {0}", Lang.error(why));
            Desk.toast(message, true);
        });
    }

    private void find() {
        if (text != null && !text.find(search.get())) Desk.toast(t("Nu am găsit textul."), true);
        reveal();
    }

    /** Fara coduri de culoare: semnul § trebuie sa se vada ca orice litera. */
    private static FormattedCharSequence seq(String s, int rgb) {
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            b.append(c == '\t' ? '»' : c < 32 || c == 127 || Character.getType(c) == Character.FORMAT ? '·' : c);
        }
        return FormattedCharSequence.forward(b.toString(), Style.EMPTY.withColor(rgb));
    }

    private static int width(String s) {
        return Minecraft.getInstance().font.width(seq(s, 0));
    }

    private int columnAt(int row, double px) {
        String l = text.line(row);
        int c = Math.min(firstCol, l.length());
        double at = 0;
        while (c < l.length()) {
            int n = Character.charCount(l.codePointAt(c));
            int cw = width(l.substring(c, c + n));
            if (at + cw / 2.0 > px) break;
            at += cw;
            c += n;
        }
        return c;
    }

    private void cursorTo(double mx, double my, boolean select) {
        int row = Math.clamp(first + (int) Math.floor((my - textY) / LINE), 0, text.size() - 1);
        text.moveTo(row, columnAt(row, mx - textX), select);
        reveal();
    }

    private void reveal() {
        if (text == null) return;
        if (text.row() < first) first = text.row();
        if (text.row() >= first + visible) first = text.row() - visible + 1;
        if (text.col() < firstCol) firstCol = Math.max(0, text.col() - 8);
        String l = text.line(text.row());
        while (firstCol < text.col() && (text.col() - firstCol > MAX_DRAWN || width(l.substring(firstCol, text.col())) > textW - 6)) firstCol += Math.max(1, (text.col() - firstCol) / 8);
    }

    @Override
    void drag(double mx, double my) {
        if (text != null && !typing()) cursorTo(mx, my, true);
    }

    @Override
    void wheel(int d) {
        if (text != null) first = Math.clamp(first - d * 3, 0, Math.max(0, text.size() - visible));
    }

    @Override
    boolean writes() {
        return text != null;
    }

    @Override
    void typed(String s) {
        if (text == null) return;
        text.insert(s);
        reveal();
    }

    @Override
    boolean key(KeyEvent e) {
        if (text == null) return false;
        boolean control = e.hasControlDownWithQuirk() && !e.hasAltDown();
        if (control && e.shortcutKey() == 's') {
            save();
            return true;
        }
        if (control && e.shortcutKey() == 'f') {
            focus(search);
            return true;
        }
        if (typing()) {
            if (e.key() != InputConstants.KEY_ESCAPE) return false;
            focus(null);
            return true;
        }
        boolean shift = e.hasShiftDown();
        var clip = Minecraft.getInstance().keyboardHandler;
        if (e.isSelectAll()) text.selectAll();
        else if (e.isCopy() || e.isCut()) {
            if (text.selected()) {
                clip.setClipboard(text.copy());
                if (e.isCut()) text.erase(true);
            }
        } else if (e.isPaste()) text.insert(clip.getClipboard());
        else if (control && e.shortcutKey() == 'z' && !shift) text.undo();
        else if (control && (e.shortcutKey() == 'y' || e.shortcutKey() == 'z')) text.redo();
        else switch (e.key()) {
            case InputConstants.KEY_LEFT -> text.left(shift);
            case InputConstants.KEY_RIGHT -> text.right(shift);
            case InputConstants.KEY_UP -> text.moveTo(text.row() - 1, text.col(), shift);
            case InputConstants.KEY_DOWN -> text.moveTo(text.row() + 1, text.col(), shift);
            case InputConstants.KEY_PAGEUP -> text.moveTo(text.row() - visible, text.col(), shift);
            case InputConstants.KEY_PAGEDOWN -> text.moveTo(text.row() + visible, text.col(), shift);
            case InputConstants.KEY_HOME -> text.moveTo(control ? 0 : text.row(), 0, shift);
            case InputConstants.KEY_END -> text.moveTo(control ? text.size() : text.row(), Integer.MAX_VALUE, shift);
            case InputConstants.KEY_BACKSPACE -> text.erase(false);
            case InputConstants.KEY_DELETE -> text.erase(true);
            case InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER -> text.newLine();
            case InputConstants.KEY_TAB -> text.insert("  ");
            default -> {
                return false;
            }
        }
        reveal();
        return true;
    }

    @Override
    void body(Paint p, int x, int y, int w, int h) {
        Font font = p.font;
        p.button(t("Salvează"), "save", x, y, 84, 18, Ui.GREEN, dirty() && !busy, this::save);
        p.tool("item/nether_star", t("Cere AI-ului să schimbe fișierul"), x + 86, y, 18, true, () -> Desk.ai(server, path));
        int sw = Math.min(140, w / 3);
        search.draw(p, this, x + w - sw, y + 1, sw, 16);
        p.g.text(font, PanelTexts.end(font, path, w - sw - 116), x + 109, y + 5, Paint.DIM, false);
        int top = y + 21;
        int bottom = y + h - 12;
        p.g.fill(x, top, x + w, bottom, 0xFF08080A);
        if (text == null) {
            p.text(Lang.error(message), x + 6, top + 6, w - 12, Ui.MUTED);
            return;
        }
        int gutter = font.width(String.valueOf(text.size())) + 8;
        visible = Math.max(1, (bottom - top - 3) / LINE);
        first = Math.clamp(first, 0, Math.max(0, text.size() - visible));
        textX = x + gutter + 3;
        textY = top + 2;
        textW = w - gutter - 8;
        p.g.fill(x, top, x + gutter, bottom, 0xFF232328);
        p.hit(x, top, w, bottom - top, "Text", (e, twice) -> {
            cursorTo(e.x(), e.y(), e.hasShiftDown());
            if (twice) word();
        });
        int[] sel = text.selection();
        p.g.enableScissor(x, top, x + w - 4, bottom);
        for (int i = first; i < Math.min(text.size(), first + visible); i++) {
            int ry = textY + (i - first) * LINE;
            String number = String.valueOf(i + 1);
            boolean here = i == text.row();
            if (here) p.g.fill(x + gutter, ry - 1, x + w, ry + LINE - 1, 0x16FFFFFF);
            p.g.text(font, number, x + gutter - 4 - font.width(number), ry, here ? Ui.GOLD : 0xFF566078, false);
            String l = text.line(i);
            int from = Math.min(firstCol, l.length());
            int to = Math.min(l.length(), from + MAX_DRAWN);
            if (text.selected() && i >= sel[0] && i <= sel[2]) {
                int a = Math.clamp(i == sel[0] ? sel[1] : 0, from, to);
                int b = Math.clamp(i == sel[2] ? sel[3] : l.length(), from, to);
                int sx = textX + width(l.substring(from, a));
                p.g.fill(sx, ry - 1, sx + width(l.substring(a, b)) + (i < sel[2] ? 4 : 0), ry + LINE - 1, 0x805A7FD0);
            }
            List<FormattedCharSequence> parts = new ArrayList<>();
            int at = 0;
            for (Ansi.Run r : l.length() > MAX_COLORED ? List.of(new Ansi.Run(l, Ansi.PLAIN)) : Syntax.color(file, l)) {
                int a = Math.max(from, at);
                int b = Math.min(to, at + r.text().length());
                if (a < b) parts.add(seq(l.substring(a, b), r.rgb()));
                at += r.text().length();
            }
            p.g.text(font, FormattedCharSequence.composite(parts), textX, ry, Ui.WHITE, false);
            if (here && text.col() >= from && text.col() <= to && System.currentTimeMillis() / 500 % 2 == 0 && !typing()) {
                int cx = textX + width(l.substring(from, text.col()));
                p.g.fill(cx, ry - 1, cx + 1, ry + LINE - 1, Ui.GOLD);
            }
        }
        p.g.disableScissor();
        p.scrollbar(x + w - 3, top, bottom - top, first, visible, text.size());
        String pos = t("Rând {0}, coloana {1}", text.row() + 1, text.col() + 1);
        p.g.text(font, pos, x + w - font.width(pos), y + h - 8, Paint.DIM, false);
        p.text(message.isEmpty() ? dirty() ? t("Nesalvat. Ctrl+S salvează.") : t("Salvat pe server.") : t(message), x + 1, y + h - 8, w - font.width(pos) - 10, dirty() ? Ui.GOLD : Paint.DIM);
    }

    private void word() {
        String l = text.line(text.row());
        int a = text.col();
        int b = a;
        while (a > 0 && Character.isLetterOrDigit(l.charAt(a - 1))) a--;
        while (b < l.length() && Character.isLetterOrDigit(l.charAt(b))) b++;
        int row = text.row();
        text.moveTo(row, a, false);
        text.moveTo(row, b, true);
    }
}
