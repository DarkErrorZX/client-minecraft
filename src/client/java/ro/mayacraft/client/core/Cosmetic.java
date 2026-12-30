package ro.mayacraft.client.core;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Un cosmetic din catalog.txt. draw spune cum se deseneaza: kind este felul, restul sunt desenele. title este in romana. */
public record Cosmetic(String id, Slot slot, Rarity rarity, boolean animated, Rule rule, String kind, List<String> draw, String title) {
    public enum Slot {
        CAPE("Pelerine"), HAT("Pălării"), BACK("Spate"), HAND("Mână"), BALLOON("Baloane"), AURA("Aure"), PET("Animăluțe");

        public final String title;

        Slot(String title) {
            this.title = title;
        }

        public String id() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    public enum Rarity {
        COMMON("Comun", 0xC4CCD8), RARE("Rar", 0x5AB4FF), EPIC("Epic", 0xC07CFF), LEGENDARY("Legendar", 0xFF8A4A), LIMITED("Suprem", 0x74E45A);

        public final String title;
        public final int color;

        Rarity(String title, int color) {
            this.title = title;
            this.color = color;
        }
    }

    public enum Need { FREE, HOURS, LEVEL, ADVANCEMENTS, DAYS, ADVANCEMENT }

    /** advancement este gol, in afara de Need.ADVANCEMENT. */
    public record Rule(Need need, int amount, String advancement) {}

    private static final Map<String, Cosmetic> ALL = load();

    public static Cosmetic of(String id) {
        return ALL.get(id);
    }

    public static List<Cosmetic> all() {
        return List.copyOf(ALL.values());
    }

    public static List<Cosmetic> in(Slot slot) {
        return ALL.values().stream().filter(c -> c.slot == slot).toList();
    }

    /** Alegerile primite de altundeva (fisier, site): raman doar cele cunoscute si puse la locul lor. */
    public static Map<Slot, Cosmetic> look(Map<String, String> ids) {
        Map<Slot, Cosmetic> out = new EnumMap<>(Slot.class);
        for (Slot s : Slot.values()) {
            Cosmetic c = ids.get(s.id()) == null ? null : ALL.get(ids.get(s.id()));
            if (c != null && c.slot == s) out.put(s, c);
        }
        return out;
    }

    private static Map<String, Cosmetic> load() {
        Map<String, Cosmetic> out = new LinkedHashMap<>();
        for (String line : lines("catalog")) {
            if (line.startsWith("#")) continue;
            String[] c = line.split(" \\| ");
            List<String> draw = new ArrayList<>(Arrays.asList(c[5].split(" ")));
            String kind = draw.removeFirst();
            if (out.put(c[0], new Cosmetic(c[0], Slot.valueOf(c[1]), Rarity.valueOf(c[2]), c[3].equals("1"), rule(c[4]), kind, List.copyOf(draw), c[6])) != null) throw new IllegalStateException(c[0]);
        }
        return out;
    }

    private static Rule rule(String s) {
        if (s.startsWith("r:")) return new Rule(Need.ADVANCEMENT, 1, s.substring(2));
        String[] w = s.split(" ");
        return switch (w[0]) {
            case "gratuit" -> new Rule(Need.FREE, 0, "");
            case "ore" -> new Rule(Need.HOURS, Integer.parseInt(w[1]), "");
            case "nivel" -> new Rule(Need.LEVEL, Integer.parseInt(w[1]), "");
            case "realizari" -> new Rule(Need.ADVANCEMENTS, Integer.parseInt(w[1]), "");
            case "zile" -> new Rule(Need.DAYS, Integer.parseInt(w[1]), "");
            default -> throw new IllegalStateException(s);
        };
    }

    public static List<String> lines(String file) {
        try (InputStream in = Cosmetic.class.getResourceAsStream("/assets/mayacraft/cosmetice/" + file + ".txt")) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8).lines().filter(l -> !l.isBlank()).toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
