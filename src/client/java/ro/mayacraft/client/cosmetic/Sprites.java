package ro.mayacraft.client.cosmetic;

import com.mojang.blaze3d.platform.NativeImage;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import ro.mayacraft.client.core.Cosmetic;

/** Desenele de 16x16 din atlasul or.png: unde sunt si ce pixeli sunt plini, ca sa li se poata da grosime. */
public final class Sprites {
    /** u, v: coltul in atlas, in pixeli. x0..y1: marginile partii pline. */
    public record Sprite(int u, int v, boolean[] full, int x0, int y0, int x1, int y1) {
        boolean at(int x, int y) {
            return x >= 0 && y >= 0 && x < 16 && y < 16 && full[y * 16 + x];
        }
    }

    public static final int SHEET = 512;
    private static final Map<String, Sprite> ALL = load();

    private Sprites() {}

    public static Sprite of(String name) {
        Sprite s = ALL.get(name);
        if (s == null) throw new IllegalArgumentException("Desen necunoscut: " + name);
        return s;
    }

    private static Map<String, Sprite> load() {
        Map<String, Sprite> out = new HashMap<>();
        List<String> names = Cosmetic.lines("or");
        try (InputStream in = Sprites.class.getResourceAsStream("/assets/mayacraft/textures/cosmetice/or.png"); NativeImage im = NativeImage.read(in)) {
            for (int i = 0; i < names.size(); i++) {
                int u = i % 32 * 16;
                int v = i / 32 * 16;
                boolean[] full = new boolean[256];
                int x0 = 16, y0 = 16, x1 = 0, y1 = 0;
                for (int y = 0; y < 16; y++) {
                    for (int x = 0; x < 16; x++) {
                        if (im.getPixel(u + x, v + y) >>> 24 < 128) continue;
                        full[y * 16 + x] = true;
                        x0 = Math.min(x0, x);
                        y0 = Math.min(y0, y);
                        x1 = Math.max(x1, x + 1);
                        y1 = Math.max(y1, y + 1);
                    }
                }
                out.put(names.get(i), new Sprite(u, v, full, x0, y0, x1, y1));
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return out;
    }
}
