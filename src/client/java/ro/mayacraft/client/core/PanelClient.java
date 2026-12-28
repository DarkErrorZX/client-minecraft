package ro.mayacraft.client.core;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/** Client pentru API-ul "client" al panelului Pterodactyl. Apelurile blocheaza: se ruleaza pe alt fir. */
public final class PanelClient {
    public record Server(String id, String name, String description, String address) {}

    public record Stats(String state, double cpu, long memoryBytes, long uptimeMs) {}

    public enum Power { START, STOP, RESTART }

    public static final class PanelException extends IOException {
        public PanelException(String message) {
            super(message);
        }
    }

    private final URI base;
    private final String key;
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(8))
            .followRedirects(HttpClient.Redirect.NEVER) // cheia nu pleaca niciodata spre alt site
            .build();

    public PanelClient(String url, String key) throws PanelException {
        this.base = checkUrl(url);
        this.key = key.strip();
        if (!this.key.matches("[\\x21-\\x7e]+")) throw new PanelException("Cheia API lipsește sau nu este validă.");
    }

    static URI checkUrl(String url) throws PanelException {
        String u = url.strip();
        if (!u.contains("://")) u = "https://" + u;
        while (u.endsWith("/")) u = u.substring(0, u.length() - 1);
        URI uri;
        try {
            uri = URI.create(u);
        } catch (IllegalArgumentException e) {
            throw new PanelException("Adresa panelului nu este validă.");
        }
        String host = uri.getHost();
        if (host == null || uri.getUserInfo() != null || uri.getQuery() != null || uri.getFragment() != null) {
            throw new PanelException("Adresa panelului nu este validă.");
        }
        boolean local = host.equals("localhost") || host.equals("127.0.0.1");
        if (!"https".equals(uri.getScheme()) && !(local && "http".equals(uri.getScheme()))) {
            throw new PanelException("Panelul trebuie să folosească https, altfel cheia poate fi interceptată.");
        }
        return uri;
    }

    public List<Server> servers() throws IOException, InterruptedException {
        List<Server> out = new ArrayList<>();
        int page = 1;
        int pages;
        do {
            JsonObject root = parse(send("GET", "/api/client?page=" + page, null));
            try {
                for (JsonElement e : root.getAsJsonArray("data")) {
                    JsonObject a = e.getAsJsonObject().getAsJsonObject("attributes");
                    out.add(new Server(a.get("identifier").getAsString(), a.get("name").getAsString(), text(a, "description"), address(a)));
                }
                JsonObject meta = root.getAsJsonObject("meta");
                pages = meta == null ? 1 : meta.getAsJsonObject("pagination").get("total_pages").getAsInt();
            } catch (RuntimeException e) {
                throw new PanelException("Răspuns neașteptat de la panel.");
            }
        } while (page++ < Math.min(pages, 20));
        return out;
    }

    public Stats stats(String id) throws IOException, InterruptedException {
        JsonObject root = parse(send("GET", "/api/client/servers/" + checkId(id) + "/resources", null));
        try {
            JsonObject a = root.getAsJsonObject("attributes");
            JsonObject r = a.getAsJsonObject("resources");
            return new Stats(a.get("current_state").getAsString(), r.get("cpu_absolute").getAsDouble(),
                    r.get("memory_bytes").getAsLong(), r.has("uptime") ? r.get("uptime").getAsLong() : 0);
        } catch (RuntimeException e) {
            throw new PanelException("Răspuns neașteptat de la panel.");
        }
    }

    public void power(String id, Power signal) throws IOException, InterruptedException {
        JsonObject body = new JsonObject();
        body.addProperty("signal", signal.name().toLowerCase(java.util.Locale.ROOT));
        send("POST", "/api/client/servers/" + checkId(id) + "/power", body.toString());
    }

    private static String checkId(String id) throws PanelException {
        if (!id.matches("[A-Za-z0-9-]{1,64}")) throw new PanelException("ID de server nevalid.");
        return id;
    }

    private String send(String method, String path, String body) throws IOException, InterruptedException {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(base + path)).timeout(Duration.ofSeconds(12))
                .header("Authorization", "Bearer " + key).header("Accept", "application/json");
        if (body == null) b.GET();
        else b.header("Content-Type", "application/json").method(method, HttpRequest.BodyPublishers.ofString(body));
        HttpResponse<String> res = http.send(b.build(), HttpResponse.BodyHandlers.ofString());
        int s = res.statusCode();
        if (s >= 200 && s < 300) return res.body();
        throw new PanelException(switch (s) {
            case 401 -> "Cheia API nu este acceptată de panel.";
            case 403 -> "Cheia API nu are acces la acțiunea asta.";
            case 404 -> "Nu am găsit serverul sau API-ul la adresa asta.";
            case 409 -> "Serverul este ocupat (instalare sau mentenanță).";
            case 429 -> "Prea multe cereri. Așteaptă puțin.";
            default -> s >= 300 && s < 400 ? "Panelul redirecționează. Folosește adresa finală." : "Eroare de la panel: " + s;
        });
    }

    private static JsonObject parse(String s) throws PanelException {
        try {
            return JsonParser.parseString(s).getAsJsonObject();
        } catch (RuntimeException e) {
            throw new PanelException("Adresa nu răspunde ca un panel Pterodactyl.");
        }
    }

    private static String text(JsonObject o, String k) {
        return o.has(k) && !o.get(k).isJsonNull() ? o.get(k).getAsString() : "";
    }

    private static String address(JsonObject a) {
        try {
            for (JsonElement e : a.getAsJsonObject("relationships").getAsJsonObject("allocations").getAsJsonArray("data")) {
                JsonObject x = e.getAsJsonObject().getAsJsonObject("attributes");
                if (x.get("is_default").getAsBoolean()) {
                    String alias = text(x, "ip_alias");
                    return (alias.isEmpty() ? x.get("ip").getAsString() : alias) + ":" + x.get("port").getAsInt();
                }
            }
        } catch (RuntimeException e) {
            // Fara permisiune la alocari panelul nu trimite adresa.
        }
        return "";
    }
}
