package ro.mayacraft.client.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import ro.mayacraft.client.core.Cosmetic.Slot;

/**
 * Cat s-a jucat, ce s-a deblocat si ce este pus. Sta doar pe calculatorul jucatorului.
 * Timpul conteaza numai cand jucatorul chiar se misca, iar o zi conteaza dupa DAY_SECONDS de joc in ea.
 */
public final class CosmeticProgress {
    public static final int DAY_SECONDS = 600;
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private static final class Data {
        long seconds;
        int days;
        String today = "";
        int todaySeconds;
        int level;
        TreeSet<String> advancements = new TreeSet<>();
        TreeSet<String> unlocked = new TreeSet<>();
        Map<String, String> worn = new LinkedHashMap<>();
        boolean share = true;
    }

    private final Path file;
    private Data data = new Data();
    private boolean dirty;

    public CosmeticProgress(Path file) {
        this.file = file;
        if (Files.exists(file)) {
            try {
                Data d = GSON.fromJson(Files.readString(file), Data.class);
                if (d != null) data = d;
            } catch (IOException | JsonParseException e) {
                try {
                    Files.copy(file, file.resolveSibling(file.getFileName() + ".stricat"), StandardCopyOption.REPLACE_EXISTING);
                } catch (IOException ignored) {
                    // Pornim oricum de la zero.
                }
            }
        }
        if (data.today == null) data.today = "";
        if (data.advancements == null) data.advancements = new TreeSet<>();
        if (data.unlocked == null) data.unlocked = new TreeSet<>();
        if (data.worn == null) data.worn = new LinkedHashMap<>();
        for (Cosmetic c : Cosmetic.all()) if (c.rule().need() == Cosmetic.Need.FREE) data.unlocked.add(c.id());
        fresh();
    }

    public void second(LocalDate today) {
        data.seconds++;
        if (!data.today.equals(today.toString())) {
            data.today = today.toString();
            data.todaySeconds = 0;
        }
        if (++data.todaySeconds == DAY_SECONDS) data.days++;
        dirty = true;
    }

    public void level(int level) {
        if (level > data.level) {
            data.level = level;
            dirty = true;
        }
    }

    public void advancements(Collection<String> done) {
        if (data.advancements.addAll(done)) dirty = true;
    }

    /** Cosmeticele deblocate de la ultima intrebare. Ce s-a deblocat ramane deblocat. */
    public List<Cosmetic> fresh() {
        List<Cosmetic> out = new ArrayList<>();
        for (Cosmetic c : Cosmetic.all()) {
            if (!data.unlocked.contains(c.id()) && have(c) >= Math.max(1, c.rule().amount())) {
                data.unlocked.add(c.id());
                out.add(c);
                dirty = true;
            }
        }
        return out;
    }

    /** Cat are jucatorul din ce cere cosmeticul, in unitatea regulii. */
    public int have(Cosmetic c) {
        return switch (c.rule().need()) {
            case FREE -> 1;
            case HOURS -> (int) (data.seconds / 3600);
            case LEVEL -> data.level;
            case ADVANCEMENTS -> data.advancements.size();
            case DAYS -> data.days;
            case ADVANCEMENT -> data.advancements.contains(c.rule().advancement()) ? 1 : 0;
        };
    }

    /** 0..1; la ore se vad si minutele. */
    public float part(Cosmetic c) {
        if (unlocked(c)) return 1;
        float have = c.rule().need() == Cosmetic.Need.HOURS ? data.seconds / 3600f : have(c);
        return Math.clamp(have / Math.max(1, c.rule().amount()), 0f, 1f);
    }

    public boolean unlocked(Cosmetic c) {
        return data.unlocked.contains(c.id());
    }

    public int unlockedCount() {
        return (int) Cosmetic.all().stream().filter(this::unlocked).count();
    }

    /** Pune cosmeticul sau il scoate, daca era deja pus. false = inca blocat. */
    public boolean toggle(Cosmetic c) {
        if (!unlocked(c)) return false;
        if (!data.worn.remove(c.slot().id(), c.id())) data.worn.put(c.slot().id(), c.id());
        dirty = true;
        return true;
    }

    public void takeOff() {
        data.worn.clear();
        dirty = true;
    }

    public Map<Slot, Cosmetic> worn() {
        Map<Slot, Cosmetic> look = Cosmetic.look(data.worn);
        look.values().removeIf(c -> !unlocked(c));
        return look;
    }

    public boolean share() {
        return data.share;
    }

    public void share(boolean on) {
        data.share = on;
        dirty = true;
    }

    public long seconds() {
        return data.seconds;
    }

    public int days() {
        return data.days;
    }

    public int level() {
        return data.level;
    }

    public int advancements() {
        return data.advancements.size();
    }

    public void save() throws IOException {
        if (!dirty) return;
        Files.createDirectories(file.toAbsolutePath().getParent());
        Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
        Files.writeString(tmp, GSON.toJson(data));
        Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
        dirty = false;
    }
}
