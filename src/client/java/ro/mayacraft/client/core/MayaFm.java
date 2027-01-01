package ro.mayacraft.client.core;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;

/** Vorbeste cu aplicatia Maya FM de pe acelasi calculator. Portul si cheia le scrie ea intr-un fisier din contul jucatorului. */
public final class MayaFm {
    private static final int MAX_STATE = 64 * 1024;
    private static final int MAX_COVER = 2 * 1024 * 1024;
    private static final int MAX_SIDE = 2000;
    public static final int COVER = 96;
    /** Aplicatia amplifica fisierele proprii pana la 200%. */
    public static final double MAX_VOLUME = 2;

    public record Song(String title, String artist, String cover, int seconds) {}

    /** ready este false cat timp pagina din aplicatie inca se incarca. */
    public record State(boolean ready, Song song, boolean playing, double position, double volume, String query, boolean searching, boolean failed, List<Song> results) {}

    private final Path file;
    private final String covers;
    private final HttpClient local = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).proxy(HttpClient.Builder.NO_PROXY)
            .followRedirects(HttpClient.Redirect.NEVER).connectTimeout(Duration.ofSeconds(2)).build();
    private final HttpClient web = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).connectTimeout(Duration.ofSeconds(8)).build();

    /** covers este null in joc; testele dau adresa de unde vin imaginile false. */
    public MayaFm(Path file, String covers) {
        this.file = file;
        this.covers = covers;
    }

    /** Unde isi tine aplicatia datele pe fiecare sistem. */
    public static Path file(String os, String home, String appData) {
        os = os.toLowerCase(Locale.ROOT);
        Path base = os.contains("win") ? appData == null ? Path.of(home, "AppData", "Roaming") : Path.of(appData)
                : os.contains("mac") ? Path.of(home, "Library", "Application Support") : Path.of(home, ".config");
        return base.resolve("Maya FM").resolve("minecraft.json");
    }

    public boolean present() {
        return Files.isRegularFile(file);
    }

    public State state() throws IOException, InterruptedException {
        return parse(call("/state", null));
    }

    /** value poate fi null, numar sau text. */
    public void send(String what, Object value) throws IOException, InterruptedException {
        JsonObject o = new JsonObject();
        o.addProperty("do", what);
        if (value instanceof Number n) o.addProperty("value", n);
        else if (value != null) o.addProperty("value", value.toString());
        call("/control", o.toString());
    }

    private String call(String path, String body) throws IOException, InterruptedException {
        int port;
        String token;
        try {
            if (Files.size(file) > 1000) throw new IOException("fisier necunoscut");
            JsonObject o = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
            port = o.get("port").getAsInt();
            token = o.get("token").getAsString();
        } catch (RuntimeException e) {
            throw new IOException("fisier stricat", e);
        }
        if (port < 1 || port > 65535 || !token.matches("[0-9a-f]{64}")) throw new IOException("fisier necunoscut");
        var r = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path)).timeout(Duration.ofSeconds(3)).header("Authorization", "Bearer " + token);
        if (body != null) r.header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(body));
        return new String(send(local, r.build(), MAX_STATE, 4), StandardCharsets.UTF_8);
    }

    private static byte[] send(HttpClient http, HttpRequest r, int max, int seconds) throws IOException, InterruptedException {
        HttpResponse<byte[]> a;
        try {
            a = http.sendAsync(r, i -> HttpResponse.BodySubscribers.limiting(HttpResponse.BodySubscribers.ofByteArray(), max)).get(seconds, TimeUnit.SECONDS);
        } catch (ExecutionException | TimeoutException e) {
            throw new IOException("fara raspuns", e);
        }
        if (a.statusCode() != 200) throw new IOException("raspuns " + a.statusCode());
        return a.body();
    }

    static State parse(String json) throws IOException {
        try {
            JsonObject o = JsonParser.parseString(json).getAsJsonObject();
            List<Song> found = new ArrayList<>();
            for (JsonElement e : o.getAsJsonArray("results")) if (found.size() < 20) found.add(song(e.getAsJsonObject()));
            return new State(flag(o, "ready"), song(o), flag(o, "playing"), number(o, "position", 1e6), number(o, "volume", MAX_VOLUME),
                    text(o, "query", 100), flag(o, "searching"), flag(o, "failed"), List.copyOf(found));
        } catch (RuntimeException e) {
            throw new IOException("raspuns necunoscut", e);
        }
    }

    private static Song song(JsonObject o) {
        return new Song(text(o, "title", 200), text(o, "artist", 200), text(o, "cover", 500), (int) number(o, "duration", 1e6));
    }

    private static boolean flag(JsonObject o, String name) {
        return o.has(name) && o.get(name).getAsBoolean();
    }

    private static double number(JsonObject o, String name, double max) {
        double v = o.has(name) ? o.get(name).getAsDouble() : 0;
        return Double.isNaN(v) ? 0 : Math.clamp(v, 0, max);
    }

    /** Titlurile vin de pe internet: fara coduri de culoare sau caractere de control. */
    private static String text(JsonObject o, String name, int max) {
        String s = o.has(name) ? o.get(name).getAsString().replaceAll("[\\p{Cntrl}\u00a7]", "") : "";
        return s.length() > max ? s.substring(0, max) : s;
    }

    /** Coperti doar de pe serverele de imagini YouTube si SoundCloud. */
    static boolean known(String url) {
        try {
            URI u = URI.create(url);
            return "https".equals(u.getScheme()) && u.getPort() == -1 && u.getUserInfo() == null && u.getHost() != null
                    && u.getHost().matches("([a-z0-9-]+\\.)*(ytimg\\.com|ggpht\\.com|googleusercontent\\.com|sndcdn\\.com)");
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    public byte[] cover(String url) throws IOException, InterruptedException {
        if (!known(url)) throw new IOException("adresa necunoscuta");
        return square(send(web, HttpRequest.newBuilder(URI.create(covers == null ? url : covers + url)).timeout(Duration.ofSeconds(10)).build(), MAX_COVER, 15));
    }

    /** Patrat PNG de COVER pixeli din mijlocul imaginii, fara benzile negre puse de YouTube. */
    public static byte[] square(byte[] data) throws IOException {
        BufferedImage in;
        try (var s = ImageIO.createImageInputStream(new ByteArrayInputStream(data))) {
            var all = ImageIO.getImageReaders(s);
            if (!all.hasNext()) throw new IOException("imagine necunoscuta");
            ImageReader r = all.next();
            try {
                r.setInput(s, true, true);
                if (r.getWidth(0) > MAX_SIDE || r.getHeight(0) > MAX_SIDE) throw new IOException("imagine prea mare");
                in = r.read(0);
            } catch (RuntimeException e) {
                throw new IOException("imagine stricata", e);
            } finally {
                r.dispose();
            }
        }
        int w = in.getWidth();
        int h = in.getHeight();
        boolean bars = Math.abs(w * 3 - h * 4) <= 4;
        int side = Math.max(1, bars ? h * 3 / 4 : Math.min(w, h));
        int x = (w - side) / 2;
        int y = (h - side) / 2;
        BufferedImage out = new BufferedImage(COVER, COVER, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(side > 2 * COVER ? in.getSubimage(x, y, side, side).getScaledInstance(COVER, COVER, java.awt.Image.SCALE_AREA_AVERAGING) : in.getSubimage(x, y, side, side), 0, 0, COVER, COVER, null);
        g.dispose();
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        ImageIO.write(out, "png", b);
        return b.toByteArray();
    }

    public static String time(double seconds) {
        int s = (int) seconds;
        return s >= 3600 ? String.format(Locale.ROOT, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60) : String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60);
    }
}
