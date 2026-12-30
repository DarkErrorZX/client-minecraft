package ro.mayacraft.mock;

import com.sun.net.httpserver.HttpServer;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import javax.imageio.ImageIO;

/** Un Mojang fals: profilul, schimbarea skinului si a pelerinei. Doar pentru teste. */
public final class MockMojang implements AutoCloseable {
    public static final String TOKEN = "sesiune-falsa-de-test-1234567890";
    public final List<String> requests = new CopyOnWriteArrayList<>();
    public volatile String active = "";
    /** Diferit de 0 = raspunsul la orice cerere de profil. */
    public volatile int status;
    private final HttpServer http;

    public MockMojang() throws IOException {
        http = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        http.createContext("/", x -> {
            String path = x.getRequestURI().getPath();
            String key = x.getRequestHeaders().getFirst("Authorization");
            String body = new String(x.getRequestBody().readAllBytes(), StandardCharsets.ISO_8859_1);
            String what = x.getRequestMethod() + " " + path;
            requests.add(what + " " + key + " " + body);
            int code = 200;
            byte[] out;
            if (path.startsWith("/texture/")) {
                out = cape(path.endsWith("aaa") ? 0.02f : 0.6f);
            } else {
                code = !("Bearer " + TOKEN).equals(key) ? 401 : status != 0 ? status : what.equals("POST /minecraft/profile/skins") && !body.contains("\u0089PNG") ? 400 : 200;
                if (code == 200 && what.equals("PUT /minecraft/profile/capes/active")) active = body.contains("cape-1") ? "cape-1" : "cape-2";
                if (code == 200 && what.equals("DELETE /minecraft/profile/capes/active")) active = "";
                out = (code == 200 ? profile() : "{\"error\":\"x\"}").getBytes(StandardCharsets.UTF_8);
            }
            x.sendResponseHeaders(code, out.length);
            x.getResponseBody().write(out);
            x.close();
        });
        http.start();
    }

    private String profile() {
        return "{\"id\":\"0\",\"name\":\"Player0\",\"skins\":[],\"capes\":[" + cape("cape-1", "Migrator", url() + "/texture/aaa") + "," + cape("cape-2", "Vanilla", url() + "/texture/bbb") + ","
                + cape("cape-3", "Strain", "https://altundeva.example/texture/ccc") + "]}";
    }

    private String cape(String id, String name, String url) {
        return "{\"id\":\"" + id + "\",\"state\":\"" + (id.equals(active) ? "ACTIVE" : "INACTIVE") + "\",\"url\":\"" + url + "\",\"alias\":\"" + name + "\"}";
    }

    private static byte[] cape(float hue) {
        BufferedImage i = new BufferedImage(64, 32, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < 17; y++) for (int x = 0; x < 22; x++) i.setRGB(x, y, Color.HSBtoRGB(hue, 0.8f, (x + y) % 4 < 2 ? 0.9f : 0.6f));
        return png(i);
    }

    /** Un skin colorat; h 32 = formatul vechi. */
    public static byte[] skin(float hue, boolean slim, int h) {
        BufferedImage i = new BufferedImage(64, h, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < h; y++) for (int x = 0; x < 64; x++) {
            if (y < 16 && x >= 32 || y >= 32 && (y < 48 || x < 16 || x >= 48)) continue;
            float bright = 0.55f + 0.4f * ((x / 2 + y / 2) % 2);
            i.setRGB(x, y, Color.HSBtoRGB(y < 16 ? hue + 0.5f : x >= 40 ? hue + 0.15f : hue, 0.7f, bright));
        }
        // Ochii, ca sa se vada incotro priveste.
        for (int x : new int[] {9, 14}) for (int y = 11; y < 13; y++) i.setRGB(x, y, 0xFFFFFFFF);
        for (int x : new int[] {10, 13}) for (int y = 11; y < 13; y++) i.setRGB(x, y, 0xFF101030);
        if (slim) for (int y = 20; y < 32; y++) for (int x = 54; x < 56; x++) i.setRGB(x, y, 0);
        return png(i);
    }

    public static byte[] png(BufferedImage i) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            ImageIO.write(i, "png", out);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        return out.toByteArray();
    }

    public String url() {
        return "http://127.0.0.1:" + http.getAddress().getPort();
    }

    @Override
    public void close() {
        http.stop(0);
    }
}
