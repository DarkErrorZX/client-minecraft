package ro.mayacraft.client.core;

/** Transforma pozitia relativa (0..1) in pixeli si inapoi, cu margine si lipire de margini/centru. */
public final class HudLayout {
    public static final int MARGIN = 4;
    private static final int SNAP = 5;

    private HudLayout() {}

    public static int toPixels(float fraction, int screen, int size) {
        return MARGIN + Math.round(fraction * Math.max(0, screen - size - 2 * MARGIN));
    }

    public static float toFraction(double pixel, int screen, int size) {
        int free = screen - size - 2 * MARGIN;
        if (free <= 0) return 0f;
        double p = Math.clamp(pixel - MARGIN, 0, free);
        if (p < SNAP) p = 0;
        else if (free - p < SNAP) p = free;
        else if (Math.abs(p - free / 2.0) < SNAP) p = free / 2.0;
        return (float) (p / free);
    }
}
