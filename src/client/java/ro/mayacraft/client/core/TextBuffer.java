package ro.mayacraft.client.core;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/** Textul din editor: cursor, selectie si undo. Sfarsitul de linie original (CRLF sau LF) se pastreaza. */
public final class TextBuffer {
    private static final int MAX_UNDO = 200;

    private record Snapshot(List<String> lines, int row, int col) {}

    private final String eol;
    private List<String> lines;
    private int row;
    private int col;
    private int markRow;
    private int markCol;
    private final Deque<Snapshot> undo = new ArrayDeque<>();
    private final Deque<Snapshot> redo = new ArrayDeque<>();
    private boolean typing;
    private int version;

    public TextBuffer(String text) {
        eol = text.contains("\r\n") ? "\r\n" : "\n";
        lines = split(text);
    }

    private static List<String> split(String s) {
        return new ArrayList<>(List.of(s.replace("\r\n", "\n").split("\n", -1)));
    }

    public String text() {
        return String.join(eol, lines);
    }

    /** Creste la fiecare schimbare de text. */
    public int version() {
        return version;
    }

    public int size() {
        return lines.size();
    }

    public String line(int i) {
        return lines.get(i);
    }

    public int row() {
        return row;
    }

    public int col() {
        return col;
    }

    public boolean selected() {
        return row != markRow || col != markCol;
    }

    /** {rand, coloana, rand, coloana}, in ordine. */
    public int[] selection() {
        return row < markRow || row == markRow && col < markCol ? new int[] {row, col, markRow, markCol} : new int[] {markRow, markCol, row, col};
    }

    public String copy() {
        int[] s = selection();
        if (s[0] == s[2]) return lines.get(s[0]).substring(s[1], s[3]);
        StringBuilder b = new StringBuilder(lines.get(s[0]).substring(s[1]));
        for (int i = s[0] + 1; i < s[2]; i++) b.append('\n').append(lines.get(i));
        return b.append('\n').append(lines.get(s[2]), 0, s[3]).toString();
    }

    public void moveTo(int r, int c, boolean select) {
        row = Math.clamp(r, 0, lines.size() - 1);
        col = Math.clamp(c, 0, lines.get(row).length());
        // Nu ramanem in mijlocul unui emoji.
        if (col > 0 && col < lines.get(row).length() && Character.isLowSurrogate(lines.get(row).charAt(col))) col--;
        if (!select) {
            markRow = row;
            markCol = col;
        }
        typing = false;
    }

    public void left(boolean select) {
        if (selected() && !select) {
            int[] s = selection();
            moveTo(s[0], s[1], false);
        } else if (col > 0) {
            moveTo(row, lines.get(row).offsetByCodePoints(col, -1), select);
        } else if (row > 0) {
            moveTo(row - 1, Integer.MAX_VALUE, select);
        }
    }

    public void right(boolean select) {
        if (selected() && !select) {
            int[] s = selection();
            moveTo(s[2], s[3], false);
        } else if (col < lines.get(row).length()) {
            moveTo(row, lines.get(row).offsetByCodePoints(col, 1), select);
        } else if (row < lines.size() - 1) {
            moveTo(row + 1, 0, select);
        }
    }

    public void selectAll() {
        markRow = 0;
        markCol = 0;
        row = lines.size() - 1;
        col = lines.get(row).length();
        typing = false;
    }

    private void remember(boolean letter) {
        // Literele scrise una dupa alta se anuleaza impreuna.
        if (!letter || !typing) {
            undo.addLast(new Snapshot(new ArrayList<>(lines), row, col));
            if (undo.size() > MAX_UNDO) undo.removeFirst();
        }
        redo.clear();
        version++;
    }

    private void cut() {
        int[] s = selection();
        String joined = lines.get(s[0]).substring(0, s[1]) + lines.get(s[2]).substring(s[3]);
        lines.subList(s[0], s[2] + 1).clear();
        lines.add(s[0], joined);
        moveTo(s[0], s[1], false);
    }

    public void insert(String text) {
        boolean letter = text.codePointCount(0, text.length()) == 1 && !text.equals("\n") && !selected();
        remember(letter);
        cut();
        List<String> add = split(text);
        String before = lines.get(row).substring(0, col);
        String after = lines.get(row).substring(col);
        int last = add.size() - 1;
        int end = add.get(last).length() + (last == 0 ? col : 0);
        add.set(0, before + add.getFirst());
        add.set(last, add.get(last) + after);
        lines.remove(row);
        lines.addAll(row, add);
        moveTo(row + last, end, false);
        typing = letter;
    }

    /** Enter: randul nou pastreaza spatiile de la inceput, important in YAML. */
    public void newLine() {
        String l = lines.get(selection()[0]);
        int n = 0;
        while (n < l.length() && n < selection()[1] && l.charAt(n) == ' ') n++;
        insert("\n" + " ".repeat(n));
    }

    public void erase(boolean forward) {
        if (!selected()) {
            if (forward) right(true);
            else left(true);
        }
        if (!selected()) return;
        remember(false);
        cut();
    }

    public void undo() {
        swap(undo, redo);
    }

    public void redo() {
        swap(redo, undo);
    }

    private void swap(Deque<Snapshot> from, Deque<Snapshot> to) {
        if (from.isEmpty()) return;
        to.addLast(new Snapshot(lines, row, col));
        Snapshot s = from.removeLast();
        lines = s.lines();
        version++;
        moveTo(s.row(), s.col(), false);
    }

    /** Selecteaza urmatoarea aparitie dupa cursor, de la capat daca nu mai este niciuna. */
    public boolean find(String what) {
        if (what.isEmpty()) return false;
        String need = what.toLowerCase(java.util.Locale.ROOT);
        for (int i = 0; i <= lines.size(); i++) {
            int r = (row + i) % lines.size();
            int at = lines.get(r).toLowerCase(java.util.Locale.ROOT).indexOf(need, i == 0 ? col : 0);
            if (at >= 0 && at + need.length() <= lines.get(r).length()) {
                moveTo(r, at, false);
                moveTo(r, at + need.length(), true);
                return true;
            }
        }
        return false;
    }
}
