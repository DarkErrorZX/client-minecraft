package ro.mayacraft.client.core;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import ro.mayacraft.client.core.PanelClient.PanelException;

/** Legatura cu modulul MayaClient de pe site-ul MayaBill. Apelurile blocheaza: se ruleaza pe alt fir. */
public final class BillingClient {
    /** Cererea de legare: secretul ramane in joc, codul il confirma jucatorul pe site. */
    public record Start(String device, String code, URI page, int seconds, int interval) {}

    /** state: pending, ok, denied sau expired. */
    public record Answer(String state, String token) {}

    /** Asistentul AI al site-ului: cui i se trimit fisierele si cate raspunsuri mai sunt azi. */
    public record Ai(String name, int left) {}

    /** player fals = mesaj al AI-ului. */
    public record Message(boolean player, String text) {}

    /** cut: raspunsul nu a incaput pana la capat. */
    public record Said(String text, boolean cut, int left) {}

    public record Account(String name, String site, String credit, int unpaid, boolean shop) {}

    /** months: 0 = o singura plata sau gratuit; price gol = gratuit. */
    public record Cycle(String id, int months, String price, String setup) {}

    public record Product(int id, String group, String name, List<String> lines, boolean options, boolean stock, boolean limit, List<Cycle> cycles, URI page) {
        public URI page(Cycle c) {
            return URI.create(page + (page.getQuery() == null ? "?" : "&") + "cycle=" + enc(c.id()));
        }
    }

    /** due este AAAA-LL-ZZ sau gol; panel este codul serverului din Pterodactyl, daca se stie. */
    public record Service(int id, String name, String label, String status, String due, String price, int months, String panel, boolean address, boolean renew, boolean live, boolean power, URI page) {
        /** Numele pus de client serverului sau, daca lipseste, al planului. */
        public String shown() {
            return label.isEmpty() ? name : label;
        }
    }

    /** Starea de acum; online este -1 cand nu se stie. */
    public record Live(String state, String address, int online, int max) {}

    /** Ce spune site-ul oricui: datele pentru Discord. Goale daca nu sunt puse. */
    public record Info(String app, String server, String host) {}

    public record Invoice(int id, String number, String due, String left, String text, boolean credit, URI page) {}

    public record Paid(boolean paid, String credit) {}

    public record Free(int id, String address, boolean same) {}

    public record Domain(int id, String name) {}

    /** ipLeft si nameLeft: mai este voie astazi. */
    public record Address(String now, List<Free> free, boolean ipLeft, String name, int domain, List<Domain> domains, boolean nameLeft) {}

    /** named fals = serverul are un nume care inca arata spre adresa veche. */
    public record Moved(String address, String name, boolean named, String panel) {}

    private final URI base;
    private final String token;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8))
            .followRedirects(HttpClient.Redirect.NEVER) // cheia nu pleaca niciodata spre alt site
            .build();

    public BillingClient(String url, String token) throws PanelException {
        try {
            base = PanelClient.checkUrl(url);
        } catch (PanelException e) {
            throw new PanelException("Adresa site-ului nu este validă sau nu folosește https.");
        }
        this.token = token.matches("[A-Za-z0-9_]*") ? token : "";
    }

    public String url() {
        return base.toString();
    }

    public Start start(String name) throws IOException, InterruptedException {
        return read(call(true, "start", "name", name), o -> {
            String code = PanelClient.label(o.get("code").getAsString());
            return new Start(o.get("device").getAsString(), code, page(o), Math.clamp(o.get("expires").getAsInt(), 30, 3600), Math.clamp(o.get("interval").getAsInt(), 2, 60));
        });
    }

    public Answer poll(Start s) throws IOException, InterruptedException {
        return read(call(true, "poll", "device", s.device()), o -> {
            String state = o.get("state").getAsString();
            String token = o.get("token").getAsString();
            if (state.equals("ok") && !token.matches("mck_[A-Za-z0-9]{20,90}")) throw new IllegalStateException();
            return new Answer(state, token);
        });
    }

    /** Ce poarta jucatorii dati: UUID -> loc -> cosmetic. Nu cere cont legat. */
    public java.util.Map<java.util.UUID, java.util.Map<String, String>> cosmetics(java.util.Collection<java.util.UUID> players) throws IOException, InterruptedException {
        String ids = String.join(",", players.stream().map(u -> u.toString().replace("-", "")).toList());
        return read(call(true, "cosget", "u", ids), o -> {
            java.util.Map<java.util.UUID, java.util.Map<String, String>> out = new java.util.HashMap<>();
            for (java.util.UUID u : players) {
                JsonElement e = o.get(u.toString().replace("-", ""));
                if (e == null) continue;
                java.util.Map<String, String> worn = new java.util.HashMap<>();
                for (var x : e.getAsJsonObject().entrySet()) if (worn.size() < 16) worn.put(x.getKey(), x.getValue().getAsString());
                out.put(u, worn);
            }
            return out;
        });
    }

    /**
     * Textul cu care jocul se anunta la Mojang inainte de cosmeticsPublish. Contine adresa site-ului si un numar ales de noi:
     * un site rau nu il poate folosi ca sa intre pe un server Minecraft in locul jucatorului.
     */
    public String proof(String nonce) {
        try {
            byte[] h = java.security.MessageDigest.getInstance("SHA-1").digest(("mayacraft-cosmetice|" + base.getHost().toLowerCase(java.util.Locale.ROOT).replaceFirst("^www\\.", "") + "|" + nonce).getBytes(StandardCharsets.UTF_8));
            return java.util.HexFormat.of().formatHex(h);
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Dupa anuntul la Mojang: salveaza ce poarta jucatorul si da cheia pentru schimbarile urmatoare. */
    public String cosmeticsPublish(String name, String nonce, java.util.Map<String, String> worn) throws IOException, InterruptedException {
        return read(call(true, "cosnew", "name", name, "nonce", nonce, "items", new com.google.gson.Gson().toJson(worn)), o -> {
            String key = o.get("key").getAsString();
            if (!key.matches("[a-f0-9]{64}")) throw new IllegalStateException();
            return key;
        });
    }

    public void cosmeticsUpdate(java.util.UUID player, String key, java.util.Map<String, String> worn) throws IOException, InterruptedException {
        call(true, "cosset", "u", player.toString().replace("-", ""), "key", key, "items", new com.google.gson.Gson().toJson(worn));
    }

    /** Serverul pe care il vad prietenii mei cateva minute; gol = nu mai arat nimic. */
    public void shareServer(java.util.UUID me, String key, String server, java.util.Collection<java.util.UUID> friends) throws IOException, InterruptedException {
        call(true, "matset", "u", plain(me), "key", key, "server", server, "to", String.join(",", friends.stream().map(BillingClient::plain).toList()));
    }

    /** Serverele prietenilor care mi le arata. */
    public java.util.Map<java.util.UUID, String> friendServers(java.util.UUID me, String key, java.util.Collection<java.util.UUID> friends) throws IOException, InterruptedException {
        return read(call(true, "matget", "u", plain(me), "key", key, "of", String.join(",", friends.stream().map(BillingClient::plain).toList())), o -> {
            java.util.Map<java.util.UUID, String> out = new java.util.HashMap<>();
            for (java.util.UUID u : friends) if (o.has(plain(u))) out.put(u, o.get(plain(u)).getAsString());
            return out;
        });
    }

    private static String plain(java.util.UUID u) {
        return u.toString().replace("-", "");
    }

    /** Versiunea clientului de pe site, sau gol; page este pagina de descarcare. */
    public record Latest(String client, URI page) {}

    public Latest latest() throws IOException, InterruptedException {
        return read(call(15, false, "versions"), o -> {
            JsonElement c = o.get("client");
            String v = c == null || c.isJsonNull() ? "" : c.getAsJsonObject().get("version").getAsString();
            return new Latest(v.matches("\\d{1,4}(\\.\\d{1,4}){1,3}") ? v : "", page(o));
        });
    }

    public void logout() throws IOException, InterruptedException {
        call(true, "logout");
    }

    public Account account() throws IOException, InterruptedException {
        return read(call(false, "me"), o -> new Account(str(o, "name"), str(o, "site"), str(o, "credit"), o.get("unpaid").getAsInt(), bool(o, "shop")));
    }

    public List<Product> shop() throws IOException, InterruptedException {
        return list(call(false, "shop"), o -> {
            List<String> lines = new ArrayList<>();
            for (JsonElement l : o.getAsJsonArray("lines")) lines.add(PanelClient.label(l.getAsString(), 90));
            List<Cycle> cycles = new ArrayList<>();
            for (JsonElement e : o.getAsJsonArray("cycles")) {
                JsonObject c = e.getAsJsonObject();
                cycles.add(new Cycle(c.get("id").getAsString(), c.get("months").getAsInt(), str(c, "price"), str(c, "setup")));
            }
            if (cycles.isEmpty()) throw new IllegalStateException("produs fara pret");
            return new Product(o.get("id").getAsInt(), str(o, "group"), str(o, "name"), lines, bool(o, "options"), bool(o, "stock"), bool(o, "limit"), cycles, page(o));
        });
    }

    public List<Service> services() throws IOException, InterruptedException {
        return list(call(false, "services"), o -> new Service(o.get("id").getAsInt(), str(o, "name"), str(o, "label"), str(o, "status"), str(o, "due"), str(o, "price"),
                o.get("months").getAsInt(), str(o, "server"), bool(o, "address"), bool(o, "renew"), bool(o, "live"), bool(o, "power"), page(o)));
    }

    public Live status(int service) throws IOException, InterruptedException {
        return read(call(false, "status&id=" + service), o -> new Live(str(o, "state"), str(o, "address"), o.get("online").getAsInt(), o.get("max").getAsInt()));
    }

    /** signal: start, stop sau restart. Limitele le verifica site-ul. */
    public void power(int service, String signal) throws IOException, InterruptedException {
        call(true, "power", "id", String.valueOf(service), "signal", signal);
    }

    /** null = AI-ul nu este pornit pe site sau contul nu are voie. */
    public Ai assistant() throws IOException, InterruptedException {
        return read(call(false, "me"), o -> !o.has("ai") || o.get("ai").isJsonNull() ? null : new Ai(str(o.getAsJsonObject("ai"), "name"), o.getAsJsonObject("ai").get("left").getAsInt()));
    }

    /** Discutia intreaga; se termina cu un mesaj al jucatorului. */
    public Said ai(List<Message> talk) throws IOException, InterruptedException {
        com.google.gson.JsonArray all = new com.google.gson.JsonArray();
        for (Message m : talk) {
            JsonObject o = new JsonObject();
            o.addProperty("role", m.player() ? "user" : "assistant");
            o.addProperty("text", m.text());
            all.add(o);
        }
        return read(call(95, true, "ai", "messages", all.toString()), o -> new Said(o.get("text").getAsString(), o.get("cut").getAsBoolean(), o.get("left").getAsInt()));
    }

    public Info info() throws IOException, InterruptedException {
        return read(call(false, "info"), o -> {
            JsonObject d = o.getAsJsonObject("discord");
            return new Info(d.get("app").getAsString(), d.get("server").getAsString(), d.get("host").getAsString());
        });
    }

    public List<Invoice> invoices() throws IOException, InterruptedException {
        return list(call(false, "invoices"), this::invoice);
    }

    /** Face factura pentru perioada urmatoare sau o da pe cea deschisa. Nu plateste nimic. */
    public Invoice renew(int service) throws IOException, InterruptedException {
        return read(call(true, "renew", "id", String.valueOf(service)), this::invoice);
    }

    public Paid pay(int invoice) throws IOException, InterruptedException {
        return read(call(true, "pay", "id", String.valueOf(invoice)), o -> new Paid(bool(o, "paid"), str(o, "credit")));
    }

    public Address address(int service) throws IOException, InterruptedException {
        return read(call(false, "address&id=" + service), o -> {
            List<Free> free = new ArrayList<>();
            for (JsonElement e : o.getAsJsonArray("ips")) {
                JsonObject x = e.getAsJsonObject();
                free.add(new Free(x.get("id").getAsInt(), str(x, "address"), bool(x, "same")));
            }
            List<Domain> domains = new ArrayList<>();
            for (JsonElement e : o.getAsJsonArray("domains")) domains.add(new Domain(e.getAsJsonObject().get("id").getAsInt(), str(e.getAsJsonObject(), "domain")));
            return new Address(str(o, "now"), free, o.get("ip_left").getAsInt() > 0, str(o, "name"), o.get("domain").getAsInt(), domains, o.get("name_left").getAsInt() > 0);
        });
    }

    public Moved move(int service, int to) throws IOException, InterruptedException {
        return read(call(true, "setip", "id", String.valueOf(service), "to", String.valueOf(to)), o -> new Moved(str(o, "address"), str(o, "name"), bool(o, "named"), str(o, "server")));
    }

    public String rename(int service, String name, int domain) throws IOException, InterruptedException {
        return read(call(true, "setname", "id", String.valueOf(service), "name", name, "domain", String.valueOf(domain)), o -> str(o, "address"));
    }

    private Invoice invoice(JsonObject o) {
        return new Invoice(o.get("id").getAsInt(), str(o, "number"), str(o, "due"), str(o, "left"), PanelClient.label(PanelClient.text(o, "text"), 90), bool(o, "credit"), page(o));
    }

    private static String str(JsonObject o, String k) {
        return PanelClient.label(PanelClient.text(o, k));
    }

    private static boolean bool(JsonObject o, String k) {
        return o.get(k).getAsBoolean();
    }

    /** Site-ul trimite doar cai; pagina deschisa ramane mereu pe adresa scrisa de jucator. */
    private URI page(JsonObject o) {
        String p = o.get("page").getAsString();
        if (!p.matches("[A-Za-z0-9][A-Za-z0-9_./?=&%-]{0,300}") || p.contains("..") || p.contains("//")) throw new IllegalStateException("cale nevalida");
        return URI.create(base + "/" + p);
    }

    private static String enc(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }

    private interface Reader<T> {
        T read(JsonObject o);
    }

    private static <T> T read(JsonElement data, Reader<T> r) throws PanelException {
        try {
            return r.read(data.getAsJsonObject());
        } catch (RuntimeException e) {
            throw new PanelException("Răspuns neașteptat de la site.");
        }
    }

    private static <T> List<T> list(JsonElement data, Reader<T> r) throws PanelException {
        List<T> out = new ArrayList<>();
        try {
            JsonArray all = data.getAsJsonArray();
            for (JsonElement e : all) out.add(r.read(e.getAsJsonObject()));
        } catch (RuntimeException e) {
            throw new PanelException("Răspuns neașteptat de la site.");
        }
        return out;
    }

    private JsonElement call(boolean post, String action, String... form) throws IOException, InterruptedException {
        return call(45, post, action, form);
    }

    private JsonElement call(int seconds, boolean post, String action, String... form) throws IOException, InterruptedException {
        StringBuilder body = new StringBuilder();
        for (int i = 0; i < form.length; i += 2) body.append(i == 0 ? "" : "&").append(form[i]).append('=').append(enc(form[i + 1]));
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(base + "/index.php?m=mayaclient&a=" + action)).timeout(Duration.ofSeconds(seconds)).header("Accept", "application/json");
        if (!token.isEmpty()) b.header("X-Maya-Token", token);
        if (post) b.header("Content-Type", "application/x-www-form-urlencoded").POST(HttpRequest.BodyPublishers.ofString(body.toString()));
        int s;
        String reply;
        var pending = http.sendAsync(b.build(), info -> new PanelClient.Limited());
        try {
            // Schimbarea adresei asteapta panelul si DNS-ul, deci poate dura.
            HttpResponse<byte[]> res = pending.get(seconds + 5, TimeUnit.SECONDS);
            s = res.statusCode();
            reply = new String(res.body(), StandardCharsets.UTF_8);
        } catch (TimeoutException e) {
            pending.cancel(true);
            throw new PanelException("Site-ul răspunde prea greu.");
        } catch (ExecutionException e) {
            throw new PanelException("Nu mă pot conecta la site.");
        }
        if (s >= 300 && s < 400) throw new PanelException("Site-ul redirecționează. Folosește adresa finală.");
        JsonObject o;
        try {
            o = JsonParser.parseString(reply).getAsJsonObject();
            if (o.get("ok").getAsBoolean()) return o.get("data");
        } catch (RuntimeException e) {
            throw new PanelException("Site-ul nu are modulul MayaClient pornit sau a blocat cererea.");
        }
        String why = PanelClient.label(PanelClient.text(o, "error"), 200);
        if (s == 401) throw new Unlinked(why);
        throw new PanelException(why.isEmpty() ? "Răspuns neașteptat de la site." : why);
    }

    /** Cheia nu mai este buna: a expirat sau jocul a fost deconectat de pe site. */
    public static final class Unlinked extends PanelException {
        Unlinked(String why) {
            super(why);
        }
    }
}
