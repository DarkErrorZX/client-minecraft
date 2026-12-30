package ro.mayacraft.client.core;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ro.mayacraft.client.core.Cosmetic.Slot;

class CosmeticTest {
    @TempDir Path dir;

    @Test void unlocksByPlayingAndRemembers() throws Exception {
        Path file = dir.resolve("c.json");
        CosmeticProgress p = new CosmeticProgress(file);
        Cosmetic free = Cosmetic.of("joben");
        Cosmetic hours = Cosmetic.all().stream().filter(c -> c.rule().need() == Cosmetic.Need.HOURS && c.rule().amount() == 1).findFirst().orElseThrow();
        Cosmetic crown = Cosmetic.of("coroana");
        assertTrue(p.unlocked(free));
        assertFalse(p.toggle(crown));
        for (int i = 0; i < 3599; i++) p.second(LocalDate.of(2026, 1, 1));
        assertFalse(p.fresh().contains(hours));
        assertTrue(p.part(hours) > 0.99f && p.part(hours) < 1);
        p.second(LocalDate.of(2026, 1, 1));
        assertTrue(p.fresh().contains(hours));
        assertFalse(p.fresh().contains(hours), "anuntat de doua ori");
        assertEquals(1, p.days());
        for (int i = 0; i < CosmeticProgress.DAY_SECONDS - 1; i++) p.second(LocalDate.of(2026, 1, 2));
        assertEquals(1, p.days());
        p.second(LocalDate.of(2026, 1, 2));
        assertEquals(2, p.days());
        assertTrue(p.toggle(free));
        p.level(7);
        p.level(3);
        p.save();

        CosmeticProgress again = new CosmeticProgress(file);
        assertEquals(7, again.level());
        assertEquals(free, again.worn().get(Slot.HAT));
        assertTrue(again.fresh().isEmpty());
        assertTrue(again.toggle(free));
        assertTrue(again.worn().isEmpty());
    }

    @Test void advancementRule() {
        CosmeticProgress p = new CosmeticProgress(dir.resolve("a.json"));
        Cosmetic c = Cosmetic.all().stream().filter(x -> x.rule().need() == Cosmetic.Need.ADVANCEMENT).findFirst().orElseThrow();
        assertFalse(p.unlocked(c));
        p.advancements(List.of(c.rule().advancement()));
        assertTrue(p.fresh().contains(c));
    }

    @Test void refusesBadLooksAndFiles() throws Exception {
        assertTrue(Cosmetic.look(Map.of("hat", "nu_exista", "cape", "joben")).isEmpty());
        Path file = dir.resolve("s.json");
        Files.writeString(file, "{stricat");
        assertTrue(new CosmeticProgress(file).unlocked(Cosmetic.of("joben")));
        assertTrue(Files.exists(dir.resolve("s.json.stricat")));
        Files.writeString(file, "{\"worn\":{\"hat\":\"coroana\"}}");
        assertTrue(new CosmeticProgress(file).worn().isEmpty(), "blocat, dar purtat");
    }

    @Test void everyTitleIsTranslated() {
        Lang.use("ru");
        for (Cosmetic c : Cosmetic.all()) if (!c.title().equals("MayaCraft")) assertNotEquals(c.title(), Lang.t(c.title()), c.id());
        Lang.use("ro");
    }
}
