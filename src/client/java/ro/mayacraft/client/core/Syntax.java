package ro.mayacraft.client.core;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Culorile din editor pentru properties, YAML, JSON si altele asemanatoare. Lucreaza pe cate un rand. */
public final class Syntax {
    private static final int KEY = 0xFFCE6E;
    private static final int STRING = 0x9BE2A8;
    private static final int NUMBER = 0x7FE3F0;
    private static final int WORD = 0xD59BFF;
    private static final int COMMENT = 0x7C8798;
    private static final Pattern TOKEN = Pattern.compile(
            "(?<string>\"(?:[^\"\\\\]|\\\\.)*+\"|'[^']*+')|(?<comment>(?:^|(?<=\\s))(?:#|//).*)|(?<word>\\b(?:true|false|null|yes|no|on|off)\\b)|(?<number>(?<![\\w.-])-?\\d++(?:\\.\\d++)?(?![\\w.-]))");
    private static final Pattern YAML_KEY = Pattern.compile("^\\s*(?:- )?[^\\s#:\"'\\[{][^:#]*(?=:(?:\\s|$))");
    private static final Pattern PROPERTY = Pattern.compile("^[^#!=:\\s][^=]*(?==)");
    private static final Pattern JSON_KEY = Pattern.compile("\\G\"(?:[^\"\\\\]|\\\\.)*+\"(?=\\s*:)");

    private Syntax() {}

    public static List<Ansi.Run> color(String file, String line) {
        String type = file.substring(file.lastIndexOf('.') + 1).toLowerCase(java.util.Locale.ROOT);
        List<Ansi.Run> out = new ArrayList<>();
        int from = 0;
        boolean json = type.startsWith("json") || type.equals("mcmeta");
        if (!json) {
            Matcher k = (type.equals("yml") || type.equals("yaml") ? YAML_KEY : PROPERTY).matcher(line);
            if (k.find()) {
                add(out, k.group(), KEY);
                from = k.end();
            }
        }
        Matcher m = TOKEN.matcher(line);
        int at = from;
        while (m.find(at)) {
            add(out, line.substring(from, m.start()), Ansi.PLAIN);
            int color = m.group("string") != null ? json && JSON_KEY.matcher(line).region(m.start(), line.length()).find() ? KEY : STRING
                    : m.group("comment") != null ? COMMENT : m.group("word") != null ? WORD : NUMBER;
            add(out, m.group(), color);
            from = at = m.end();
        }
        add(out, line.substring(from), Ansi.PLAIN);
        return out;
    }

    private static void add(List<Ansi.Run> out, String s, int color) {
        if (!s.isEmpty()) out.add(new Ansi.Run(s, color));
    }
}
