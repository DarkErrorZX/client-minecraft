package ro.mayacraft.mock;

import com.sun.net.httpserver.HttpServer;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/** Panel Pterodactyl fals, cu consola live si un server Minecraft fals care raspunde doar la ping. Doar pentru teste. */
public final class MockPanel implements AutoCloseable {
    public final List<String> requests = new CopyOnWriteArrayList<>();
    public final List<String> socketMessages = new CopyOnWriteArrayList<>();
    public final Map<String, String> states = new ConcurrentHashMap<>(Map.of("srv0", "running", "srv1", "running", "srv2", "offline", "bot0", "running", "site", "offline"));
    /** Cale -> continut; folderele se termina cu "/". */
    public final Map<String, String> files = new ConcurrentHashMap<>(Map.of("/plugins/", "", "/world/", "", "/plugins/LuckPerms/", "", "/plugins/chat.yml", "# Chat\nformat: '&7{name}'\ncooldown: 3\nlinks: false\n",
            "/server.properties", "#Minecraft server properties\r\ndifficulty=easy\r\ngamemode=survival\r\nmax-players=20\r\nmotd=\u00a76MayaCraft \u00a7aSurvival\r\nonline-mode=true\r\nview-distance=10\r\n",
            "/ops.json", "[\n  {\n    \"name\": \"Radu\",\n    \"level\": 4,\n    \"bypassesPlayerLimit\": false\n  }\n]\n", "/server.jar", "PK\0"));
    private final HttpServer http;
    private final ServerSocket ws;
    private final ServerSocket minecraft;

    public MockPanel() throws IOException {
        ws = new ServerSocket(0, 5, InetAddress.getLoopbackAddress());
        minecraft = new ServerSocket(0, 5, InetAddress.getLoopbackAddress());
        accept(ws, this::console);
        accept(minecraft, this::status);
        http = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        http.createContext("/", x -> {
            String path = x.getRequestURI().toString();
            String body = new String(x.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            requests.add(x.getRequestMethod() + " " + path + " " + body);
            String id = path.replaceAll("/api/client/servers/([^/]+).*", "$1");
            String out = "";
            if (path.startsWith("/api/client?")) out = list();
            else if (path.endsWith("/resources")) out = "{\"attributes\":{\"current_state\":\"" + states.get(id) + "\",\"resources\":" + usage(37.4) + "}}";
            else if (path.endsWith("/websocket")) out = "{\"data\":{\"token\":\"jwt-" + id + "\",\"socket\":\"ws://127.0.0.1:" + ws.getLocalPort() + "/api/servers/" + id + "/ws\"}}";
            else if (path.contains("/files/")) out = files(x.getRequestURI().getPath().replaceAll(".*/files/", ""), x.getRequestURI().getQuery(), body);
            else if (path.endsWith("/power")) states.put(id, "starting");
            byte[] b = out.getBytes(StandardCharsets.UTF_8);
            x.sendResponseHeaders(b.length == 0 ? 204 : 200, b.length == 0 ? -1 : b.length);
            x.getResponseBody().write(b);
            x.close();
        });
        http.start();
    }

    private String files(String what, String query, String body) {
        String arg = query == null ? "" : query.substring(query.indexOf('=') + 1);
        if (what.equals("contents")) return files.get(arg);
        if (what.equals("write")) files.put(arg, body);
        if (what.equals("list")) {
            String in = arg.endsWith("/") ? arg : arg + "/";
            return "{\"data\":[" + String.join(",", files.entrySet().stream().filter(e -> e.getKey().startsWith(in) && e.getKey().length() > in.length()
                    && !e.getKey().substring(in.length()).replaceAll("/$", "").contains("/")).map(e -> {
                        boolean dir = e.getKey().endsWith("/");
                        String name = e.getKey().substring(in.length()).replace("/", "");
                        return "{\"attributes\":{\"name\":\"" + name + "\",\"size\":" + (name.endsWith(".jar") ? 61_500_000 : e.getValue().length()) + ",\"is_file\":" + !dir + ",\"is_editable\":" + (!dir && !name.endsWith(".jar"))
                                + ",\"modified_at\":\"2026-12-20T18:04:11+00:00\"}}";
                    }).toList()) + "]}";
        }
        if (what.isEmpty() || query != null) return "";
        var o = com.google.gson.JsonParser.parseString(body).getAsJsonObject();
        String root = o.get("root").getAsString() + (o.get("root").getAsString().endsWith("/") ? "" : "/");
        switch (what) {
            case "create-folder" -> files.put(root + o.get("name").getAsString() + "/", "");
            case "delete" -> o.getAsJsonArray("files").forEach(f -> files.keySet().removeIf(k -> (k + "/").startsWith(root + f.getAsString() + "/")));
            case "rename" -> {
                var f = o.getAsJsonArray("files").get(0).getAsJsonObject();
                files.put(root + f.get("to").getAsString(), files.remove(root + f.get("from").getAsString()));
            }
            default -> { }
        }
        return "";
    }

    public String url() {
        return "http://127.0.0.1:" + http.getAddress().getPort();
    }

    public String minecraftAddress() {
        return "127.0.0.1:" + minecraft.getLocalPort();
    }

    private static String usage(double cpu) {
        return "{\"cpu_absolute\":" + cpu + ",\"memory_bytes\":3435973836,\"uptime\":9240000}";
    }

    private static String server(String id, String name, int port, String features, String image, String run) {
        return "{\"attributes\":{\"identifier\":\"" + id + "\",\"name\":\"" + name + "\",\"egg_features\":" + features + ",\"docker_image\":\"" + image
                + "\",\"invocation\":\"" + run + "\",\"limits\":{\"memory\":8192},\"is_suspended\":false,\"relationships\":{\"allocations\":{\"data\":[{\"attributes\":{\"ip\":\"127.0.0.1\",\"port\":"
                + port + ",\"is_default\":true}}]}}}}";
    }

    /** Doua servere evidente, unul Java gasit doar prin ping, un bot si un site. */
    private String list() {
        String java = "ghcr.io/pterodactyl/yolks:java_21";
        return "{\"data\":[" + String.join(",",
                server("bot0", "Bot Discord", 3001, "null", "ghcr.io/parkervcp/yolks:nodejs_20", "npm start"),
                server("srv0", "MayaCraft Survival", 2, "[\"eula\",\"java_version\"]", java, "java -jar custom.jar"),
                server("srv1", "MayaCraft Lobby", minecraft.getLocalPort(), "null", java, "java -jar start.jar"),
                server("site", "Site magazin", 4, "null", "nginx", "nginx"),
                server("srv2", "Test", 5, "null", java, "java -Xms128M -jar server.jar nogui"))
                + "],\"meta\":{\"pagination\":{\"total_pages\":1}}}";
    }

    private interface Client {
        void run(Socket s) throws Exception;
    }

    private static void accept(ServerSocket server, Client client) {
        Thread.ofVirtual().start(() -> {
            while (!server.isClosed()) {
                try {
                    Socket s = server.accept();
                    Thread.ofVirtual().start(() -> {
                        try (s) {
                            client.run(s);
                        } catch (Exception e) {
                            // Clientul a plecat.
                        }
                    });
                } catch (IOException e) {
                    return;
                }
            }
        });
    }

    private void status(Socket s) throws IOException {
        s.getInputStream().read(new byte[256]);
        byte[] json = "{\"version\":{\"name\":\"26.4.1\",\"protocol\":779},\"players\":{\"max\":50,\"online\":3},\"description\":\"Lobby\"}".getBytes(StandardCharsets.UTF_8);
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        b.write(json.length + 2); // sub 126 de octeti: un singur octet de lungime
        b.write(0);
        b.write(json.length);
        b.write(json);
        s.getOutputStream().write(b.toByteArray());
        s.getInputStream().read(new byte[64]);
    }

    private void console(Socket s) throws Exception {
        DataInputStream in = new DataInputStream(s.getInputStream());
        String key = "";
        for (String l = in.readLine(); l != null && !l.isEmpty(); l = in.readLine()) {
            if (l.toLowerCase().startsWith("sec-websocket-key:")) key = l.substring(18).strip();
            if (l.toLowerCase().startsWith("origin:")) socketMessages.add("origin " + l.substring(7).strip());
        }
        String accept = Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-1").digest((key + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").getBytes(StandardCharsets.US_ASCII)));
        OutputStream out = s.getOutputStream();
        out.write(("HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: " + accept + "\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
        while (true) {
            int op = in.readUnsignedByte() & 15;
            int n = in.readUnsignedByte() & 127;
            if (n == 126) n = in.readUnsignedShort();
            byte[] mask = in.readNBytes(4);
            byte[] data = in.readNBytes(n);
            for (int i = 0; i < n; i++) data[i] ^= mask[i % 4];
            if (op == 8) return;
            String text = new String(data, StandardCharsets.UTF_8);
            socketMessages.add(text);
            if (text.contains("\"auth\"")) {
                send(out, "auth success", null);
                send(out, "status", "running");
            } else if (text.contains("send logs")) {
                send(out, "console output", "\\u001b[36m[12:00:01 INFO]\\u001b[0m: Starting minecraft server version 26.4.1");
                send(out, "console output", "\\u001b[33m[12:00:03 WARN]\\u001b[0m: Can't keep up! Is the server overloaded?");
                send(out, "console output", "\\u001b[32m[12:00:09 INFO]\\u001b[0m: Done (8.214s)! For help, type help");
                for (int i = 0; i < 40; i++) send(out, "stats", usage(30 + 45 * Math.abs(Math.sin(i / 5.0))).replace("\"", "\\\"").replace("{", "{\\\"state\\\":\\\"running\\\","));
            } else if (text.contains("send command") && text.contains("[\"list\"]")) {
                game(out, "There are 3 of a max of 20 players online: Notch, jeb_, Player0");
            } else if (text.contains("data get entity ")) {
                // Raspunsurile unui server adevarat 26.4.1.
                String[] a = text.replaceAll(".*data get entity (\\S+) (\\w+).*", "$1 $2").split(" ");
                game(out, a[0] + " has the following entity data: " + switch (a[1]) {
                    case "Health" -> "14.0f";
                    case "foodLevel" -> "17";
                    case "XpLevel" -> "7";
                    case "Pos" -> "[-9.5d, -60.0d, 1.5d]";
                    case "Dimension" -> "\\\"minecraft:overworld\\\"";
                    case "Inventory" -> ("[{components: {'minecraft:damage': 5}, count: 1, Slot: 0b, id: 'minecraft:diamond_sword'}, {count: 64, Slot: 1b, id: 'minecraft:stone'}, "
                            + "{count: 12, Slot: 9b, id: 'minecraft:golden_apple'}, {count: 3, Slot: 22b, id: 'minecraft:ender_pearl'}]").replace("'", "\\\"");
                    default -> "0";
                });
            } else if (text.contains("send command")) {
                send(out, "console output", "[12:01:00 INFO]: Comanda primita");
            }
        }
    }

    private static void game(OutputStream out, String text) throws IOException {
        send(out, "console output", "[03:17:21] [Server thread/INFO]: System chat: " + text);
    }

    private static void send(OutputStream out, String event, String arg) throws IOException {
        byte[] b = ("{\"event\":\"" + event + "\"" + (arg == null ? "" : ",\"args\":[\"" + arg + "\"]") + "}").getBytes(StandardCharsets.UTF_8);
        ByteArrayOutputStream f = new ByteArrayOutputStream();
        f.write(0x81);
        if (b.length < 126) f.write(b.length);
        else {
            f.write(126);
            f.write(b.length >> 8);
            f.write(b.length);
        }
        f.write(b);
        out.write(f.toByteArray());
        out.flush();
    }

    @Override
    public void close() throws IOException {
        http.stop(0);
        ws.close();
        minecraft.close();
    }
}
