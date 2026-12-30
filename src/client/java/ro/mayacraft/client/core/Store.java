package ro.mayacraft.client.core;

import com.google.gson.Gson;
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
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.function.LongConsumer;
import ro.mayacraft.client.core.PanelClient.PanelException;

/** Sursele oficiale: Modrinth pentru continut, Paper, Purpur, Fabric si Mojang pentru server. Cheia panelului nu ajunge niciodata aici. */
public final class Store {
    public enum Type { PLUGIN, MOD, MODPACK }

    public record Project(String id, String title, String description, String author, long downloads) {}

    /** algorithm gol = sursa nu publica o semnatura. size 0 = necunoscuta. */
    public record Download(String url, String name, long size, String algorithm, String hash) {}

    public record Version(String id, String project, String number, List<String> games, List<String> loaders, String channel, String date, Download file, String sha1, List<Need> needs) {}

    /** beta = autorii nu o considera inca stabila. */
    public record Server(Download file, boolean beta) {}

    /** Alt proiect fara de care nu porneste; version poate lipsi. */
    public record Need(String project, String version) {}

    public static final int PAGE = 20;
    private static final long MAX_FILE = 400L << 20;
    private static final int MAX_JSON = 16 << 20;
    /** De aici accepta Modrinth fisiere in modpackuri. */
    private static final List<String> PACK_HOSTS = List.of("cdn.modrinth.com", "github.com", "raw.githubusercontent.com", "gitlab.com");
    private static final String MODRINTH = "https://api.modrinth.com/v2/";
    private static final String PAPER = "https://fill.papermc.io/v3/projects/paper";
    private static final String PURPUR = "https://api.purpurmc.org/v2/purpur";
    private static final String FABRIC = "https://meta.fabricmc.net/v2/versions/";
    private static final String MOJANG = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json";

    /** Doar pentru teste: toate adresele trec pe la un server local, "http://127.0.0.1:1234". */
    public static volatile String mirror;

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).followRedirects(HttpClient.Redirect.NEVER).build();

    public List<Project> search(Type type, Software on, String game, String query, int offset) throws IOException, InterruptedException {
        JsonArray facets = new JsonArray();
        facets.add(any("project_type:", List.of(type.name().toLowerCase(java.util.Locale.ROOT))));
        facets.add(any("categories:", type == Type.MODPACK ? Software.FABRIC.loaders : on.loaders));
        if (!game.isEmpty()) facets.add(any("versions:", List.of(game)));
        if (type != Type.PLUGIN) facets.add(any("server_side:", List.of("required", "optional")));
        JsonObject root = json(MODRINTH + "search?limit=" + PAGE + "&offset=" + offset + "&index=" + (query.isBlank() ? "downloads" : "relevance") + "&query=" + enc(query.strip()) + "&facets=" + enc(facets.toString())).getAsJsonObject();
        return read(() -> {
            List<Project> out = new ArrayList<>();
            for (JsonElement e : root.getAsJsonArray("hits")) {
                JsonObject h = e.getAsJsonObject();
                out.add(new Project(id(h.get("project_id").getAsString()), label(h, "title"), label(h, "description"), label(h, "author"), h.get("downloads").getAsLong()));
            }
            return out;
        });
    }

    private static JsonArray any(String prefix, List<String> values) {
        JsonArray a = new JsonArray();
        for (String v : values) a.add(prefix + v);
        return a;
    }

    /** Cele mai noi intai. */
    public List<Version> versions(String project, List<String> loaders, String game) throws IOException, InterruptedException {
        JsonArray all = json(MODRINTH + "project/" + id(project) + "/version?include_changelog=false&loaders=" + enc(new Gson().toJson(loaders))
                + (game.isEmpty() ? "" : "&game_versions=" + enc(new Gson().toJson(List.of(game))))).getAsJsonArray();
        return read(() -> {
            List<Version> out = new ArrayList<>();
            for (JsonElement e : all) {
                Version v = version(e.getAsJsonObject());
                if (v != null) out.add(v);
            }
            return out;
        });
    }

    /** Cea mai noua versiune stabila; una de proba doar daca nu exista alta. */
    public static Version best(List<Version> all) {
        return all.stream().filter(v -> v.channel().equals("release")).findFirst().orElse(all.isEmpty() ? null : all.getFirst());
    }

    public Version version(String id) throws IOException, InterruptedException {
        JsonObject o = json(MODRINTH + "version/" + id(id)).getAsJsonObject();
        return read(() -> version(o));
    }

    public String title(String project) throws IOException, InterruptedException {
        JsonObject o = json(MODRINTH + "project/" + id(project)).getAsJsonObject();
        return read(() -> label(o, "title"));
    }

    /** Versiunea dupa amprenta fisierului; null cand nu este de pe Modrinth. */
    public Version byHash(String sha1) throws IOException, InterruptedException {
        JsonObject all = post("version_files", List.of(sha1), null, "");
        return read(() -> all.has(sha1) ? version(all.getAsJsonObject(sha1)) : null);
    }

    /** Dintre amprentele date, cele ale unor fisiere publicate pe Modrinth. */
    public java.util.Set<String> published(Collection<String> sha1) throws IOException, InterruptedException {
        java.util.Set<String> out = new java.util.HashSet<>(post("version_files", sha1, null, "").keySet());
        out.retainAll(sha1);
        return out;
    }

    /** Pentru fiecare amprenta, cea mai noua versiune potrivita. */
    public Map<String, Version> updates(Collection<String> sha1, List<String> loaders, String game) throws IOException, InterruptedException {
        JsonObject all = post("version_files/update", sha1, loaders, game);
        return read(() -> {
            Map<String, Version> out = new HashMap<>();
            for (var e : all.entrySet()) {
                Version v = version(e.getValue().getAsJsonObject());
                if (v != null) out.put(e.getKey(), v);
            }
            return out;
        });
    }

    private JsonObject post(String path, Collection<String> sha1, List<String> loaders, String game) throws IOException, InterruptedException {
        JsonObject body = new JsonObject();
        body.add("hashes", new Gson().toJsonTree(sha1));
        body.addProperty("algorithm", "sha1");
        if (loaders != null) body.add("loaders", new Gson().toJsonTree(loaders));
        if (!game.isEmpty()) body.add("game_versions", new Gson().toJsonTree(List.of(game)));
        return parse(call(MODRINTH + path, body.toString())).getAsJsonObject();
    }

    private static Version version(JsonObject o) {
        JsonObject file = null;
        for (JsonElement e : o.getAsJsonArray("files")) {
            JsonObject f = e.getAsJsonObject();
            if (file == null || f.get("primary").getAsBoolean()) file = f;
        }
        if (file == null) return null;
        String name = file.get("filename").getAsString();
        String url = file.get("url").getAsString();
        if (!safeName(name) || !"cdn.modrinth.com".equals(host(url))) return null;
        JsonObject h = file.getAsJsonObject("hashes");
        List<Need> needs = new ArrayList<>();
        for (JsonElement e : o.getAsJsonArray("dependencies")) {
            JsonObject d = e.getAsJsonObject();
            if (!d.get("dependency_type").getAsString().equals("required") || d.get("project_id").isJsonNull()) continue;
            needs.add(new Need(id(d.get("project_id").getAsString()), d.get("version_id").isJsonNull() ? "" : id(d.get("version_id").getAsString())));
        }
        return new Version(id(o.get("id").getAsString()), id(o.get("project_id").getAsString()), label(o, "version_number"), strings(o, "game_versions"), strings(o, "loaders"),
                o.get("version_type").getAsString(), label(o, "date_published"),
                new Download(url, name, file.get("size").getAsLong(), "SHA-512", h.get("sha512").getAsString()), h.get("sha1").getAsString(), needs);
    }

    /** Versiunile de joc pentru care exista serverul, cele mai noi intai. Doar versiuni finale. */
    public List<String> games(Software s) throws IOException, InterruptedException {
        List<String> all = new ArrayList<>();
        JsonObject root = json(MOJANG).getAsJsonObject();
        List<String> has = switch (s) {
            case PAPER -> {
                JsonObject v = json(PAPER).getAsJsonObject().getAsJsonObject("versions");
                List<String> out = new ArrayList<>();
                for (String k : v.keySet()) out.addAll(strings(v, k));
                yield out;
            }
            case PURPUR -> strings(json(PURPUR).getAsJsonObject(), "versions");
            case FABRIC -> {
                List<String> out = new ArrayList<>();
                for (JsonElement e : json(FABRIC + "game").getAsJsonArray()) out.add(e.getAsJsonObject().get("version").getAsString());
                yield out;
            }
            default -> null;
        };
        return read(() -> {
            for (JsonElement e : root.getAsJsonArray("versions")) {
                JsonObject v = e.getAsJsonObject();
                String id = v.get("id").getAsString();
                // Mojang nu publica server.jar inainte de 1.2.5.
                if (v.get("type").getAsString().equals("release") && (has == null ? !id.matches("1\\.[01](\\..*)?|1\\.2(\\.[1-4])?") : has.contains(id))) all.add(id);
            }
            return all;
        });
    }

    private JsonObject mojang(String game) throws IOException, InterruptedException {
        for (JsonElement e : json(MOJANG).getAsJsonObject().getAsJsonArray("versions")) {
            JsonObject v = e.getAsJsonObject();
            if (v.get("id").getAsString().equals(game)) return json(v.get("url").getAsString()).getAsJsonObject();
        }
        throw new PanelException("Nu există server pentru versiunea asta.");
    }

    /** Versiunea de Java ceruta de joc. */
    public int java(String game) throws IOException, InterruptedException {
        JsonObject o = mojang(game);
        return read(() -> o.has("javaVersion") ? o.getAsJsonObject("javaVersion").get("majorVersion").getAsInt() : 8);
    }

    /** loader: versiunea de Fabric ceruta de un modpack; gol = cea mai noua. */
    public Server server(Software s, String game, String loader) throws IOException, InterruptedException {
        switch (s) {
            case PAPER -> {
                JsonArray builds = json(PAPER + "/versions/" + enc(game) + "/builds").getAsJsonArray();
                return read(() -> {
                    JsonObject best = null;
                    for (JsonElement e : builds) {
                        JsonObject b = e.getAsJsonObject();
                        boolean stable = stable(b);
                        if (best == null || stable && !stable(best) || stable == stable(best) && b.get("id").getAsInt() > best.get("id").getAsInt()) best = b;
                    }
                    if (best == null) throw new IllegalStateException();
                    JsonObject d = best.getAsJsonObject("downloads").getAsJsonObject("server:default");
                    return new Server(new Download(official(d.get("url").getAsString(), "papermc.io"), "server.jar", d.get("size").getAsLong(), "SHA-256", d.getAsJsonObject("checksums").get("sha256").getAsString()), !stable(best));
                });
            }
            case PURPUR -> {
                JsonObject b = json(PURPUR + "/" + enc(game) + "/latest").getAsJsonObject();
                return read(() -> new Server(new Download(PURPUR + "/" + enc(game) + "/" + b.get("build").getAsInt() + "/download", "server.jar", 0, "MD5", b.get("md5").getAsString()), false));
            }
            case FABRIC -> {
                String l = loader.isEmpty() ? stable("loader") : loader;
                return new Server(new Download(FABRIC + "loader/" + enc(game) + "/" + enc(l) + "/" + enc(stable("installer")) + "/server/jar", "server.jar", 0, "", ""), false);
            }
            default -> {
                JsonObject o = mojang(game);
                return read(() -> {
                    JsonObject d = o.getAsJsonObject("downloads").getAsJsonObject("server");
                    return new Server(new Download(official(d.get("url").getAsString(), "mojang.com"), "server.jar", d.get("size").getAsLong(), "SHA-1", d.get("sha1").getAsString()), false);
                });
            }
        }
    }

    private static boolean stable(JsonObject build) {
        String c = build.get("channel").getAsString();
        return c.equals("STABLE") || c.equals("RECOMMENDED");
    }

    private String stable(String what) throws IOException, InterruptedException {
        JsonArray all = json(FABRIC + what).getAsJsonArray();
        return read(() -> {
            for (JsonElement e : all) if (e.getAsJsonObject().get("stable").getAsBoolean()) return e.getAsJsonObject().get("version").getAsString();
            return all.get(0).getAsJsonObject().get("version").getAsString();
        });
    }

    static boolean packUrl(String url) {
        return PACK_HOSTS.contains(host(url));
    }

    private static String official(String url, String domain) {
        String h = host(url);
        if (!h.equals(domain) && !h.endsWith("." + domain)) throw new IllegalStateException();
        return url;
    }

    /** Gol cand adresa nu este https. */
    static String host(String url) {
        try {
            URI u = URI.create(url);
            return "https".equals(u.getScheme()) && u.getHost() != null && u.getUserInfo() == null && u.getPort() == -1 ? u.getHost() : "";
        } catch (IllegalArgumentException e) {
            return "";
        }
    }

    /** Un nume de fisier, nu o cale: vine de pe internet si ajunge pe server. */
    static boolean safeName(String s) {
        return s.length() <= 160 && s.matches("[^/\\\\\\p{Cntrl}\\p{Cf}:*?\"<>|]+") && !s.startsWith(".");
    }

    /** Descarca in fisier si verifica marimea si semnatura. seen primeste cati octeti au venit. */
    public void download(Download d, Path to, LongConsumer seen) throws IOException, InterruptedException {
        if (d.size() > MAX_FILE) throw new PanelException("Fișierul este prea mare.");
        MessageDigest hash;
        try {
            hash = MessageDigest.getInstance(d.algorithm().isEmpty() ? "SHA-1" : d.algorithm());
        } catch (NoSuchAlgorithmException e) {
            throw new IOException(e);
        }
        long total = 0;
        try {
            HttpResponse<InputStream> r = send(request(d.url()).timeout(Duration.ofSeconds(60)).build(), d.algorithm().isEmpty());
            try (InputStream in = r.body(); OutputStream out = Files.newOutputStream(to)) {
                if (r.statusCode() != 200) throw new PanelException("Descărcarea nu a mers: " + d.name());
                byte[] b = new byte[1 << 16];
                for (int n; (n = in.read(b)) > 0; ) {
                    total += n;
                    if (total > MAX_FILE) throw new PanelException("Fișierul este prea mare.");
                    hash.update(b, 0, n);
                    out.write(b, 0, n);
                    seen.accept(n);
                }
            }
        } catch (PanelException e) {
            throw e;
        } catch (IOException e) {
            throw new PanelException("Descărcarea nu a mers: " + d.name());
        }
        boolean good = d.algorithm().isEmpty() ? jar(to) : HexFormat.of().formatHex(hash.digest()).equalsIgnoreCase(d.hash());
        if (!good || d.size() > 0 && total != d.size()) throw new PanelException("Fișierul descărcat este greșit sau incomplet: " + d.name());
    }

    /** Urmeaza redirectionarile doar spre https si niciodata spre reteaua jucatorului. Fara amprenta (same), nici spre alt site. */
    private HttpResponse<InputStream> send(HttpRequest first, boolean same) throws IOException, InterruptedException {
        HttpRequest q = first;
        for (int i = 0; ; i++) {
            HttpResponse<InputStream> r = http.send(q, HttpResponse.BodyHandlers.ofInputStream());
            String next = r.headers().firstValue("Location").orElse("");
            if (r.statusCode() / 100 != 3 || next.isEmpty()) return r;
            r.body().close();
            if (i == 5 || !q.method().equals("GET")) throw new IOException("Prea multe redirectionari");
            URI to;
            try {
                to = q.uri().resolve(next);
            } catch (IllegalArgumentException e) {
                throw new IOException("Redirectionare nevalida");
            }
            if (!redirect(q.uri(), to, same)) throw new IOException("Redirectionare nesigura blocata");
            q = HttpRequest.newBuilder(first, (n, v) -> true).uri(to).build();
        }
    }

    static boolean redirect(URI from, URI to, boolean same) throws IOException {
        String h = host(to.toString());
        if (h.isEmpty() || same && !h.equalsIgnoreCase(from.getHost()) || NetGuard.literalLocal(h)) return false;
        for (var a : java.net.InetAddress.getAllByName(h)) if (NetGuard.local(a)) return false;
        return true;
    }

    private static boolean jar(Path p) throws IOException {
        try (InputStream in = Files.newInputStream(p)) {
            return in.read() == 'P' && in.read() == 'K';
        }
    }

    private JsonElement json(String url) throws IOException, InterruptedException {
        return parse(call(url, null));
    }

    private String call(String url, String body) throws IOException, InterruptedException {
        HttpRequest.Builder b = request(url).timeout(Duration.ofSeconds(20)).header("Accept", "application/json");
        if (body != null) b.header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(body));
        String host = URI.create(url).getHost();
        try {
            HttpResponse<InputStream> r = send(b.build(), false);
            try (InputStream in = r.body()) {
                if (r.statusCode() == 429) throw new PanelException("Prea multe cereri. Așteaptă puțin.");
                if (r.statusCode() != 200) throw new PanelException("Eroare de la sursă: " + host + " " + r.statusCode());
                byte[] all = in.readNBytes(MAX_JSON + 1);
                if (all.length > MAX_JSON) throw new PanelException("Răspuns neașteptat de la sursă.");
                return new String(all, StandardCharsets.UTF_8);
            }
        } catch (PanelException e) {
            throw e;
        } catch (IOException e) {
            throw new PanelException("Nu mă pot conecta la: " + host);
        }
    }

    private static HttpRequest.Builder request(String url) {
        String m = mirror;
        return HttpRequest.newBuilder(URI.create(m == null ? url : m + "/" + url.substring("https://".length()))).header("User-Agent", "minecraft-server-manager/1.0");
    }

    private interface Reader<T> {
        T get();
    }

    private static <T> T read(Reader<T> r) throws PanelException {
        try {
            return r.get();
        } catch (RuntimeException e) {
            throw new PanelException("Răspuns neașteptat de la sursă.");
        }
    }

    private static JsonElement parse(String s) throws PanelException {
        return read(() -> JsonParser.parseString(s));
    }

    private static String id(String s) {
        if (!s.matches("[A-Za-z0-9_-]{1,64}")) throw new IllegalArgumentException("id");
        return s;
    }

    private static String label(JsonObject o, String k) {
        if (!o.has(k) || o.get(k).isJsonNull()) return "";
        String s = o.get(k).getAsString().replaceAll("\u00a7.?", "").replaceAll("[\\p{Cntrl}\\p{Cf}]", " ").strip();
        return s.length() > 300 ? s.substring(0, 300) : s;
    }

    private static List<String> strings(JsonObject o, String k) {
        List<String> out = new ArrayList<>();
        if (o.has(k) && o.get(k).isJsonArray()) for (JsonElement e : o.getAsJsonArray(k)) out.add(e.getAsString());
        return out;
    }

    private static String enc(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8).replace("+", "%20");
    }
}
