package ro.mayacraft.mock;

import com.sun.net.httpserver.HttpServer;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import javax.imageio.ImageIO;

/** Aplicatia Maya FM falsa, cu raspunsuri de forma celor din desktop/minecraft.mjs. Doar pentru teste. */
public final class MockMayaFm implements AutoCloseable {
    public static final String TOKEN = "0123456789abcdef".repeat(4);
    private static final String[][] SONGS = {{"Sweden", "C418", "215"}, {"Un titlu foarte lung care sigur nu are loc pe un rând din listă", "Formația Testelor", "3725"}, {"Дорога домой", "Кино", "242"}, {"Aria Math", "C418", "310"}, {"Pigstep", "Lena Raine", "148"}, {"Otherside", "Lena Raine", "195"}, {"Creator", "Lena Raine", "176"}, {"Relic", "Aaron Cherof", "218"}, {"Wet Hands", "C418", "90"}};
    public final List<String> commands = new CopyOnWriteArrayList<>();
    public volatile int refused;
    public volatile int now;
    public volatile boolean playing = true;
    public volatile double volume = 0.8;
    public volatile String query = "";
    public final Path file;
    private final HttpServer http;

    public MockMayaFm(Path dir) throws IOException {
        file = dir.resolve("minecraft.json");
        http = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        http.createContext("/", x -> {
            String path = x.getRequestURI().getPath();
            String body = new String(x.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            byte[] out;
            int code = 200;
            if (path.equals("/coperta")) out = cover(Integer.parseInt(x.getRequestURI().getQuery().replaceAll("\\D", "")));
            else if (!("Bearer " + TOKEN).equals(x.getRequestHeaders().getFirst("Authorization"))) {
                refused++;
                code = 401;
                out = "{}".getBytes();
            } else {
                if (path.equals("/control")) run(body);
                out = (path.equals("/state") ? state() : "{}").getBytes(StandardCharsets.UTF_8);
            }
            x.sendResponseHeaders(code, out.length);
            x.getResponseBody().write(out);
            x.close();
        });
        http.start();
        write(TOKEN);
    }

    public void write(String token) throws IOException {
        Files.writeString(file, "{\"v\":1,\"port\":" + http.getAddress().getPort() + ",\"token\":\"" + token + "\"}");
    }

    public String covers() {
        return "http://127.0.0.1:" + http.getAddress().getPort() + "/coperta?";
    }

    private void run(String body) {
        commands.add(body);
        String value = body.replaceAll(".*\"value\":\"?([^\"}]*)\"?}", "$1");
        if (body.contains("\"toggle\"")) playing = !playing;
        else if (body.contains("\"next\"")) now = (now + 1) % SONGS.length;
        else if (body.contains("\"play\"")) now = Integer.parseInt(value);
        else if (body.contains("\"volume\"")) volume = Double.parseDouble(value);
        else if (body.contains("\"search\"")) query = value;
    }

    private static String song(int i) {
        return "\"title\":\"" + SONGS[i][0] + "\",\"artist\":\"" + SONGS[i][1] + "\",\"cover\":\"https://i.ytimg.com/vi/" + i + "/hqdefault.jpg\",\"duration\":" + SONGS[i][2];
    }

    private String state() {
        StringBuilder found = new StringBuilder();
        if (!query.isEmpty() && !query.equals("nimic")) for (int i = 0; i < SONGS.length; i++) found.append(i == 0 ? "{" : ",{").append(song(i)).append('}');
        return "{" + song(now) + ",\"v\":1,\"ready\":true,\"playing\":" + playing + ",\"position\":61.5,\"volume\":" + volume + ",\"query\":\"" + query + "\",\"searching\":false,\"failed\":false,\"results\":[" + found + "]}";
    }

    /** JPEG 480x360 cu benzi negre, ca imaginile YouTube. */
    public static byte[] cover(int i) throws IOException {
        BufferedImage im = new BufferedImage(480, 360, BufferedImage.TYPE_INT_RGB);
        var g = im.createGraphics();
        g.setColor(Color.getHSBColor(i * 0.13f, 0.7f, 0.9f));
        g.fillRect(0, 45, 480, 270);
        g.setColor(Color.getHSBColor(i * 0.13f + 0.4f, 0.8f, 0.6f));
        g.fillOval(160, 100, 160, 160);
        g.dispose();
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        ImageIO.write(im, "jpg", b);
        return b.toByteArray();
    }

    @Override
    public void close() throws IOException {
        http.stop(0);
        Files.deleteIfExists(file);
    }
}
