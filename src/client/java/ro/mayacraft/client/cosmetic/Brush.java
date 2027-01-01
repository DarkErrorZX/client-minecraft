package ro.mayacraft.client.cosmetic;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.LightCoordsUtil;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Deseneaza cutii si desene cu grosime. Unitatea este pixelul de skin; y creste in jos, iar fata jucatorului este spre -z. */
final class Brush {
    /** Materialele din modele.png, in ordinea din atlas. */
    enum Tile { SMOOTH, CLOTH, FUR, METAL, WOOD, LIGHT, SCALES, CRYSTAL }

    private final PoseStack pose = new PoseStack();
    private final VertexConsumer out;
    private final int light;
    private final Vector3f normal = new Vector3f();
    private final Vector3f up = new Vector3f();
    private boolean glow;
    private float sheet;
    private float sheetW;

    Brush(PoseStack.Pose at, VertexConsumer out, int light) {
        pose.last().set(at);
        pose.scale(1 / 16f, 1 / 16f, 1 / 16f);
        pose.last().transformNormal(0, -1, 0, up);
        this.out = out;
        this.light = light;
    }

    Brush push() {
        pose.pushPose();
        return this;
    }

    Brush pop() {
        pose.popPose();
        return this;
    }

    Brush move(double x, double y, double z) {
        pose.translate(x, y, z);
        return this;
    }

    Brush rx(double deg) {
        pose.rotateDegrees(Axis.XP, (float) deg);
        return this;
    }

    Brush ry(double deg) {
        pose.rotateDegrees(Axis.YP, (float) deg);
        return this;
    }

    Brush rz(double deg) {
        pose.rotateDegrees(Axis.ZP, (float) deg);
        return this;
    }

    Brush scale(double x, double y, double z) {
        pose.scale((float) x, (float) y, (float) z);
        return this;
    }

    /** Ce urmeaza straluceste si in intuneric. */
    Brush glow(boolean on) {
        glow = on;
        return this;
    }

    private void vertex(float x, float y, float z, float u, float v, int color) {
        PoseStack.Pose p = pose.last();
        Vector3f at = p.pose().transformPosition(x, y, z, new Vector3f());
        out.addVertex(at.x, at.y, at.z, 0xFF000000 | color, u / (sheetW > 0 ? sheetW : sheet), v / sheet, OverlayTexture.NO_OVERLAY, glow ? LightCoordsUtil.FULL_BRIGHT : light, normal.x, normal.y, normal.z);
    }

    /** Ce lumineaza are normala in sus pe toate fetele, altfel laturile s-ar intuneca. */
    private void normal(float x, float y, float z) {
        if (glow) normal.set(up);
        else pose.last().transformNormal(x, y, z, normal);
    }

    /** Cutie din colt; fiecare fata ia cate un pixel de material pentru fiecare pixel de model. */
    Brush box(Tile t, int color, double bx, double by, double bz, double w, double h, double d) {
        sheet = 128;
        float x0 = (float) bx, y0 = (float) by, z0 = (float) bz, x1 = (float) (bx + w), y1 = (float) (by + h), z1 = (float) (bz + d);
        float u = t.ordinal() * 16;
        float uw = (float) Math.min(16, Math.max(1, w)), uh = (float) Math.min(16, Math.max(1, h)), ud = (float) Math.min(16, Math.max(1, d));
        normal(0, 0, -1);
        quad(x0, y0, z0, x0, y1, z0, x1, y1, z0, x1, y0, z0, u, 0, u + uw, uh, color);
        normal(0, 0, 1);
        quad(x1, y0, z1, x1, y1, z1, x0, y1, z1, x0, y0, z1, u, 0, u + uw, uh, color);
        normal(-1, 0, 0);
        quad(x0, y0, z1, x0, y1, z1, x0, y1, z0, x0, y0, z0, u, 0, u + ud, uh, color);
        normal(1, 0, 0);
        quad(x1, y0, z0, x1, y1, z0, x1, y1, z1, x1, y0, z1, u, 0, u + ud, uh, color);
        normal(0, -1, 0);
        quad(x0, y0, z1, x0, y0, z0, x1, y0, z0, x1, y0, z1, u, 0, u + uw, ud, color);
        normal(0, 1, 0);
        quad(x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0, u, 0, u + uw, ud, color);
        return this;
    }

    private void quad(float ax, float ay, float az, float bx, float by, float bz, float cx, float cy, float cz, float dx, float dy, float dz, float u0, float v0, float u1, float v1, int color) {
        vertex(ax, ay, az, u0, v0, color);
        vertex(bx, by, bz, u0, v1, color);
        vertex(cx, cy, cz, u1, v1, color);
        vertex(dx, dy, dz, u1, v0, color);
    }

    Brush quad(Models.Quad q, float t) {
        Models.Texture tex = q.texture();
        int at = tex.at(t);
        int u = tex.u()[at];
        int v = tex.v()[at];
        // Texelii care lumineaza si cei fara umbre au normala in sus, ca sa nu se intunece pe laturi.
        if (q.glow() || q.even()) normal.set(up);
        else normal(q.nx(), q.ny(), q.nz());
        boolean before = glow;
        glow = q.glow();
        sheetW = Models.width();
        sheet = Models.height();
        float[] p = q.at();
        for (int i = 0; i < 20; i += 5) vertex(p[i], p[i + 1], p[i + 2], u + p[i + 3], v + p[i + 4], q.color());
        sheetW = 0;
        glow = before;
        return this;
    }

    /** O imagine patrata, luminoasa, cu centrul in origine. */
    Brush picture(double size, int u, int v, int px, float w, float h) {
        sheetW = w;
        sheet = h;
        glow = true;
        normal.set(up);
        float r = (float) size / 2;
        quad(-r, -r, 0, -r, r, 0, r, r, 0, r, -r, 0, u, v, u + px, v + px, 0xFFFFFF);
        return this;
    }

    /** O bucata plata din modele.png, vazuta din ambele parti. */
    Brush flat(int u, int v, int size, int color, double x, double y, double w, double h) {
        sheet = 128;
        normal(0, 0, 1);
        float x0 = (float) x, y0 = (float) y, x1 = (float) (x + w), y1 = (float) (y + h);
        quad(x0, y0, 0, x0, y1, 0, x1, y1, 0, x1, y0, 0, u, v, u + size, v + size, color);
        return this;
    }

    Brush line(Tile t, int color, double thick, double ax, double ay, double az, double bx, double by, double bz) {
        Vector3f d = new Vector3f((float) (bx - ax), (float) (by - ay), (float) (bz - az));
        float len = d.length();
        push().move(ax, ay, az);
        pose.rotate(new Quaternionf().rotationTo(new Vector3f(0, 1, 0), d.normalize()));
        box(t, color, -thick / 2, 0, -thick / 2, thick, len, thick);
        return pop();
    }

    /** Desen cu grosime, centrat; fit = cat de lat sau inalt sa fie, dupa partea plina. */
    Brush sprite(String name, double fit, double depth) {
        return sprite(name, fit, depth, 0, 16, false);
    }

    /**
     * from..to: doar coloanele acestea (pentru aripi). head: la spate nu se repeta fata, ci culoarea marginii, ca la un cap.
     */
    Brush sprite(String name, double fit, double depth, int from, int to, boolean head) {
        Sprites.Sprite s = Sprites.of(name);
        sheet = Sprites.SHEET;
        double k = fit / Math.max(s.x1() - s.x0(), s.y1() - s.y0());
        push().scale(k, k, k).move(-(s.x0() + s.x1()) / 2.0, -(s.y0() + s.y1()) / 2.0, 0);
        float z = (float) (depth / k / 2);
        int a = Math.max(from, s.x0());
        int b = Math.min(to, s.x1());
        float u = s.u();
        float v = s.v();
        normal(0, 0, -1);
        quad(a, s.y0(), -z, a, s.y1(), -z, b, s.y1(), -z, b, s.y0(), -z, u + a, v + s.y0(), u + b, v + s.y1(), 0xFFFFFF);
        normal(0, 0, 1);
        if (!head) quad(b, s.y0(), z, b, s.y1(), z, a, s.y1(), z, a, s.y0(), z, u + b, v + s.y0(), u + a, v + s.y1(), 0xFFFFFF);
        for (int y = s.y0(); y < s.y1(); y++) {
            int edge = -1;
            for (int x = a; x < b; x++) {
                if (!s.at(x, y)) continue;
                if (edge < 0) edge = x;
                float pu = u + x + 0.5f;
                float pv = v + y + 0.5f;
                if (x == a || !s.at(x - 1, y)) {
                    normal(-1, 0, 0);
                    quad(x, y, z, x, y + 1, z, x, y + 1, -z, x, y, -z, pu, pv, pu, pv, 0xDDDDDD);
                }
                if (x == b - 1 || !s.at(x + 1, y)) {
                    normal(1, 0, 0);
                    quad(x + 1, y, -z, x + 1, y + 1, -z, x + 1, y + 1, z, x + 1, y, z, pu, pv, pu, pv, 0xDDDDDD);
                }
                if (!s.at(x, y - 1)) {
                    normal(0, -1, 0);
                    quad(x, y, z, x, y, -z, x + 1, y, -z, x + 1, y, z, pu, pv, pu, pv, 0xFFFFFF);
                }
                if (!s.at(x, y + 1)) {
                    normal(0, 1, 0);
                    quad(x, y + 1, -z, x, y + 1, z, x + 1, y + 1, z, x + 1, y + 1, -z, pu, pv, pu, pv, 0xBBBBBB);
                }
                if (head) {
                    normal(0, 0, 1);
                    float eu = u + edge + 0.5f;
                    quad(x + 1, y, z, x + 1, y + 1, z, x, y + 1, z, x, y, z, eu, pv, eu, pv, 0xE8E8E8);
                }
            }
        }
        return pop();
    }
}
