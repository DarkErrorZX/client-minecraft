package ro.mayacraft.client.core;

import java.util.ArrayList;
import java.util.List;

/** Imagini JPEG puse cap la cap intr-un singur fisier. */
public final class Mjpeg {
    private Mjpeg() {}

    /** {inceput, lungime} pentru fiecare imagine. In datele JPEG, FF D9 apare doar la sfarsit. */
    public static List<int[]> frames(byte[] b) {
        List<int[]> out = new ArrayList<>();
        int start = 0;
        for (int i = 1; i < b.length; i++) {
            if ((b[i - 1] & 255) == 0xFF && (b[i] & 255) == 0xD9) {
                out.add(new int[] {start, i + 1 - start});
                start = i + 1;
            }
        }
        return out;
    }

    /** Merge inainte si inapoi, incetinind la capete, ca filmul sa nu sara. Incepe de la ultimul cadru. */
    public static int at(double seconds, double oneWay, int count) {
        double k = 0.5 + 0.5 * Math.cos(Math.PI * seconds / oneWay);
        return (int) Math.round(k * (count - 1));
    }
}
