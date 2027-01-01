package ro.mayacraft.client.core;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

/** Un gest: o animatie a corpului sau un emoji deasupra capului. Lista este in gesturi.txt, cadrele in gesturi.bin. */
public final class Gesture {
    public enum Bone { ROOT, HIP, HEAD, RIGHT_ARM, LEFT_ARM, RIGHT_LEG, LEFT_LEG }

    public static final int PER_PAGE = 8;
    private static final float EMOJI_SECONDS = 4;
    private static final Bone[] BONES = Bone.values();
    /** Codurile cu cei mai multi biti pusi: cine nu are clientul vede straturile skinului aproape neschimbate cat se trimite. */
    private static final int[] CODES = IntStream.range(1, 128).boxed().sorted((a, b) -> Integer.bitCount(b) != Integer.bitCount(a) ? Integer.bitCount(b) - Integer.bitCount(a) : a - b)
            .mapToInt(i -> i).toArray();
    /** Nu este un gest: "mi-am schimbat skinul, cauta-l din nou". */
    public static final int SKIN_CODE = CODES[80];
    private static final List<Gesture> ALL = load();

    private final int index;
    private final String id;
    private final String page;
    private final String title;
    /** 0 = pana te misti */
    private final int times;
    /** locul in emoji.png sau -1 */
    private final int emoji;
    private float length = EMOJI_SECONDS;
    private final float[][] tracks = new float[BONES.length][];

    private Gesture(int index, String id, String page, String title, int times, int emoji) {
        this.index = index;
        this.id = id;
        this.page = page;
        this.title = title;
        this.times = times;
        this.emoji = emoji;
    }

    private static InputStream open(String name) {
        return Gesture.class.getResourceAsStream("/assets/mayacraft/cosmetice/" + name);
    }

    private static List<Gesture> load() {
        List<Gesture> out = new ArrayList<>();
        try (InputStream list = open("gesturi.txt"); DataInputStream in = new DataInputStream(new java.io.BufferedInputStream(open("gesturi.bin")))) {
            int emoji = 0;
            for (String line : new String(list.readAllBytes(), StandardCharsets.UTF_8).split("\n")) {
                if (line.isBlank() || line.startsWith("#")) continue;
                String[] f = line.split(" \\| ");
                out.add(new Gesture(out.size(), f[0], f[2], f[5].strip(), Integer.parseInt(f[3]), f[1].equals("emoji") ? emoji++ : -1));
            }
            if (in.readUnsignedShort() != out.size() - emoji) throw new IOException("gesturi.bin nu se potriveste cu gesturi.txt");
            for (Gesture g : out) {
                if (g.emoji >= 0) continue;
                g.length = in.readUnsignedShort() / 1000f;
                int frames = in.readUnsignedShort();
                int bones = in.readUnsignedByte();
                for (Bone b : BONES) {
                    if ((bones >> b.ordinal() & 1) == 0) continue;
                    float[] t = new float[frames * 6];
                    for (int i = 0; i < t.length; i++) t[i] = in.readShort() / (i % 6 < 3 ? 10f : 100f);
                    g.tracks[b.ordinal()] = t;
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return List.copyOf(out);
    }

    public static List<Gesture> all() {
        return ALL;
    }

    public static int pages() {
        return (ALL.size() + PER_PAGE - 1) / PER_PAGE;
    }

    public static List<Gesture> page(int page) {
        return ALL.subList(page * PER_PAGE, Math.min(ALL.size(), (page + 1) * PER_PAGE));
    }

    public static Gesture of(String id) {
        return ALL.stream().filter(g -> g.id.equals(id)).findFirst().orElseThrow();
    }

    /** Codul pe 7 biti trimis celorlalti. */
    public int code() {
        return CODES[index];
    }

    /** Gestul cu acest cod sau null. */
    public static Gesture byCode(int code) {
        for (Gesture g : ALL) if (g.code() == code) return g;
        return null;
    }

    public String id() {
        return id;
    }

    public String pageTitle() {
        return page;
    }

    public String title() {
        return title;
    }

    public int emoji() {
        return emoji;
    }

    public boolean endless() {
        return times == 0;
    }

    /** O repetare, in secunde. */
    public float length() {
        return length;
    }

    /** Cat dura cu totul; infinit daca tine pana te misti. */
    public float seconds() {
        return times == 0 ? Float.POSITIVE_INFINITY : length * times;
    }

    public boolean moves(Bone b) {
        return tracks[b.ordinal()] != null;
    }

    /** Rotatia (grade) si mutarea (pixeli) osului la momentul t, ca in Blockbench. out are 6 locuri. */
    public void sample(Bone b, float t, float[] out) {
        float[] k = tracks[b.ordinal()];
        int last = k.length / 6 - 1;
        float at = (t >= seconds() ? 1 : t / length % 1) * last;
        int i = Math.min(last - 1, (int) at);
        float u = at - i;
        for (int n = 0; n < 6; n++) out[n] = k[i * 6 + n] + (k[i * 6 + 6 + n] - k[i * 6 + n]) * u;
    }
}
