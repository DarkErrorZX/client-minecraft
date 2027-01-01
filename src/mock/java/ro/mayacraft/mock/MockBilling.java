package ro.mayacraft.mock;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/** Site MayaBill fals, cu raspunsuri de forma celor date de modulul MayaClient. Doar pentru teste. */
public final class MockBilling implements AutoCloseable {
    public static final String TOKEN = "mck_" + "0123456789abcdef".repeat(4);
    public final List<String> requests = new CopyOnWriteArrayList<>();
    public volatile String state = "pending";
    public volatile boolean linked = true;
    public volatile String live = "offline";
    /** Raspuns brut in locul celui obisnuit, ca o pagina de eroare. */
    public volatile String broken;
    /** Raspunsurile AI-ului, pe rand. */
    public final java.util.Queue<String> ai = new java.util.concurrent.ConcurrentLinkedQueue<>();
    public volatile String latest = "99.0.0";
    private volatile boolean paid;
    private volatile String now = "91.99.10.4:25565";
    private volatile String name = "survival.mayacraft.biz";
    private final HttpServer http;

    public MockBilling() throws IOException {
        http = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        http.createContext("/", x -> {
            String query = x.getRequestURI().getQuery();
            String body = new String(x.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            String action = query == null ? "" : query.replaceAll(".*&a=(\\w+).*", "$1");
            requests.add(x.getRequestMethod() + " " + action + " " + body);
            Map<String, String> f = new HashMap<>();
            for (String s : body.split("&")) if (s.indexOf('=') > 0) f.put(s.substring(0, s.indexOf('=')), URLDecoder.decode(s.substring(s.indexOf('=') + 1), StandardCharsets.UTF_8));
            boolean open = action.equals("start") || action.equals("poll") || action.startsWith("cos") || action.equals("info") || action.startsWith("mat") || action.equals("versions");
            boolean ok = open || linked && TOKEN.equals(x.getRequestHeaders().getFirst("X-Maya-Token"));
            String out = broken != null ? broken : ok ? "{\"ok\":true,\"data\":" + data(action, f) + "}" : "{\"ok\":false,\"error\":\"Contul nu mai este legat. Conectează-te din nou.\"}";
            byte[] b = out.getBytes(StandardCharsets.UTF_8);
            x.sendResponseHeaders(broken != null ? 404 : ok ? 200 : 401, b.length);
            x.getResponseBody().write(b);
            x.close();
        });
        http.start();
    }

    private String invoice(boolean credit) {
        return "{\"id\":7,\"number\":\"MC-7\",\"due\":\"2027-01-06\",\"left\":\"20,00 lei\",\"text\":\"Iron 4 GB - Survival (06.01.2027 - 05.02.2027)\",\"credit\":" + credit + ",\"page\":\"clientarea/invoices/7\"}";
    }

    private static String cycles(String month, String year) {
        return "[{\"id\":\"monthly\",\"name\":\"Lunar\",\"months\":1,\"price\":\"" + month + "\",\"setup\":\"\"},{\"id\":\"annually\",\"name\":\"Anual\",\"months\":12,\"price\":\"" + year + "\",\"setup\":\"\"}]";
    }

    private static String product(int id, String name, String lines, boolean options, boolean stock, boolean limit, String cycles) {
        return "{\"id\":" + id + ",\"group\":\"Minecraft\",\"name\":\"" + name + "\",\"lines\":[" + lines + "],\"options\":" + options + ",\"stock\":" + stock + ",\"limit\":" + limit + ",\"cycles\":" + cycles + ",\"page\":\"store/configure/" + id + "\"}";
    }

    private static String service(int id, String name, String label, String status, String panel, boolean active) {
        return "{\"id\":" + id + ",\"name\":\"" + name + "\",\"label\":\"" + label + "\",\"status\":\"" + status + "\",\"due\":\"2027-01-06\",\"price\":\"20,00 lei\",\"months\":1,\"server\":\"" + panel + "\",\"address\":" + active + ",\"live\":" + active + ",\"power\":" + active + ",\"renew\":" + active
                + ",\"invoice\":0,\"page\":\"clientarea/services/" + id + "\"}";
    }

    private String data(String action, Map<String, String> f) {
        return switch (action) {
            case "start" -> "{\"device\":\"secret1\",\"code\":\"BCDF-GH23\",\"page\":\"index.php?m=mayaclient&cod=BCDF-GH23\",\"interval\":1,\"expires\":600,\"site\":\"MayaCraft\"}";
            case "poll" -> "{\"state\":\"" + state + "\",\"token\":\"" + (state.equals("ok") ? TOKEN : "") + "\"}";
            case "cosget" -> "{\"" + f.get("u").split(",")[0] + "\":{\"hat\":\"coroana\",\"pet\":\"nu_exista\"}}";
            case "cosnew" -> "{\"key\":\"" + "ab".repeat(32) + "\"}";
            case "cosset", "matset" -> "{}";
            case "matget" -> {
                StringBuilder b = new StringBuilder();
                String[] of = f.getOrDefault("of", "").split(",");
                for (int i = 0; i < of.length && i < 3; i++) b.append(i == 0 ? "" : ",").append('"').append(of[i]).append("\":\"").append(i == 0 ? "play.mayacraft.biz" : i == 1 ? "file:///c:/x" : "91.99.10.4:25570").append('"');
                yield "{" + b + "}";
            }
            case "versions" -> "{\"launcher\":null,\"client\":{\"version\":\"" + latest + "\",\"size\":1,\"sha256\":\"x\",\"file\":\"client/descarca/pachet\"},\"page\":\"client\"}";
            case "info" -> "{\"api\":3,\"discord\":{\"app\":\"123456789012345678\",\"server\":\"https://mayacraft.biz/intra\",\"host\":\"\"}}";
            case "status" -> "{\"state\":\"" + live + "\",\"address\":\"" + name + "\",\"online\":" + (live.equals("running") ? 3 : -1) + ",\"max\":20}";
            case "ai" -> {
                com.google.gson.JsonObject o = new com.google.gson.JsonObject();
                o.addProperty("text", ai.isEmpty() ? "Nu mai am ce spune." : ai.poll());
                o.addProperty("cut", false);
                o.addProperty("left", 7);
                yield o.toString();
            }
            case "power" -> {
                live = f.get("signal").equals("stop") ? "offline" : "running";
                yield "{\"note\":\"\"}";
            }
            case "me" -> "{\"name\":\"Ana\",\"site\":\"MayaCraft\",\"credit\":\"" + (paid ? "30,00 lei" : "50,00 lei") + "\",\"unpaid\":" + (paid ? 0 : 1) + ",\"shop\":true,\"ai\":{\"name\":\"Claude\",\"left\":9}}";
            case "services" -> "[" + service(1, "Iron 4 GB", "Survival", "Active", "srv0", true) + "," + service(2, "Iron 4 GB", "Skyblock", "Suspended", "", false) + "]";
            case "invoices" -> paid ? "[]" : "[" + invoice(true) + "]";
            case "renew" -> invoice(true);
            case "pay" -> {
                paid = true;
                yield "{\"paid\":true,\"credit\":\"30,00 lei\"}";
            }
            case "shop" -> "[" + product(1, "Iron 4 GB", "\"4 GB RAM\",\"2 nuclee\",\"20 GB SSD\",\"Backup zilnic\"", false, true, false, cycles("20,00 lei", "200,00 lei")) + ","
                    + product(2, "Diamond 8 GB", "\"8 GB RAM\",\"4 nuclee\",\"50 GB SSD\"", true, true, false, cycles("38,50 lei", "385,00 lei")) + ","
                    + product(3, "Netherite 16 GB", "\"16 GB RAM\",\"8 nuclee\"", false, false, false, cycles("70,00 lei", "700,00 lei")) + ","
                    + product(4, "Gratuit", "\"1 GB RAM\"", false, true, true, "[{\"id\":\"free\",\"name\":\"Gratuit\",\"months\":0,\"price\":\"\",\"setup\":\"\"}]") + "]";
            case "address" -> "{\"now\":\"" + now + "\",\"ips\":[{\"id\":60,\"address\":\"91.99.10.5:25565\",\"same\":false},{\"id\":61,\"address\":\"91.99.10.5:25570\",\"same\":false},{\"id\":4,\"address\":\"91.99.10.4:25571\",\"same\":true}],\"ip_left\":1,\"name\":\""
                    + name + "\",\"domain\":1,\"domains\":[{\"id\":1,\"domain\":\"mayacraft.biz\"},{\"id\":2,\"domain\":\"joaca.test\"}],\"name_left\":1}";
            case "setip" -> {
                now = "91.99.10.5:25565";
                yield "{\"address\":\"" + now + "\",\"name\":\"" + name + "\",\"named\":true,\"server\":\"srv0\"}";
            }
            case "setname" -> {
                name = f.get("name") + (f.get("domain").equals("1") ? ".mayacraft.biz" : ".joaca.test");
                yield "{\"address\":\"" + name + "\"}";
            }
            default -> "{}";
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
