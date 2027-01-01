package ro.mayacraft.client.core;

import static org.junit.jupiter.api.Assertions.*;

import java.util.HashSet;
import org.junit.jupiter.api.Test;

class GestureTest {
    @Test
    void codesAreUniqueAndComeBack() {
        var codes = new HashSet<Integer>();
        var ids = new HashSet<String>();
        for (Gesture g : Gesture.all()) {
            assertTrue(g.code() > 0 && g.code() < 128 && codes.add(g.code()) && ids.add(g.id()), g.id());
            assertSame(g, Gesture.byCode(g.code()));
        }
        assertNull(Gesture.byCode(0));
        assertNull(Gesture.byCode(Gesture.SKIN_CODE));
        assertEquals(64, Gesture.all().size());
        for (int i = 0; i < Gesture.pages(); i++) assertEquals(1, Gesture.page(i).stream().map(Gesture::pageTitle).distinct().count());
    }

    @Test
    void everyFrameIsSane() {
        float[] k = new float[6];
        for (Gesture g : Gesture.all()) {
            boolean moves = false;
            for (Gesture.Bone b : Gesture.Bone.values()) {
                if (!g.moves(b)) continue;
                moves = true;
                for (float t = 0; t <= g.length() * 2 + 0.1f; t += 0.013f) {
                    g.sample(b, t, k);
                    for (int i = 0; i < 6; i++) assertTrue(Math.abs(k[i]) < (i < 3 ? 1500 : 60), g.id() + " " + b + " " + t + " " + k[i]);
                }
            }
            assertEquals(g.emoji() < 0, moves, g.id());
        }
    }

    /** Fiecare gest se vede: o parte a corpului pleaca mult din loc si tine destul. */
    @Test
    void everyGestureIsVisible() {
        float[] k = new float[6];
        for (Gesture g : Gesture.all()) {
            assertTrue(g.seconds() >= 1.3f, g.id() + " tine " + g.seconds());
            if (g.emoji() >= 0) continue;
            float most = 0;
            for (Gesture.Bone b : Gesture.Bone.values()) {
                if (!g.moves(b)) continue;
                for (float t = 0; t < g.length(); t += 0.05f) {
                    g.sample(b, t, k);
                    for (int i = 0; i < 3; i++) most = Math.max(most, Math.abs(k[i]));
                }
            }
            assertTrue(most >= 25, g.id() + " misca doar " + most);
        }
    }
}
