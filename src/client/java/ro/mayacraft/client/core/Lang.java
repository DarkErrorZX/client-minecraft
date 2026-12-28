package ro.mayacraft.client.core;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Limbile clientului. Textul romanesc din cod este cheia; traducerile stau in limbi/texte.txt, cate un rand de text. */
public final class Lang {
    private static final Map<String, List<String>> TABLE = new HashMap<>();
    /** Codurile, in ordinea coloanelor: ro, en, ... */
    public static final List<String> CODES;
    /** Numele fiecarei limbi, scris in limba ei. */
    public static final List<String> NAMES;
    private static volatile int now;

    static {
        try (InputStream in = Lang.class.getResourceAsStream("/assets/mayacraft/limbi/texte.txt")) {
            List<List<String>> rows = new String(in.readAllBytes(), StandardCharsets.UTF_8).lines().filter(l -> !l.isBlank()).map(l -> List.of(l.split(" \\| "))).toList();
            CODES = rows.get(0);
            NAMES = rows.get(1);
            for (List<String> r : rows.subList(2, rows.size())) TABLE.put(r.getFirst(), r);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private Lang() {}

    public static void use(String code) {
        now = Math.max(0, CODES.indexOf(code));
    }

    public static String code() {
        return CODES.get(now);
    }

    /** Un text fara traducere ramane cum este. {0}, {1} se inlocuiesc cu valorile date. */
    public static String t(String ro, Object... values) {
        List<String> row = TABLE.get(ro);
        String s = row == null ? ro : row.get(now);
        // O singura trecere: o valoare care contine ea insasi {1} (un nume de fisier) nu se inlocuieste din nou.
        if (values.length == 0) return s;
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            int v = s.charAt(i) == '{' && i + 2 < s.length() && s.charAt(i + 2) == '}' ? s.charAt(i + 1) - '0' : -1;
            if (v >= 0 && v < values.length) {
                b.append(values[v]);
                i += 2;
            } else {
                b.append(s.charAt(i));
            }
        }
        return b.toString();
    }

    /** Pentru erorile primite gata scrise: "Eroare de la panel: 500" foloseste randul "Eroare de la panel: {0}". */
    public static String error(String ro) {
        int at = ro.lastIndexOf(": ");
        String pattern = at < 0 ? "" : ro.substring(0, at) + ": {0}";
        return !TABLE.containsKey(ro) && TABLE.containsKey(pattern) ? t(pattern, ro.substring(at + 2)) : t(ro);
    }

    static boolean known(String ro) {
        return TABLE.containsKey(ro);
    }

    static List<List<String>> rows() {
        return List.copyOf(TABLE.values());
    }
}
