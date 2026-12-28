package ro.mayacraft.mock;

import com.sun.net.httpserver.HttpServer;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Modrinth, Paper, Fabric si Mojang false, cu aceeasi forma a raspunsurilor. Doar pentru teste. */
public final class MockStore implements AutoCloseable {
    public final List<String> requests = new CopyOnWriteArrayList<>();
    /** Ce se descarca de la fiecare adresa, fara "https://". */
    public final Map<String, byte[]> blobs = new ConcurrentHashMap<>();
    private final HttpServer http;

    public MockStore() throws IOException {
        blob("cdn.modrinth.com/Permisiuni-1.0.jar", "PK vechi");
        blob("cdn.modrinth.com/Permisiuni-2.0.jar", "PK nou");
        blob("cdn.modrinth.com/Librarie-3.1.jar", "PK librarie");
        blob("cdn.modrinth.com/lithium-fabric-0.27.jar", "PK lithium");
        blob("fill-data.papermc.io/paper.jar", "PK paper 26.4.1");
        blob("piston-data.mojang.com/server.jar", "PK vanilla");
        blob("meta.fabricmc.net/v2/versions/loader/26.4.1/0.20.1/2.0.1/server/jar", "PK fabric");
        blobs.put("cdn.modrinth.com/pachet.mrpack", pack("mods/lithium-fabric-0.27.jar", "config/lithium.properties"));
        http = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        http.createContext("/", x -> {
            String path = x.getRequestURI().getPath().substring(1);
            String query = x.getRequestURI().getQuery();
            String body = new String(x.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            requests.add(path + "?" + query + " " + body + " " + x.getRequestHeaders().getFirst("Authorization"));
            byte[] out = blobs.containsKey(path) ? blobs.get(path) : answer(path, query == null ? "" : query, body).getBytes(StandardCharsets.UTF_8);
            x.sendResponseHeaders(out.length == 0 ? 404 : 200, out.length == 0 ? -1 : out.length);
            x.getResponseBody().write(out);
            x.close();
        });
        http.start();
    }

    private void blob(String url, String text) {
        blobs.put(url, text.getBytes(StandardCharsets.UTF_8));
    }

    /** Modpack cu un mod descarcat si o configuratie inclusa, la caile date. */
    public byte[] pack(String mod, String config) throws IOException {
        byte[] jar = blobs.get("cdn.modrinth.com/lithium-fabric-0.27.jar");
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(b)) {
            zip.putNextEntry(new ZipEntry("modrinth.index.json"));
            zip.write(("{\"formatVersion\":1,\"files\":[{\"path\":\"" + mod + "\",\"hashes\":{\"sha512\":\"" + hash("SHA-512", jar) + "\"},\"env\":{\"client\":\"required\",\"server\":\"required\"},"
                    + "\"downloads\":[\"https://cdn.modrinth.com/lithium-fabric-0.27.jar\"],\"fileSize\":" + jar.length + "},"
                    + "{\"path\":\"mods/doar-client.jar\",\"hashes\":{\"sha512\":\"0\"},\"env\":{\"client\":\"required\",\"server\":\"unsupported\"},\"downloads\":[\"https://cdn.modrinth.com/nu-exista.jar\"],\"fileSize\":5}],"
                    + "\"dependencies\":{\"minecraft\":\"26.4.1\",\"fabric-loader\":\"0.20.1\"}}").getBytes(StandardCharsets.UTF_8));
            zip.putNextEntry(new ZipEntry("overrides/" + config));
            zip.write("setare=1".getBytes(StandardCharsets.UTF_8));
            zip.putNextEntry(new ZipEntry("overrides/server.properties"));
            zip.write("motd=strain".getBytes(StandardCharsets.UTF_8));
        }
        return b.toByteArray();
    }

    private static String hash(String how, byte[] b) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance(how).digest(b));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private String version(String id, String project, String number, String games, String loader, String file, String needs) {
        byte[] b = blobs.get("cdn.modrinth.com/" + file);
        return "{\"id\":\"" + id + "\",\"project_id\":\"" + project + "\",\"version_number\":\"" + number + "\",\"game_versions\":[" + games + "],\"loaders\":[\"" + loader + "\"],\"version_type\":\"release\",\"date_published\":\"2026-12-01T10:00:00Z\","
                + "\"files\":[{\"primary\":true,\"filename\":\"" + file + "\",\"url\":\"https://cdn.modrinth.com/" + file + "\",\"size\":" + b.length + ",\"hashes\":{\"sha1\":\"" + hash("SHA-1", b) + "\",\"sha512\":\"" + hash("SHA-512", b) + "\"}}],"
                + "\"dependencies\":[" + needs + "]}";
    }

    private static String hit(String id, String title, String text, String author, int downloads) {
        return "{\"project_id\":\"" + id + "\",\"title\":\"" + title + "\",\"description\":\"" + text + "\",\"author\":\"" + author + "\",\"downloads\":" + downloads + "}";
    }

    private String answer(String path, String query, String body) {
        String nou = version("v2", "perms", "2.0", "\"26.4.1\",\"26.3\"", "paper", "Permisiuni-2.0.jar", "{\"dependency_type\":\"required\",\"project_id\":\"lib\",\"version_id\":null}");
        String vechi = version("v1", "perms", "1.0", "\"1.21.4\"", "paper", "Permisiuni-1.0.jar", "");
        if (path.equals("api.modrinth.com/v2/search")) {
            return "{\"hits\":[" + (query.contains("modpack") ? hit("pack", "Survival Optimizat", "Modpack pentru servere, cu moduri de optimizare.", "MayaCraft", 1_250_000)
                    : query.contains("project_type:mod\"") ? hit("lith", "Lithium", "Optimizare pentru server.", "CaffeineMC", 98_000_000)
                    : hit("perms", "Permisiuni", "Grupuri și drepturi pentru jucători.", "lucko", 7_420_000) + "," + hit("lib", "Librarie", "Funcții folosite de alte pluginuri.", "autor", 45_300)) + "]}";
        }
        if (path.equals("api.modrinth.com/v2/project/perms/version")) return "[" + nou + (query.contains("game_versions") ? "" : "," + vechi) + "]";
        if (path.equals("api.modrinth.com/v2/project/lib/version")) return "[" + version("l1", "lib", "3.1", "\"26.4.1\"", "paper", "Librarie-3.1.jar", "") + "]";
        if (path.equals("api.modrinth.com/v2/project/pack/version")) return "[" + version("p1", "pack", "1.4", "\"26.4.1\"", "fabric", "pachet.mrpack", "") + "]";
        if (path.startsWith("api.modrinth.com/v2/project/")) return "{\"title\":\"" + (path.endsWith("perms") ? "Permisiuni" : path.endsWith("lib") ? "Librarie" : "Altul") + "\"}";
        if (path.startsWith("api.modrinth.com/v2/version_files")) {
            for (var e : blobs.entrySet()) {
                String sha = hash("SHA-1", e.getValue());
                if (body.contains(sha) && e.getKey().contains("Permisiuni")) return "{\"" + sha + "\":" + (path.endsWith("update") || e.getKey().contains("2.0") ? nou : vechi) + "}";
            }
            return "{}";
        }
        return switch (path) {
            case "piston-meta.mojang.com/mc/game/version_manifest_v2.json" -> "{\"versions\":[" + String.join(",", List.of("26.4.1", "26.4", "26.3", "1.21.11", "1.21.4", "1.20.1").stream()
                    .map(v -> "{\"id\":\"" + v + "\",\"type\":\"release\",\"url\":\"https://piston-meta.mojang.com/v.json\"}").toList()) + "]}";
            case "piston-meta.mojang.com/v.json" -> "{\"javaVersion\":{\"majorVersion\":25},\"downloads\":{\"server\":{\"sha1\":\"" + hash("SHA-1", blobs.get("piston-data.mojang.com/server.jar")) + "\",\"size\":10,\"url\":\"https://piston-data.mojang.com/server.jar\"}}}";
            case "fill.papermc.io/v3/projects/paper" -> "{\"versions\":{\"26.4\":[\"26.4.1\",\"26.4-rc-1\"],\"26.3\":[\"26.3\"],\"1.21\":[\"1.21.11\",\"1.21.4\"]}}";
            case "fill.papermc.io/v3/projects/paper/versions/26.4.1/builds", "fill.papermc.io/v3/projects/paper/versions/26.3/builds" -> "[{\"id\":93,\"channel\":\"BETA\",\"downloads\":{\"server:default\":{\"size\":15,\"url\":\"https://fill-data.papermc.io/paper.jar\",\"checksums\":{\"sha256\":\""
                    + hash("SHA-256", blobs.get("fill-data.papermc.io/paper.jar")) + "\"}}}}]";
            case "meta.fabricmc.net/v2/versions/game" -> "[{\"version\":\"26.4.1\"},{\"version\":\"26.3\"}]";
            case "meta.fabricmc.net/v2/versions/loader" -> "[{\"version\":\"0.20.1\",\"stable\":true}]";
            case "meta.fabricmc.net/v2/versions/installer" -> "[{\"version\":\"2.0.1\",\"stable\":true}]";
            default -> "";
        };
    }

    public String url() {
        return "http://127.0.0.1:" + http.getAddress().getPort();
    }

    @Override
    public void close() {
        http.stop(0);
    }
}
