package ro.mayacraft.client.cosmetic;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.HashMap;
import java.util.Map;
import java.util.zip.GZIPInputStream;

/** Modelele Origin Realms coapte de tools/make_or.py in modele3d.bin; textura lor este modele3d.png. */
final class Models {
    /** Coltul fiecarui cadru in atlas si ordinea lor; un cadru tine tick a douazecea parte dintr-o secunda. */
    record Texture(int tick, int[] u, int[] v, int[] order) {
        int at(float seconds) {
            return order.length == 1 ? order[0] : order[(int) (seconds * 20 / tick) % order.length];
        }
    }

    /** at: x, y, z, u, v pentru cele patru varfuri, in pixeli. side: 1 sau -1 pentru aripi, 0 pentru ce nu se misca. */
    record Quad(Texture texture, boolean glow, boolean even, int side, int color, float nx, float ny, float nz, float[] at) {}

    /** flap: 0 = nemiscat, 1 = aripi pe spate, 2 = aripi de zburator. bottom: unde se leaga sfoara. */
    record Model(int flap, float hinge, float bottom, Quad[] solid, Quad[] clear) {}

    private static int width;
    private static int height;
    private static final Map<String, Model> ALL = load();

    private Models() {}

    static int width() {
        return width;
    }

    static int height() {
        return height;
    }

    static Model of(String name) {
        Model m = ALL.get(name);
        if (m == null) throw new IllegalArgumentException("Model necunoscut: " + name);
        return m;
    }

    private static Map<String, Model> load() {
        Map<String, Model> out = new HashMap<>();
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(Models.class.getResourceAsStream("/assets/mayacraft/cosmetice/modele3d.bin"))))) {
            width = in.readUnsignedShort();
            height = in.readUnsignedShort();
            Texture[] textures = new Texture[in.readUnsignedShort()];
            for (int i = 0; i < textures.length; i++) {
                int tick = in.readUnsignedByte();
                int[] u = new int[in.readUnsignedShort()];
                int[] v = new int[u.length];
                for (int k = 0; k < u.length; k++) {
                    u[k] = in.readUnsignedShort();
                    v[k] = in.readUnsignedShort();
                }
                int[] order = new int[in.readUnsignedShort()];
                for (int k = 0; k < order.length; k++) order[k] = in.readUnsignedByte();
                textures[i] = new Texture(tick, u, v, order);
            }
            int n = in.readUnsignedShort();
            for (int i = 0; i < n; i++) {
                String name = in.readUTF();
                int flap = in.readUnsignedByte();
                float hinge = in.readFloat();
                float bottom = in.readFloat();
                Quad[] solid = new Quad[in.readUnsignedShort()];
                Quad[] clear = new Quad[in.readUnsignedShort()];
                for (Quad[] list : new Quad[][] {solid, clear}) for (int k = 0; k < list.length; k++) list[k] = quad(in, textures);
                out.put(name, new Model(flap, hinge, bottom, solid, clear));
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return out;
    }

    private static Quad quad(DataInputStream in, Texture[] textures) throws IOException {
        Texture t = textures[in.readUnsignedShort()];
        int flags = in.readUnsignedByte();
        int color = in.readInt();
        float nx = in.readByte() / 127f, ny = in.readByte() / 127f, nz = in.readByte() / 127f;
        float[] at = new float[20];
        for (int i = 0; i < 20; i++) at[i] = i % 5 < 3 ? in.readShort() / 128f : in.readUnsignedShort() / 256f;
        return new Quad(t, (flags & 1) != 0, (flags & 2) != 0, (flags & 4) != 0 ? -1 : (flags & 8) != 0 ? 1 : 0, color, nx, ny, nz, at);
    }
}
