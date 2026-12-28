package ro.mayacraft.client.core;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Transforma culorile de terminal din consola in bucati de text colorat. */
public final class Ansi {
    public record Run(String text, int rgb) {}

    public static final int PLAIN = 0xD8DEE8;
    private static final Pattern CODE = Pattern.compile("\u001b\\[([0-9;?]*)([A-Za-z])|\u001b\\][^\u0007]*\u0007|\u001b.");
    private static final int[] COLORS = {0x6B7280, 0xF87171, 0x86E8B8, 0xFFCE6E, 0x7DA8FF, 0xD59BFF, 0x7FE3F0, 0xE6EAF0};

    private Ansi() {}

    public static List<Run> parse(String line) {
        List<Run> out = new ArrayList<>();
        Matcher m = CODE.matcher(line);
        int from = 0;
        int color = PLAIN;
        while (m.find()) {
            add(out, line.substring(from, m.start()), color);
            from = m.end();
            if ("m".equals(m.group(2))) color = color(m.group(1).split(";"), color);
        }
        add(out, line.substring(from), color);
        return out;
    }

    /** Textul fara culori. */
    public static String plain(String line) {
        StringBuilder b = new StringBuilder();
        for (Run r : parse(line)) b.append(r.text());
        return b.toString();
    }

    private static void add(List<Run> out, String s, int color) {
        String clean = s.replace("\t", "  ").replaceAll("\\p{Cntrl}", "");
        if (!clean.isEmpty()) out.add(new Run(clean, color));
    }

    private static int color(String[] codes, int color) {
        try {
            for (int i = 0; i < codes.length; i++) {
                int c = codes[i].isEmpty() ? 0 : Integer.parseInt(codes[i]);
                if (c == 0 || c == 39) color = PLAIN;
                else if (c >= 30 && c <= 37) color = COLORS[c - 30];
                else if (c >= 90 && c <= 97) color = COLORS[c - 90];
                else if (c == 38 && i + 4 < codes.length && codes[i + 1].equals("2")) {
                    int rgb = 0;
                    for (int k = 2; k < 5; k++) rgb = rgb << 8 | Math.clamp(Integer.parseInt(codes[i + k]), 0, 255);
                    color = rgb == 0 ? COLORS[0] : rgb;
                    i += 4;
                } else if (c == 38 || c == 48) i += i + 1 < codes.length && codes[i + 1].equals("2") ? 4 : 2;
            }
        } catch (NumberFormatException e) {
            return color;
        }
        return color;
    }
}
