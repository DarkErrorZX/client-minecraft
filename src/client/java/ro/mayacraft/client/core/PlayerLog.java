package ro.mayacraft.client.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Afla cine e pe server si datele jucatorilor doar din randurile consolei, fara plugin. */
public final class PlayerLog {
    /** Singurele nume pe care le punem in comenzi. Punctul sau steluta din fata vin de la jucatorii Bedrock. */
    private static final String NAME = "[.*]?[A-Za-z0-9_]{1,16}";
    private static final String PREFIX = "^(?:\\[[^\\[\\]<>]{1,60}\\]:? ?){1,3}:? ?(?:System chat: )?"; // "System chat" apare din 26.4
    private static final Pattern MOVE = Pattern.compile(PREFIX + "(" + NAME + ") (joined|left) the game$");
    private static final Pattern LIST = Pattern.compile(PREFIX + "There are (\\d+)(?: of a max(?: of)? |/)(\\d+) players online:(.*)$");
    private static final Pattern DATA = Pattern.compile(PREFIX + "(" + NAME + ") has the following entity data: (.*)$");
    private final Set<String> names = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
    private final Map<String, Map<String, String>> data = new TreeMap<>();
    private final List<String> asked = new ArrayList<>();
    private String askedName = "";
    private boolean namesNext;
    private int max;

    public static boolean valid(String name) {
        return name.matches(NAME);
    }

    public Set<String> names() {
        return names;
    }

    public int max() {
        return max;
    }

    public Map<String, String> data(String name) {
        return data.getOrDefault(name, Map.of());
    }

    public void clear() {
        names.clear();
        namesNext = false;
    }

    /** Comenzile care cer datele; raspunsurile vin in aceeasi ordine. */
    public List<String> ask(String name, String... keys) {
        if (!valid(name)) return List.of();
        askedName = name;
        asked.clear();
        asked.addAll(List.of(keys));
        return asked.stream().map(k -> "data get entity " + name + " " + k).toList();
    }

    /** Intoarce true cand s-a schimbat ceva. */
    public boolean line(String raw) {
        String s = Ansi.plain(raw).strip();
        if (namesNext) {
            // Serverele vechi scriu numele pe randul urmator.
            namesNext = false;
            fill(s.replaceFirst(PREFIX, ""));
            return true;
        }
        Matcher m = MOVE.matcher(s);
        if (m.find()) return m.group(2).equals("joined") ? names.add(m.group(1)) : names.remove(m.group(1));
        m = LIST.matcher(s);
        if (m.find()) {
            max = parse(m.group(2));
            fill(m.group(3));
            namesNext = names.isEmpty() && parse(m.group(1)) > 0;
            return true;
        }
        m = DATA.matcher(s);
        if (m.find() && m.group(1).equals(askedName) && !asked.isEmpty()) {
            data.computeIfAbsent(askedName, k -> new TreeMap<>()).put(asked.removeFirst(), m.group(2));
            return true;
        }
        if (!asked.isEmpty() && (s.contains("Found no elements matching") || s.endsWith("No entity was found"))) asked.removeFirst();
        return false;
    }

    private void fill(String list) {
        names.clear();
        for (String n : list.split(",")) {
            String name = n.strip();
            if (valid(name)) names.add(name);
        }
    }

    private static int parse(String s) {
        return s.length() > 7 ? 0 : Integer.parseInt(s);
    }
}
