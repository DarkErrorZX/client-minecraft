package ro.mayacraft.client.core;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.HexFormat;
import javax.imageio.ImageIO;
import ro.mayacraft.client.core.PanelClient.PanelException;

/** Un skin citit din PNG. png este imaginea curata trimisa la Mojang; shown este cea desenata, cu corpul mereu opac. */
public record SkinFile(byte[] png, byte[] shown, boolean slim, String id) {
    public static final int MAX_BYTES = 1 << 20;
    private static final long SIGNATURE = 0x89504E470D0A1A0AL;
    /** x, y, mutarea si marimea bucatilor din skinurile vechi de 64x32, din care se fac mana si piciorul stang. */
    private static final int[][] OLD = {{4, 16, 16, 32, 4, 4}, {8, 16, 16, 32, 4, 4}, {0, 20, 24, 32, 4, 12}, {4, 20, 16, 32, 4, 12}, {8, 20, 8, 32, 4, 12}, {12, 20, 16, 32, 4, 12},
            {44, 16, -8, 32, 4, 4}, {48, 16, -8, 32, 4, 4}, {40, 20, 0, 32, 4, 12}, {44, 20, -8, 32, 4, 12}, {48, 20, -16, 32, 4, 12}, {52, 20, -8, 32, 4, 12}};
    /** Zonele corpului, fara stratul de deasupra. */
    private static final int[][] BODY = {{0, 0, 32, 16}, {0, 16, 64, 32}, {16, 48, 48, 64}};

    public static SkinFile read(byte[] file) throws PanelException {
        int[] size = size(file);
        if (size[0] != 64 || size[1] != 64 && size[1] != 32) throw new PanelException("Skinul trebuie să aibă 64x64 pixeli.");
        BufferedImage in = decode(file);
        BufferedImage skin = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < size[1]; y++) for (int x = 0; x < 64; x++) skin.setRGB(x, y, in.getRGB(x, y));
        if (size[1] == 32) old(skin);
        boolean slim = size[1] == 64 && skin.getRGB(54, 20) >>> 24 == 0 && skin.getRGB(55, 31) >>> 24 == 0;
        byte[] png = write(skin);
        for (int[] b : BODY) for (int y = b[1]; y < b[3]; y++) for (int x = b[0]; x < b[2]; x++) skin.setRGB(x, y, skin.getRGB(x, y) | 0xFF000000);
        return new SkinFile(png, write(skin), slim, hash(png));
    }

    /** O pelerina de la Mojang: 64x32 sau de cateva ori mai mare. */
    public static byte[] cape(byte[] file) throws PanelException {
        int[] size = size(file);
        if (size[0] < 64 || size[0] > 1024 || size[1] * 2 != size[0]) throw new PanelException("Pelerina nu se poate citi.");
        return write(decode(file));
    }

    /** Latimea si inaltimea din antet, inainte de a desface imaginea: un PNG mic poate cere gigaocteti. */
    private static int[] size(byte[] file) throws PanelException {
        if (file.length < 33 || file.length > MAX_BYTES || ByteBuffer.wrap(file).getLong() != SIGNATURE || ByteBuffer.wrap(file).getInt(12) != 0x49484452) {
            throw new PanelException("Fișierul nu este o imagine PNG.");
        }
        return new int[] {ByteBuffer.wrap(file).getInt(16), ByteBuffer.wrap(file).getInt(20)};
    }

    private static BufferedImage decode(byte[] file) throws PanelException {
        try {
            BufferedImage in = ImageIO.read(new ByteArrayInputStream(file));
            if (in != null) return in;
        } catch (IOException | RuntimeException e) {
            // mesajul de mai jos
        }
        throw new PanelException("Fișierul nu este o imagine PNG.");
    }

    private static void old(BufferedImage s) {
        for (int[] c : OLD) for (int y = 0; y < c[5]; y++) for (int x = 0; x < c[4]; x++) {
            s.setRGB(c[0] + c[2] + c[4] - 1 - x, c[1] + c[3] + y, s.getRGB(c[0] + x, c[1] + y));
        }
        // Skinurile vechi au uneori palaria plina cu o culoare; atunci nu este palarie.
        for (int y = 0; y < 32; y++) for (int x = 32; x < 64; x++) if (s.getRGB(x, y) >>> 24 < 128) return;
        for (int y = 0; y < 16; y++) for (int x = 32; x < 64; x++) s.setRGB(x, y, 0);
    }

    private static byte[] write(BufferedImage i) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            ImageIO.write(i, "png", out);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        return out.toByteArray();
    }

    public static String hash(byte[] b) {
        try {
            return HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(b), 0, 16);
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
