package ro.mayacraft.client.core;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import ro.mayacraft.client.core.PanelClient.PanelException;

/** Skinul si pelerinele contului, direct la Mojang, cu sesiunea cu care a pornit jocul. Sesiunea nu pleaca nicaieri altundeva. */
public final class SkinApi {
    private static final URI MOJANG = URI.create("https://api.minecraftservices.com");
    private static final String TEXTURES = "https://textures.minecraft.net/texture/";

    /** texture este adresa imaginii. */
    public record Cape(String id, String name, String texture, boolean active) {}

    public record Profile(String name, List<Cape> capes) {}

    private final URI base;
    private final String textures;
    private final String token;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).followRedirects(HttpClient.Redirect.NEVER).build();

    /** test este null in joc; testele dau adresa unui Mojang fals. */
    public SkinApi(String token, String test) throws PanelException {
        // Lansatoarele fara cont pun aici "0" sau alt cuvant scurt.
        if (!token.matches("[\\x21-\\x7e]{20,}")) throw new PanelException("Skinul și pelerina se schimbă doar cu un cont Minecraft cumpărat.");
        this.token = token;
        base = test == null ? MOJANG : URI.create(test);
        textures = test == null ? TEXTURES : test + "/texture/";
    }

    public Profile profile() throws IOException, InterruptedException {
        return read(call("GET", "", null, null));
    }

    public Profile skin(byte[] png, boolean slim) throws IOException, InterruptedException {
        String edge = "maya" + UUID.randomUUID().toString().replace("-", "");
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        b.write(("--" + edge + "\r\nContent-Disposition: form-data; name=\"variant\"\r\n\r\n" + (slim ? "slim" : "classic") + "\r\n--" + edge
                + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"skin.png\"\r\nContent-Type: image/png\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        b.write(png);
        b.write(("\r\n--" + edge + "--\r\n").getBytes(StandardCharsets.UTF_8));
        return read(call("POST", "/skins", "multipart/form-data; boundary=" + edge, b.toByteArray()));
    }

    /** id gol = fara pelerina. */
    public Profile cape(String id) throws IOException, InterruptedException {
        if (id.isEmpty()) return read(call("DELETE", "/capes/active", null, null));
        JsonObject o = new JsonObject();
        o.addProperty("capeId", id);
        return read(call("PUT", "/capes/active", "application/json", o.toString().getBytes(StandardCharsets.UTF_8)));
    }

    /** Imaginea unei pelerine; se cere fara sesiune. */
    public byte[] texture(String url) throws IOException, InterruptedException {
        return SkinFile.cape(send(HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(15)).build()));
    }

    private byte[] call(String method, String path, String type, byte[] body) throws IOException, InterruptedException {
        var r = HttpRequest.newBuilder(URI.create(base + "/minecraft/profile" + path)).timeout(Duration.ofSeconds(20))
                .header("Authorization", "Bearer " + token).header("Accept", "application/json")
                .method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofByteArray(body));
        if (type != null) r.header("Content-Type", type);
        return send(r.build());
    }

    private byte[] send(HttpRequest r) throws IOException, InterruptedException {
        HttpResponse<byte[]> a;
        try {
            a = http.sendAsync(r, i -> HttpResponse.BodySubscribers.limiting(HttpResponse.BodySubscribers.ofByteArray(), SkinFile.MAX_BYTES)).get(25, TimeUnit.SECONDS);
        } catch (ExecutionException | TimeoutException e) {
            throw new PanelException("Mojang nu răspunde. Încearcă mai târziu.");
        }
        if (a.statusCode() == 200) return a.body();
        throw new PanelException(switch (a.statusCode()) {
            case 400 -> "Mojang nu a primit imaginea. Încearcă alt skin.";
            case 401 -> "Sesiunea Minecraft a expirat. Repornește jocul din launcher.";
            case 403, 404 -> "Skinul și pelerina se schimbă doar cu un cont Minecraft cumpărat.";
            case 429 -> "Prea multe schimbări. Așteaptă un minut.";
            default -> "Mojang nu răspunde. Încearcă mai târziu.";
        });
    }

    private Profile read(byte[] body) throws PanelException {
        try {
            JsonObject o = JsonParser.parseString(new String(body, StandardCharsets.UTF_8)).getAsJsonObject();
            List<Cape> capes = new ArrayList<>();
            if (o.has("capes")) for (JsonElement e : o.getAsJsonArray("capes")) {
                JsonObject c = e.getAsJsonObject();
                String id = c.get("id").getAsString();
                // Mojang scrie adresa cu http; o cerem cu https si doar de la ei.
                String url = c.get("url").getAsString().replaceFirst("^http://textures\\.minecraft\\.net/", "https://textures.minecraft.net/");
                if (!id.matches("[A-Za-z0-9-]{1,64}") || !url.startsWith(textures) || !url.substring(textures.length()).matches("[A-Za-z0-9]{1,80}")) continue;
                capes.add(new Cape(id, PanelClient.label(c.has("alias") ? c.get("alias").getAsString() : ""), url, c.get("state").getAsString().equals("ACTIVE")));
            }
            return new Profile(o.get("name").getAsString(), List.copyOf(capes));
        } catch (RuntimeException e) {
            throw new PanelException("Mojang nu răspunde. Încearcă mai târziu.");
        }
    }
}
