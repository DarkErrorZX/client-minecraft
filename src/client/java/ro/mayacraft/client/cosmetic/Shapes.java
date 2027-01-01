package ro.mayacraft.client.cosmetic;

import static ro.mayacraft.client.cosmetic.Brush.Tile.CLOTH;
import static ro.mayacraft.client.cosmetic.Brush.Tile.FUR;
import static ro.mayacraft.client.cosmetic.Brush.Tile.LIGHT;
import static ro.mayacraft.client.cosmetic.Brush.Tile.METAL;
import static ro.mayacraft.client.cosmetic.Brush.Tile.SMOOTH;

import java.util.List;
import ro.mayacraft.client.core.Cosmetic;

/** Forma fiecarui cosmetic, dupa felul din catalog. t este timpul in secunde. */
final class Shapes {
    private static final int GOLD = 0xFFC83C;

    private Shapes() {}

    /** Desenele OR si modelele stau in texturi diferite, deci un cosmetic foloseste doar una. Sfoara baloanelor se face separat. */
    static boolean usesModels(Cosmetic c) {
        return c.kind().equals("model");
    }

    static void draw(Cosmetic c, Brush b, float t) {
        List<String> d = c.draw();
        String first = d.getFirst();
        switch (c.kind()) {
            // pe cap
            case "sus" -> b.move(0, -12.6, 0).sprite(first, 10, 3);
            case "floare" -> b.move(0, -8.7, 0).rx(90).sprite(first, 12, 1.4);
            case "cruce" -> b.move(0, -12.4, 0).ry(45).sprite(first, 9, 0.8).ry(90).sprite(first, 9, 0.8);
            case "masca" -> b.move(0, -4.2, -5).sprite(first, 9.4, 1.6);
            case "cap" -> b.move(0, -4.2, 0).sprite(first, 10.4, 10.2, 0, 16, true);
            case "coarne" -> {
                for (int s : new int[] {1, -1}) b.push().scale(s, 1, 1).move(6.2, -8.6, 0).sprite(first, 6.5, 2.2).pop();
            }
            // pe spate
            case "arma" -> b.move(0, 5.5, 3.4).sprite(first, 18, 1.4);
            case "scut" -> b.move(0, 6, 3.4).sprite(first, 12, 1.8);
            // in mana stanga
            case "mana" -> b.move(1, 8.5, -4.5).ry(90).sprite(first, 12, 1.3);
            // langa jucator
            case "balon" -> {
                double[] at = balloon(t);
                b.move(at[0], at[1], at[2]).rz(4 * Math.sin(t * 1.3)).ry(25 * Math.sin(t * 0.7)).sprite(first, 12, 4.5);
            }
            case "orbita" -> {
                int n = 6;
                for (int i = 0; i < n; i++) {
                    double a = t * 45 + i * 360.0 / n;
                    // Se leagana in jurul ei, nu se intoarce pe muchie: din profil ar ramane doar o dunga.
                    b.push().ry(a).move(0, 8 + 4 * Math.sin(t * 1.6 + i * 2.1), -13.5).ry(32 * Math.sin(t * 1.3 + i * 1.7)).rz(10 * Math.sin(t * 2 + i));
                    b.glow(true).sprite(d.get(i % d.size()), 6.8, 1.7).glow(false).pop();
                }
            }
            case "cub" -> {
                pet(b, t);
                double squash = first.equals("slime") ? 0.10 * Math.sin(t * 5) : 0;
                b.scale(1 + squash, 1 - squash, 1 + squash).sprite(first, 8.5, 6.5, 0, 16, true);
            }
            case "fluture" -> {
                pet(b, t);
                b.rx(35);
                double flap = 38 + 34 * Math.sin(t * 11);
                b.push().ry(flap).sprite(first, 11, 0.8, 0, 8, false).pop();
                b.push().ry(-flap).sprite(first, 11, 0.8, 8, 16, false).pop();
            }
            case "model" -> model(first, b, t);
            default -> throw new IllegalStateException(c.kind());
        }
    }

    /** Model OR: sta la locul lui pe corp; baloanele si animalutele plutesc, iar aripile bat. */
    static void model(Models.Model m, Models.Quad[] quads, Cosmetic.Slot slot, Brush b, float t) {
        if (slot == Cosmetic.Slot.BALLOON) {
            double[] at = balloon(t);
            b.move(at[0], at[1], at[2]).rz(4 * Math.sin(t * 1.3)).ry(18 * Math.sin(t * 0.7));
        } else if (slot == Cosmetic.Slot.PET) {
            pet(b, t);
        }
        for (Models.Quad q : quads) if (q.side() == 0) b.quad(q, t);
        if (m.flap() == 0) return;
        double angle = m.flap() == 1 ? 9 + 11 * Math.sin(t * 2.6) : 16 * Math.sin(t * 6);
        for (int s : new int[] {1, -1}) {
            b.push().move(s * m.hinge(), 0, m.flap() == 1 ? 2.5 : 0);
            if (m.flap() == 1) b.ry(-s * angle);
            else b.rz(s * angle);
            b.move(-s * m.hinge(), 0, m.flap() == 1 ? -2.5 : 0);
            for (Models.Quad q : quads) if (q.side() == s) b.quad(q, t);
            b.pop();
        }
    }

    /** Lumina de sub aura: un cerc pe jos, care se roteste, si scantei care urca. Culoarea este cea a raritatii. */
    static void halo(Cosmetic c, Brush b, float t) {
        boolean fire = c.kind().equals("model");
        int color = fire ? 0xFF9A2E : c.rarity().color;
        b.glow(true);
        for (int i = 0; i < 24; i++) {
            double k = 0.45 + 0.55 * Math.max(0, Math.sin(t * 2.4 + i * Math.PI / 6));
            b.push().ry(t * 20 + i * 15).box(LIGHT, shade(color, k), -1.55, 23.5, -12.4, 3.1, 0.4, 0.9).pop();
        }
        for (int i = 0; i < 10; i++) {
            double life = (t * 0.35 + i * 0.37) % 1;
            double size = 1.5 * Math.min(1, 5 * life) * (1 - life);
            b.push().ry(i * 137.5 + t * 16).move(0, 23 - 30 * life, -11 - 1.5 * Math.sin(t + i)).ry(45).rz(45);
            b.box(LIGHT, i % 3 == 0 ? 0xFFFFFF : color, -size / 2, -size / 2, -size / 2, size, size, size).pop();
        }
        b.glow(false);
    }

    private static int shade(int rgb, double k) {
        return (int) ((rgb >> 16 & 255) * k) << 16 | (int) ((rgb >> 8 & 255) * k) << 8 | (int) ((rgb & 255) * k);
    }

    private static void pet(Brush b, float t) {
        b.move(13 + Math.sin(t * 0.9), -5 + 1.6 * Math.sin(t * 2.1), 4 + Math.cos(t * 0.9)).ry(14 * Math.sin(t * 0.8)).rz(5 * Math.sin(t * 2.1));
    }

    /** Centrul balonului; de el atarna sfoara. */
    static double[] balloon(float t) {
        return new double[] {-11 + 1.4 * Math.sin(t * 0.9), -21 + 1.2 * Math.sin(t * 1.7), 5 + Math.cos(t * 0.8)};
    }

    static void string(Cosmetic c, Brush b, float t) {
        double[] at = balloon(t);
        double mx = (at[0] - 5) / 2 - 0.8, my = (at[1] + 10) / 2 + 1.5;
        b.line(SMOOTH, 0xF4EDE0, 0.4, -5.5, 9, 0, mx, my, at[2] / 2);
        b.line(SMOOTH, 0xF4EDE0, 0.4, mx, my, at[2] / 2, at[0], at[1] + (c.kind().equals("or3d") ? Models.of(c.draw().getFirst()).bottom() - 0.5 : c.draw().getFirst().startsWith("aerostat") ? 7 : 5.2), at[2]);
    }

    /** Culoare din curcubeu; h se repeta de la 0 la 1. */
    private static int hue(double h) {
        return java.awt.Color.HSBtoRGB((float) h, 0.75f, 1f) & 0xFFFFFF;
    }

    private static void model(String name, Brush b, float t) {
        switch (name) {
            case "trompeta" -> {
                b.move(1, 9, -2);
                b.box(METAL, GOLD, -0.5, -1.4, -9, 1, 1, 11).box(METAL, GOLD, -0.5, 1.2, -6, 1, 1, 6.4).box(METAL, GOLD, -0.5, -1, -6.4, 1, 3, 1).box(METAL, GOLD, -0.5, -1, -0.4, 1, 3, 1);
                b.box(METAL, 0xFFDD78, -1.2, -2.1, -10.6, 2.4, 2.4, 1.8).box(METAL, 0xFFDD78, -2, -2.9, -11.8, 4, 4, 1.3).box(METAL, 0xF4F6FA, -0.7, -1.6, 2, 1.4, 1.4, 1);
                for (int i = 0; i < 3; i++) b.box(METAL, 0xF4F6FA, -0.4, -3 + 0.5 * Math.max(0, Math.sin(t * 7 + i * 2)), -4.6 + i * 1.4, 0.8, 1.8, 0.8);
            }
            case "elice" -> {
                b.box(CLOTH, 0x3A7BE0, -4.4, -9.6, -4.4, 4.4, 3.2, 8.8).box(CLOTH, 0xE0483A, 0, -9.6, -4.4, 4.4, 3.2, 8.8);
                b.box(CLOTH, 0xF2C230, -3.4, -10.4, -3.4, 6.8, 0.9, 6.8).box(CLOTH, 0xE0483A, -3.6, -7.2, -7.6, 7.2, 0.8, 3.4);
                b.box(METAL, 0xD8DCE4, -0.4, -12.8, -0.4, 0.8, 2.6, 0.8);
                b.push().move(0, -13, 0).ry(t * 620).box(SMOOTH, 0xF2C230, 0, -0.3, -0.9, 5.4, 0.5, 1.8).box(SMOOTH, 0x4CC26A, -5.4, -0.3, -0.9, 5.4, 0.5, 1.8);
                b.box(SMOOTH, 0xE0483A, -0.7, -0.8, -0.7, 1.4, 1.2, 1.4).pop();
            }
            case "urechi_pisica" -> {
                double twitch = Math.max(0, Math.sin(t * 9)) * (Math.sin(t * 0.7) > 0.8 ? 14 : 0);
                for (int s : new int[] {1, -1}) {
                    b.push().move(s * 2.9, -8, -1).rz(s * (10 + (s > 0 ? twitch : 0)));
                    b.box(FUR, 0x3B3440, -1.9, -1.4, -0.8, 3.8, 1.8, 1.6).box(FUR, 0x3B3440, -1.4, -2.7, -0.7, 2.8, 1.4, 1.4).box(FUR, 0x3B3440, -0.7, -3.9, -0.6, 1.4, 1.3, 1.2);
                    b.box(SMOOTH, 0xF29BB4, -1.1, -1.3, -1.0, 2.2, 1.5, 0.4).box(SMOOTH, 0xF29BB4, -0.6, -2.4, -0.9, 1.2, 1.2, 0.4).pop();
                }
            }
            case "casti" -> {
                b.box(SMOOTH, 0x23242E, -4.9, -9.4, -1.1, 9.8, 1.1, 2.2);
                for (int s : new int[] {1, -1}) {
                    b.push().scale(s, 1, 1).box(SMOOTH, 0x23242E, 4.3, -9.2, -1, 0.9, 4, 2).box(SMOOTH, 0x2E303C, 4.2, -6.6, -2.2, 1.6, 4.6, 4.4);
                    b.glow(true).box(LIGHT, hue(t * 0.25), 5.7, -5.9, -1.5, 0.5, 3.2, 3).glow(false).pop();
                }
                b.box(SMOOTH, 0x23242E, 4.6, -3, -5, 0.5, 0.5, 3.4).glow(true).box(LIGHT, hue(t * 0.25 + 0.4), 3.6, -3.1, -5.6, 1.4, 0.8, 0.8).glow(false);
            }
            case "aerostat_galben" -> airship(b, t, 0xF5B82E, 0xFFF3C9);
            case "aerostat_albastru" -> airship(b, t, 0x2F7BD8, 0xE6F1FF);
            case "aerostat_verde" -> airship(b, t, 0x3FA544, 0xF1E7A8);
            case "aerostat_curcubeu" -> airship(b, t, -1, -1);
            case "aripi_neon" -> {
                b.glow(true);
                for (int s : new int[] {1, -1}) {
                    b.push().scale(s, 1, 1).move(1.2, 3.5, 2.8).ry(-(24 + 13 * Math.sin(t * 2.1)));
                    double[][] tips = {{13, -10}, {16, -2}, {14, 6}, {9, 12}};
                    for (int i = 0; i < 4; i++) {
                        int c = hue(t * 0.2 + i * 0.09);
                        b.line(LIGHT, c, 0.7, 0, 0, 0, tips[i][0] * 0.55, tips[i][1] * 0.55 - 2.2, 0).line(LIGHT, c, 0.6, tips[i][0] * 0.55, tips[i][1] * 0.55 - 2.2, 0, tips[i][0], tips[i][1], 0);
                        b.push().move(tips[i][0], tips[i][1], 0).rz(45).box(LIGHT, 0xFFFFFF, -0.7, -0.7, -0.6, 1.4, 1.4, 1.2).pop();
                        if (i > 0) b.line(LIGHT, hue(t * 0.2 + i * 0.09 + 0.05), 0.35, tips[i - 1][0], tips[i - 1][1], 0, tips[i][0], tips[i][1], 0);
                    }
                    b.pop();
                }
                b.box(LIGHT, hue(t * 0.2), -1.4, 2, 2.1, 2.8, 3, 1).glow(false);
            }
            case "foc" -> {
                b.glow(true);
                // Doua randuri de flacari; cele din fata sunt mai mici si se rotesc invers.
                for (int i = 0; i < 20; i++) {
                    boolean near = i >= 12;
                    int f = (int) (t * 9 + i * 1.7) % 4;
                    double w = near ? 6 : 8.4;
                    double h = (near ? 6.5 : 11) + 1.8 * Math.sin(t * 3.4 + i * 1.9);
                    b.push().ry(near ? -t * 38 + i * 45 : t * 24 + i * 30).move(0, 24, near ? -9 : -12.5).rx(near ? 6 : -8);
                    b.flat((3 + f) * 16, 16, 16, 0xFFFFFF, -w / 2, -h, w, h).pop();
                }
                b.glow(false);
            }
            default -> throw new IllegalStateException(name);
        }
    }

    /** Balon cu aer cald, in fasii; culoare -1 = curcubeu care se misca. */
    private static void airship(Brush b, float t, int one, int two) {
        double[] at = balloon(t);
        b.move(at[0], at[1], at[2]).rz(3 * Math.sin(t * 1.3)).ry(t * 14);
        // {jumatate de latime, de la, inaltime}
        double[][] rings = {{2.6, -10.2, 1.4}, {4.6, -8.8, 1.8}, {6, -7, 5}, {4.8, -2, 1.8}, {3.2, -0.2, 1.5}, {1.9, 1.3, 1}};
        for (double[] r : rings) {
            double w = r[0] * 2 / 5;
            for (int i = 0; i < 5; i++) {
                int c = one < 0 ? hue(t * 0.12 + i * 0.2) : i % 2 == 0 ? one : two;
                b.box(CLOTH, c, -r[0] + i * w, r[1], -r[0], w, r[2], r[0] * 2);
            }
        }
        for (int s : new int[] {1, -1}) for (int q : new int[] {1, -1}) b.line(SMOOTH, 0x7A5230, 0.35, s * 1.7, 2.2, q * 1.7, s * 1.5, 5, q * 1.5);
        b.box(Brush.Tile.WOOD, 0x9A6536, -1.9, 4.6, -1.9, 3.8, 2.8, 3.8).box(Brush.Tile.WOOD, 0xC98F50, -2.1, 4.4, -2.1, 4.2, 0.7, 4.2);
        b.glow(true).box(LIGHT, 0xFFB23E, -0.6, 2.6 + 0.3 * Math.sin(t * 15), -0.6, 1.2, 1.4, 1.2).glow(false);
    }
}
