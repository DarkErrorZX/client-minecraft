package ro.mayacraft.client.core;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Flow;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** Client pentru API-ul "client" al panelului Pterodactyl. Apelurile blocheaza: se ruleaza pe alt fir. */
public final class PanelClient {
    /** memoryMb este 0 cand nu are limita. */
    public record Server(String id, String name, String address, ServerKind kind, boolean suspended, int memoryMb) {}

    public record SocketLogin(String token, URI url) {}

    public record Stats(String state, double cpu, long memoryBytes, long uptimeMs) {}

    /** name este exact numele din panel, bun pentru cereri; pe ecran se arata label(name). */
    public record Item(String name, boolean folder, boolean editable, long size, String modified) {
        public String title() {
            return label(name);
        }
    }

    public enum Power { START, STOP, RESTART }

    public static class PanelException extends IOException {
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
        if (!"https".equals(uri.getScheme()) && !(local(uri) && "http".equals(uri.getScheme()))) {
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
                    out.add(new Server(a.get("identifier").getAsString(), label(a.get("name").getAsString()), address(a),
                            ServerKind.of(strings(a, "egg_features"), text(a, "docker_image"), text(a, "invocation")),
                            a.has("is_suspended") && a.get("is_suspended").getAsBoolean(), memory(a)));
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

    public SocketLogin socketLogin(String id) throws IOException, InterruptedException {
        JsonObject root = parse(send("GET", "/api/client/servers/" + checkId(id) + "/websocket", null));
        URI url;
        String token;
        try {
            JsonObject d = root.getAsJsonObject("data");
            token = d.get("token").getAsString();
            url = URI.create(d.get("socket").getAsString());
        } catch (RuntimeException e) {
            throw new PanelException("Răspuns neașteptat de la panel.");
        }
        if (!"wss".equals(url.getScheme()) && !(local(base) && local(url))) throw new PanelException("Consola nu folosește o legătură sigură (wss).");
        return new SocketLogin(token, url);
    }

    WebSocket openSocket(URI url, WebSocket.Listener listener) throws IOException, InterruptedException {
        // Wings primeste doar legaturi care vin "de pe" adresa panelului.
        String origin = base.getScheme() + "://" + base.getRawAuthority();
        try {
            return http.newWebSocketBuilder().connectTimeout(Duration.ofSeconds(8)).header("Origin", origin).buildAsync(url, listener).get();
        } catch (ExecutionException e) {
            throw new IOException(e.getCause());
        }
    }

    private static String enc(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8).replace("+", "%20");
    }

    private static String files(String id, String what) throws PanelException {
        return "/api/client/servers/" + checkId(id) + "/files/" + what;
    }

    /** Intai folderele, apoi fisierele, dupa nume. */
    public List<Item> list(String id, String folder) throws IOException, InterruptedException {
        List<Item> out = new ArrayList<>();
        try {
            for (JsonElement e : parse(send("GET", files(id, "list?directory=" + enc(folder)), null)).getAsJsonArray("data")) {
                JsonObject a = e.getAsJsonObject().getAsJsonObject("attributes");
                String name = a.get("name").getAsString();
                if (name.isEmpty() || name.contains("/") || name.equals("..")) continue;
                boolean dir = !a.get("is_file").getAsBoolean();
                out.add(new Item(name, dir, !dir && a.has("is_editable") && a.get("is_editable").getAsBoolean(), a.get("size").getAsLong(), label(text(a, "modified_at"))));
            }
        } catch (RuntimeException e) {
            throw new PanelException("Răspuns neașteptat de la panel.");
        }
        out.sort(Comparator.comparing((Item i) -> !i.folder()).thenComparing(Item::name, String.CASE_INSENSITIVE_ORDER));
        return out;
    }

    /** Refuza ce nu este text curat, ca salvarea sa nu strice fisierul. */
    public String read(String id, String file) throws IOException, InterruptedException {
        byte[] b = request("GET", files(id, "contents?file=" + enc(file)), null, null);
        try {
            String s = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(b)).toString();
            if (s.indexOf(0) < 0) return s;
        } catch (CharacterCodingException e) {
            // Nu este UTF-8.
        }
        throw new PanelException("Fișierul nu este text și nu poate fi editat aici.");
    }

    public void write(String id, String file, String text) throws IOException, InterruptedException {
        request("POST", files(id, "write?file=" + enc(file)), "text/plain", text);
    }

    public void delete(String id, String folder, String name) throws IOException, InterruptedException {
        JsonArray names = new JsonArray();
        names.add(name);
        JsonObject o = new JsonObject();
        o.addProperty("root", folder);
        o.add("files", names);
        send("POST", files(id, "delete"), o.toString());
    }

    public void rename(String id, String folder, String from, String to) throws IOException, InterruptedException {
        JsonObject f = new JsonObject();
        f.addProperty("from", from);
        f.addProperty("to", to);
        JsonArray all = new JsonArray();
        all.add(f);
        JsonObject o = new JsonObject();
        o.addProperty("root", folder);
        o.add("files", all);
        send("PUT", files(id, "rename"), o.toString());
    }

    public void createFolder(String id, String folder, String name) throws IOException, InterruptedException {
        JsonObject o = new JsonObject();
        o.addProperty("root", folder);
        o.addProperty("name", name);
        send("POST", files(id, "create-folder"), o.toString());
    }

    public record Variable(String name, String value, boolean editable) {}

    /** Comanda de pornire, variabilele si imaginile Docker din care se poate alege. */
    public record Startup(String command, List<Variable> variables, List<String> images) {
        String value(String name) {
            return variables.stream().filter(v -> v.name().equals(name)).map(Variable::value).findFirst().orElse("");
        }
    }

    public Startup startup(String id) throws IOException, InterruptedException {
        JsonObject root = parse(send("GET", "/api/client/servers/" + checkId(id) + "/startup", null));
        try {
            List<Variable> all = new ArrayList<>();
            for (JsonElement e : root.getAsJsonArray("data")) {
                JsonObject a = e.getAsJsonObject().getAsJsonObject("attributes");
                String value = text(a, "server_value");
                all.add(new Variable(a.get("env_variable").getAsString(), value.isEmpty() ? text(a, "default_value") : value, a.get("is_editable").getAsBoolean()));
            }
            JsonObject meta = root.getAsJsonObject("meta");
            List<String> images = new ArrayList<>();
            if (meta.has("docker_images") && meta.get("docker_images").isJsonObject()) for (var e : meta.getAsJsonObject("docker_images").entrySet()) images.add(e.getValue().getAsString());
            return new Startup(text(meta, "startup_command"), all, images);
        } catch (RuntimeException e) {
            throw new PanelException("Răspuns neașteptat de la panel.");
        }
    }

    public void variable(String id, String name, String value) throws IOException, InterruptedException {
        JsonObject o = new JsonObject();
        o.addProperty("key", name);
        o.addProperty("value", value);
        send("PUT", "/api/client/servers/" + checkId(id) + "/startup/variable", o.toString());
    }

    public String image(String id) throws IOException, InterruptedException {
        JsonObject root = parse(send("GET", "/api/client/servers/" + checkId(id), null));
        try {
            return text(root.getAsJsonObject("attributes"), "docker_image");
        } catch (RuntimeException e) {
            throw new PanelException("Răspuns neașteptat de la panel.");
        }
    }

    public void image(String id, String image) throws IOException, InterruptedException {
        JsonObject o = new JsonObject();
        o.addProperty("docker_image", image);
        send("PUT", "/api/client/servers/" + checkId(id) + "/settings/docker-image", o.toString());
    }

    /** Adresa de unica folosinta de pe masina serverului. Cheia API nu se trimite acolo. */
    private String signed(String path) throws IOException, InterruptedException {
        JsonObject root = parse(send("GET", path, null));
        try {
            String s = root.getAsJsonObject("attributes").get("url").getAsString();
            URI u = URI.create(s);
            if ("https".equals(u.getScheme()) || local(base) && local(u)) return s;
        } catch (RuntimeException e) {
            throw new PanelException("Răspuns neașteptat de la panel.");
        }
        throw new PanelException("Panelul nu folosește o legătură sigură pentru fișiere.");
    }

    /** Urca un fisier de orice fel; il inlocuieste pe cel cu acelasi nume. */
    public void upload(String id, String folder, String name, Path file) throws IOException, InterruptedException {
        String mark = "mayacraft" + java.util.UUID.randomUUID().toString().replace("-", "");
        String head = "--" + mark + "\r\nContent-Disposition: form-data; name=\"files\"; filename=\"" + name.replaceAll("\\p{Cntrl}", "").replace("\"", "%22") + "\"\r\nContent-Type: application/octet-stream\r\n\r\n";
        URI to = URI.create(signed(files(id, "upload")) + "&directory=" + enc(folder));
        HttpRequest r = HttpRequest.newBuilder(to).timeout(Duration.ofMinutes(15)).header("Content-Type", "multipart/form-data; boundary=" + mark)
                .POST(HttpRequest.BodyPublishers.concat(HttpRequest.BodyPublishers.ofString(head), HttpRequest.BodyPublishers.ofFile(file), HttpRequest.BodyPublishers.ofString("\r\n--" + mark + "--\r\n"))).build();
        int s = http.send(r, HttpResponse.BodyHandlers.discarding()).statusCode();
        if (s == 413) throw new PanelException("Fișierul depășește limita de urcare a panelului.");
        if (s < 200 || s >= 300) throw new PanelException("Urcarea fișierului nu a mers: " + s);
    }

    public void download(String id, String file, Path to) throws IOException, InterruptedException {
        URI from = URI.create(signed(files(id, "download?file=" + enc(file))));
        HttpResponse<InputStream> r = http.send(HttpRequest.newBuilder(from).timeout(Duration.ofSeconds(60)).build(), HttpResponse.BodyHandlers.ofInputStream());
        try (InputStream in = r.body(); OutputStream out = Files.newOutputStream(to)) {
            if (r.statusCode() != 200) throw new PanelException("Eroare de la panel: " + r.statusCode());
            long left = 400L << 20;
            byte[] b = new byte[1 << 16];
            for (int n; (n = in.read(b)) > 0; ) {
                if ((left -= n) < 0) throw new PanelException("Fișierul este prea mare.");
                out.write(b, 0, n);
            }
        }
    }

    public void decompress(String id, String folder, String name) throws IOException, InterruptedException {
        JsonObject o = new JsonObject();
        o.addProperty("root", folder);
        o.addProperty("file", name);
        request("POST", files(id, "decompress"), "application/json", o.toString(), 300);
    }

    public URI keysPage() {
        return URI.create(base + "/account/api");
    }

    static boolean local(URI u) {
        return "localhost".equals(u.getHost()) || "127.0.0.1".equals(u.getHost());
    }

    private static String checkId(String id) throws PanelException {
        if (!id.matches("[A-Za-z0-9-]{1,64}")) throw new PanelException("ID de server nevalid.");
        return id;
    }

    private String send(String method, String path, String body) throws IOException, InterruptedException {
        return new String(request(method, path, "application/json", body), StandardCharsets.UTF_8);
    }

    private byte[] request(String method, String path, String type, String body) throws IOException, InterruptedException {
        return request(method, path, type, body, 20);
    }

    private byte[] request(String method, String path, String type, String body, int seconds) throws IOException, InterruptedException {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(base + path)).timeout(Duration.ofSeconds(seconds == 20 ? 12 : seconds))
                .header("Authorization", "Bearer " + key).header("Accept", "application/json");
        if (body == null) b.GET();
        else b.header("Content-Type", type).method(method, HttpRequest.BodyPublishers.ofString(body));
        int s;
        byte[] reply;
        // Limita de timp acopera si corpul raspunsului, iar cea de marime opreste un raspuns fara sfarsit.
        var pending = http.sendAsync(b.build(), info -> new Limited());
        try {
            HttpResponse<byte[]> res = pending.get(seconds, TimeUnit.SECONDS);
            s = res.statusCode();
            reply = res.body();
        } catch (TimeoutException e) {
            pending.cancel(true);
            throw new PanelException("Panelul răspunde prea greu.");
        } catch (ExecutionException e) {
            throw e.getCause() instanceof IOException io ? io : new IOException(e.getCause());
        }
        if (s >= 200 && s < 300) return reply;
        throw new PanelException(switch (s) {
            case 401 -> "Cheia API nu este acceptată de panel.";
            case 403 -> "Cheia API nu are acces la acțiunea asta.";
            case 404 -> "Nu am găsit serverul sau API-ul la adresa asta.";
            case 409 -> "Serverul este ocupat (instalare sau mentenanță).";
            case 429 -> "Prea multe cereri. Așteaptă puțin.";
            default -> s >= 300 && s < 400 ? "Panelul redirecționează. Folosește adresa finală." : "Eroare de la panel: " + s;
        });
    }

    static final class Limited implements HttpResponse.BodySubscriber<byte[]> {
        private static final int MAX = 4 << 20;
        private final HttpResponse.BodySubscriber<byte[]> all = HttpResponse.BodySubscribers.ofByteArray();
        private Flow.Subscription source;
        private long size;

        @Override
        public CompletionStage<byte[]> getBody() {
            return all.getBody();
        }

        @Override
        public void onSubscribe(Flow.Subscription s) {
            source = s;
            all.onSubscribe(s);
        }

        @Override
        public void onNext(List<ByteBuffer> part) {
            for (ByteBuffer b : part) size += b.remaining();
            if (size > MAX) {
                source.cancel();
                all.onError(new PanelException("Răspunsul panelului este prea mare."));
            } else {
                all.onNext(part);
            }
        }

        @Override
        public void onError(Throwable e) {
            all.onError(e);
        }

        @Override
        public void onComplete() {
            if (size <= MAX) all.onComplete();
        }
    }

    /** Text de la panel pentru ecran: fara coduri de culoare, caractere ascunse sau inversate. */
    static String label(String s) {
        return label(s, 64);
    }

    static String label(String s, int max) {
        String clean = s.replaceAll("\u00a7.?", "").replaceAll("[\\p{Cntrl}\\p{Cf}]", "").strip();
        return clean.length() > max ? clean.substring(0, max) : clean;
    }

    private static JsonObject parse(String s) throws PanelException {
        try {
            return JsonParser.parseString(s).getAsJsonObject();
        } catch (RuntimeException e) {
            throw new PanelException("Adresa nu răspunde ca un panel Pterodactyl.");
        }
    }

    static String text(JsonObject o, String k) {
        return o.has(k) && !o.get(k).isJsonNull() ? o.get(k).getAsString() : "";
    }

    private static List<String> strings(JsonObject o, String k) {
        List<String> out = new ArrayList<>();
        if (o.has(k) && o.get(k).isJsonArray()) for (JsonElement e : o.getAsJsonArray(k)) if (e.isJsonPrimitive()) out.add(e.getAsString());
        return out;
    }

    private static int memory(JsonObject a) {
        return a.has("limits") && a.getAsJsonObject("limits").has("memory") ? a.getAsJsonObject("limits").get("memory").getAsInt() : 0;
    }

    /** Adresele interne (Docker, retea locala) nu ajuta jucatorul; atunci luam numele nodului. */
    private static boolean internal(String ip) {
        return ip.matches("0\\.0\\.0\\.0|::|127\\..*|10\\..*|192\\.168\\..*|172\\.(1[6-9]|2\\d|3[01])\\..*");
    }

    private String address(JsonObject a) {
        try {
            for (JsonElement e : a.getAsJsonObject("relationships").getAsJsonObject("allocations").getAsJsonArray("data")) {
                JsonObject x = e.getAsJsonObject().getAsJsonObject("attributes");
                if (x.get("is_default").getAsBoolean()) {
                    String alias = text(x, "ip_alias");
                    String host = alias.isEmpty() ? x.get("ip").getAsString() : alias;
                    if (!local(base) && internal(host) && a.has("sftp_details")) host = a.getAsJsonObject("sftp_details").get("ip").getAsString();
                    int port = x.get("port").getAsInt();
                    return host.matches("[\\p{L}\\p{N}._:\\[\\]-]{1,255}") && port > 0 && port < 65536 ? host + ":" + port : "";
                }
            }
        } catch (RuntimeException e) {
            // Fara permisiune la alocari panelul nu trimite adresa.
        }
        return "";
    }
}
