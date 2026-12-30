package ro.mayacraft.client.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;
import ro.mayacraft.client.core.PanelClient.Item;
import ro.mayacraft.client.core.PanelClient.PanelException;

/** Schimba continutul unui server: pluginuri, moduri, modpackuri si versiunea. Tot ce este nou se verifica local si se urca inainte ca ceva vechi sa fie atins. */
public final class Installer {
    /** Ce am instalat noi, tinut pe server, ca sa stim ce versiune are fiecare fisier. */
    static final String NOTES = "mayacraft-client.json";
    private static final String STAGE = "mayacraft-nou";
    private static final String NEW_JAR = "mayacraft-nou.jar";
    /** Sub limita de 100 MB pe care o au panelurile la urcare. */
    private static final long CHUNK = 80L << 20;
    private static final long MAX_PACK = 2L << 30;
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final Pattern RUNNING = Pattern.compile("Starting minecraft server version ([0-9][0-9.]*)");
    private static final Pattern HISTORY = Pattern.compile("\\(MC: ([0-9][0-9.]*)\\)");
    private static final Pattern JAR = Pattern.compile("-jar\\s+\"?([A-Za-z0-9._-]+\\.jar)");
    private static final Pattern JAVA = Pattern.compile("(?i)(?:java|jdk|jre)[_:-]?(\\d+)");

    public interface Progress {
        /** part intre 0 si 1. */
        void at(String text, double part);
    }

    /** game gol = necunoscut; jar gol = serverul nu porneste cu un fisier .jar obisnuit. */
    public record Info(Software software, String game, String jar) {}

    public record Content(String file, String title, String number, String project, String sha1, long size) {
        public boolean enabled() {
            return !file.endsWith(".disabled");
        }
    }

    private static final class Note {
        String project = "";
        String title = "";
        String number = "";
        String sha1 = "";
        long size;
    }

    private static final class Notes {
        Software software;
        String game = "";
        long jarSize;
        Map<String, Note> files = new TreeMap<>();
    }

    private final PanelClient panel;
    private final String id;
    private final Store store;

    public Installer(PanelClient panel, String id, Store store) {
        this.panel = panel;
        this.id = id;
        this.store = store;
    }

    private Notes notes(List<Item> root) throws IOException, InterruptedException {
        if (root.stream().noneMatch(i -> i.name().equals(NOTES))) return new Notes();
        try {
            Notes n = GSON.fromJson(panel.read(id, "/" + NOTES), Notes.class);
            if (n == null) return new Notes();
            if (n.files == null) n.files = new TreeMap<>();
            if (n.game == null || !n.game.matches("[0-9.]*")) n.game = "";
            n.files.values().removeIf(v -> v == null || v.project == null || v.title == null || v.number == null || v.sha1 == null);
            return n;
        } catch (JsonParseException e) {
            return new Notes();
        }
    }

    private void write(Notes n) throws IOException, InterruptedException {
        panel.write(id, "/" + NOTES, GSON.toJson(n));
    }

    public Info inspect() throws IOException, InterruptedException {
        List<Item> root = panel.list(id, "/");
        PanelClient.Startup run = panel.startup(id);
        String jar = jar(run);
        Notes n = notes(root);
        long size = root.stream().filter(i -> i.name().equals(jar)).mapToLong(Item::size).findFirst().orElse(-1);
        // Daca fisierul a fost schimbat din panel, notitele noastre nu mai sunt bune.
        if (n.software != null && size == n.jarSize) return new Info(n.software, n.game, jar);
        Software s = guess(root);
        return new Info(s, s == Software.VELOCITY ? "" : game(root, run), jar);
    }

    static String jar(PanelClient.Startup run) {
        Matcher m = JAR.matcher(run.command());
        if (m.find()) return m.group(1);
        String v = run.value("SERVER_JARFILE");
        return run.command().contains("-jar") && Store.safeName(v) && v.endsWith(".jar") ? v : "";
    }

    private Software guess(List<Item> root) throws IOException, InterruptedException {
        Set<String> names = new HashSet<>();
        for (Item i : root) names.add(i.name());
        if (names.contains("velocity.toml")) return Software.VELOCITY;
        if (names.contains("purpur.yml")) return Software.PURPUR;
        if (names.contains("bukkit.yml") || names.contains("spigot.yml") || names.contains("version_history.json")) return Software.PAPER;
        if (names.contains(".fabric") || names.contains("fabric-server-launcher.properties") || names.contains("fabric-server-launch.jar")) return Software.FABRIC;
        if (names.contains("libraries")) {
            for (Item i : panel.list(id, "/libraries")) {
                if (!i.name().equals("net")) continue;
                for (Item k : panel.list(id, "/libraries/net")) {
                    if (k.name().equals("neoforged")) return Software.NEOFORGE;
                    if (k.name().equals("minecraftforge")) return Software.FORGE;
                }
            }
        }
        if (names.contains("mods")) return Software.FABRIC;
        return names.contains("plugins") ? Software.PAPER : Software.VANILLA;
    }

    private String game(List<Item> root, PanelClient.Startup run) throws InterruptedException {
        String found = "";
        if (root.stream().anyMatch(i -> i.name().equals("logs"))) found = find("/logs/latest.log", RUNNING);
        if (found.isEmpty() && root.stream().anyMatch(i -> i.name().equals("version_history.json"))) found = find("/version_history.json", HISTORY);
        for (String k : GAME_VARIABLES) if (found.isEmpty() && run.value(k).matches("[0-9]+(\\.[0-9]+)+")) found = run.value(k);
        return found;
    }

    private String find(String file, Pattern what) throws InterruptedException {
        try {
            Matcher m = what.matcher(panel.read(id, file));
            return m.find() ? m.group(1) : "";
        } catch (IOException e) {
            return ""; // Lipseste sau este prea mare: mai sunt si alte semne.
        }
    }

    private static final List<String> GAME_VARIABLES = List.of("MINECRAFT_VERSION", "MC_VERSION", "VANILLA_VERSION");

    public List<Content> installed(Software s) throws IOException, InterruptedException {
        List<Item> root = panel.list(id, "/");
        if (s.folder.isEmpty() || root.stream().noneMatch(i -> i.folder() && i.name().equals(s.folder))) return List.of();
        Notes n = notes(root);
        List<Content> out = new ArrayList<>();
        for (Item i : panel.list(id, "/" + s.folder)) {
            if (i.folder() || !i.name().matches("(?i).+\\.jar(\\.disabled)?")) continue;
            Note k = n.files.get(key(s, i.name()));
            // Alt fisier cu acelasi nume, pus din panel.
            if (k != null && k.size != i.size()) k = null;
            out.add(k == null ? new Content(i.name(), i.title(), "", "", "", i.size()) : new Content(i.name(), PanelClient.label(k.title), PanelClient.label(k.number), k.project, k.sha1, i.size()));
        }
        return out;
    }

    private static String key(Software s, String file) {
        return s.folder + "/" + (file.endsWith(".disabled") ? file.substring(0, file.length() - 9) : file);
    }

    /** "fabric-api-0.170.1+26.4.1.jar" -> "fabric-api": acelasi plugin sau mod, alta versiune. */
    static String stem(String file) {
        String s = file.toLowerCase(java.util.Locale.ROOT).replaceAll("\\.jar(\\.disabled)?$", "");
        String cut = s.replaceAll("[-_ +.]*(?:mc|v)?\\d.*$", "").replaceAll("[-_ ](fabric|forge|neoforge|paper|spigot|bukkit|purpur|velocity|mc|minecraft)$", "");
        return cut.isEmpty() ? s : cut;
    }

    private static Content same(List<Content> all, Store.Version v) {
        for (Content c : all) if (c.project().equals(v.project())) return c;
        for (Content c : all) if (c.project().isEmpty() && stem(c.file()).equals(stem(v.file().name()))) return c;
        return null;
    }

    /** Pune versiunea aleasa in locul celei vechi, impreuna cu ce are nevoie. replaces = fisierul vechi, daca il stim. Intoarce cate fisiere a pus. */
    public int install(Store.Version v, Info on, String replaces, Progress p) throws IOException, InterruptedException {
        List<Content> have = installed(on.software());
        List<Store.Version> all = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        collect(v, on, have, all, seen);
        Path dir = Files.createTempDirectory("mayacraft");
        try {
            long total = Math.max(1, all.stream().mapToLong(k -> k.file().size()).sum());
            AtomicLong done = new AtomicLong();
            for (Store.Version k : all) {
                store.download(k.file(), dir.resolve(k.file().name()), n -> p.at(Lang.t("Descarc {0}", k.file().name()), 0.6 * done.addAndGet(n) / total));
            }
            List<Item> root = panel.list(id, "/");
            if (root.stream().noneMatch(i -> i.name().equals(on.software().folder))) panel.createFolder(id, "/", on.software().folder);
            Notes n = notes(root);
            for (int i = 0; i < all.size(); i++) {
                Store.Version k = all.get(i);
                String name = k.file().name();
                p.at(Lang.t("Urc {0}", name), 0.6 + 0.4 * i / all.size());
                panel.upload(id, "/" + on.software().folder, name, dir.resolve(name));
                Content old = i == 0 && !replaces.isEmpty() ? have.stream().filter(c -> c.file().equals(replaces)).findFirst().orElse(null) : same(have, k);
                if (old != null && !old.file().equals(name)) {
                    panel.delete(id, "/" + on.software().folder, old.file());
                    n.files.remove(key(on.software(), old.file()));
                }
                Note note = new Note();
                note.project = k.project();
                note.title = store.title(k.project());
                note.number = k.number();
                note.sha1 = k.sha1();
                note.size = Files.size(dir.resolve(name));
                n.files.put(key(on.software(), name), note);
                write(n);
            }
            return all.size();
        } finally {
            wipe(dir);
        }
    }

    private void collect(Store.Version v, Info on, List<Content> have, List<Store.Version> out, Set<String> seen) throws IOException, InterruptedException {
        if (!seen.add(v.project())) return;
        out.add(v);
        if (out.size() > 40) throw new PanelException("Răspuns neașteptat de la sursă.");
        for (Store.Need need : v.needs()) {
            if (seen.contains(need.project())) continue;
            Store.Version k = Store.best(store.versions(need.project(), on.software().loaders, on.game()));
            if (k == null && !need.version().isEmpty()) k = store.version(need.version());
            if (k == null) throw new PanelException("Nu am găsit o versiune potrivită pentru: " + store.title(need.project()));
            // Deja pus: nu il schimbam fara sa ceara cineva.
            if (same(have, k) == null) collect(k, on, have, out, seen);
        }
    }

    /** Afla ce este un fisier pus din alta parte, dupa amprenta. Gol cand nu este de pe Modrinth. */
    public String identify(Software s, Content c) throws IOException, InterruptedException {
        if (!c.project().isEmpty()) return c.project();
        Path tmp = Files.createTempFile("mayacraft", ".jar");
        try {
            panel.download(id, "/" + s.folder + "/" + c.file(), tmp);
            Store.Version v = store.byHash(sha1(tmp));
            if (v == null) return "";
            Notes n = notes(panel.list(id, "/"));
            Note note = new Note();
            note.project = v.project();
            note.title = store.title(v.project());
            note.number = v.number();
            note.sha1 = v.sha1();
            note.size = c.size();
            n.files.put(key(s, c.file()), note);
            write(n);
            return v.project();
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    public void toggle(Software s, Content c) throws IOException, InterruptedException {
        panel.rename(id, "/" + s.folder, c.file(), c.enabled() ? c.file() + ".disabled" : c.file().substring(0, c.file().length() - 9));
    }

    public void remove(Software s, Content c) throws IOException, InterruptedException {
        panel.delete(id, "/" + s.folder, c.file());
        Notes n = notes(panel.list(id, "/"));
        if (n.files.remove(key(s, c.file())) != null) write(n);
    }

    /** Opreste serverul si asteapta. Intoarce true daca mergea. */
    private boolean stop(Progress p) throws IOException, InterruptedException {
        if (panel.stats(id).state().equals("offline")) return false;
        p.at(Lang.t("Opresc serverul..."), 0);
        panel.power(id, PanelClient.Power.STOP);
        for (int i = 0; i < 45; i++) {
            Thread.sleep(2000);
            if (panel.stats(id).state().equals("offline")) return true;
        }
        throw new PanelException("Serverul nu s-a oprit. Nu am schimbat nimic.");
    }

    /** Schimba programul sau versiunea serverului. Fisierul vechi ramane cu numele "...vechi". Intoarce un avertisment sau gol. */
    public String change(Software to, String game, Info now, Progress p) throws IOException, InterruptedException {
        return change(to, game, "", now, p, () -> { });
    }

    private interface Step {
        void run() throws IOException, InterruptedException;
    }

    private String change(Software to, String game, String loader, Info now, Progress p, Step middle) throws IOException, InterruptedException {
        if (now.jar().isEmpty()) throw new PanelException("Serverul nu pornește cu un fișier .jar, deci versiunea se schimbă doar din panel.");
        int java = store.java(game);
        Store.Download d = store.server(to, game, loader).file();
        Path tmp = Files.createTempFile("mayacraft", ".jar");
        try {
            AtomicLong got = new AtomicLong();
            store.download(d, tmp, n -> p.at(Lang.t("Descarc {0}", to.title + " " + game), 0.5 * Math.min(1, got.addAndGet(n) / (double) (d.size() > 0 ? d.size() : 60 << 20))));
            p.at(Lang.t("Urc {0}", to.title + " " + game), 0.55);
            if (has("/", NEW_JAR)) panel.delete(id, "/", NEW_JAR);
            panel.upload(id, "/", NEW_JAR, tmp);
            boolean was = stop(p);
            middle.run();
            p.at(Lang.t("Schimb fișierele..."), 0.9);
            String old = now.jar() + ".vechi";
            if (has("/", now.jar())) {
                if (has("/", old)) panel.delete(id, "/", old);
                panel.rename(id, "/", now.jar(), old);
            }
            panel.rename(id, "/", NEW_JAR, now.jar());
            Notes n = notes(panel.list(id, "/"));
            n.software = to;
            n.game = game;
            n.jarSize = Files.size(tmp);
            write(n);
            String warning = settings(game, java);
            if (was) panel.power(id, PanelClient.Power.START);
            return warning;
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    private boolean has(String folder, String name) throws IOException, InterruptedException {
        return panel.list(id, folder).stream().anyMatch(i -> i.name().equals(name));
    }

    /** Versiunea de Java si variabilele, ca o reinstalare din panel sa aduca tot versiunea noua. */
    private String settings(String game, int java) throws InterruptedException {
        try {
            PanelClient.Startup run = panel.startup(id);
            for (var v : run.variables()) {
                String to = GAME_VARIABLES.contains(v.name()) ? game : v.name().equals("BUILD_NUMBER") ? "latest" : v.value();
                if (!v.editable() || to.equals(v.value())) continue;
                try {
                    panel.variable(id, v.name(), to);
                } catch (PanelException e) {
                    // Serverul porneste si fara: variabila conteaza doar la reinstalare.
                }
            }
            String image = panel.image(id);
            if (fits(java(image), java)) return "";
            String best = image(run.images(), java);
            if (best.isEmpty()) return Lang.t("Versiunea asta cere Java {0}, dar panelul nu o oferă pentru serverul tău.", java);
            panel.image(id, best);
            return "";
        } catch (IOException e) {
            return Lang.t("Nu am putut verifica versiunea de Java. Serverul cere Java {0}.", java);
        }
    }

    static int java(String image) {
        Matcher m = JAVA.matcher(image);
        int out = 0;
        while (m.find()) out = Integer.parseInt(m.group(1).length() > 3 ? "0" : m.group(1));
        return out;
    }

    /** Jocul vechi (Java 8) nu porneste pe Java prea noua; de la 17 incolo merge si una mai noua. */
    static boolean fits(int has, int needs) {
        return has == needs || needs >= 17 && has > needs || needs == 16 && has == 17 || needs == 8 && has == 11;
    }

    static String image(List<String> images, int needs) {
        String best = "";
        for (String i : images) if (fits(java(i), needs) && (best.isEmpty() || java(i) < java(best))) best = i;
        return best;
    }

    private record PackFile(String path, Store.Download file) {}

    /** Pune un modpack Fabric de pe Modrinth. Modurile vechi raman pe server, intr-un folder cu data. Intoarce un avertisment sau gol. */
    public String modpack(Store.Version v, Info now, Progress p) throws IOException, InterruptedException {
        if (now.jar().isEmpty()) throw new PanelException("Serverul nu pornește cu un fișier .jar, deci versiunea se schimbă doar din panel.");
        Path dir = Files.createTempDirectory("mayacraft");
        try {
            Path pack = dir.resolve("pack.zip");
            store.download(v.file(), pack, n -> p.at(Lang.t("Descarc {0}", v.file().name()), 0));
            try (ZipFile zip = new ZipFile(pack.toFile())) {
                JsonObject index = index(zip);
                String game;
                String loader;
                List<PackFile> files;
                try {
                    JsonObject needs = index.getAsJsonObject("dependencies");
                    if (!needs.has("fabric-loader")) throw new PanelException("Modpackul nu este pentru Fabric.");
                    game = needs.get("minecraft").getAsString();
                    loader = needs.get("fabric-loader").getAsString();
                    if (!game.matches("[0-9.]+") || !loader.matches("[0-9A-Za-z.+-]+")) throw new IllegalStateException();
                    files = files(index);
                } catch (RuntimeException e) {
                    throw new PanelException("Modpackul este stricat sau nesigur.");
                }
                Path got = Files.createDirectory(dir.resolve("f"));
                fetch(files, got, p);
                // Modurile stau separat, ca schimbarea lor sa fie o singura redenumire.
                Map<String, Path> mods = new TreeMap<>();
                Map<String, Path> rest = new TreeMap<>();
                for (int i = 0; i < files.size(); i++) (files.get(i).path().startsWith("mods/") ? mods : rest).put(files.get(i).path(), got.resolve(String.valueOf(i)));
                overrides(zip, Files.createDirectory(dir.resolve("o")), mods, rest);
                if (has("/", STAGE)) panel.delete(id, "/", STAGE);
                panel.createFolder(id, "/", STAGE);
                send("/" + STAGE, mods, dir, p, 0.4, 0.75);
                return change(Software.FABRIC, game, loader, now, (text, part) -> p.at(text, 0.75 + 0.2 * part), () -> {
                    if (has("/", "mods")) panel.rename(id, "/", "mods", "mods-vechi-" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")));
                    if (mods.isEmpty()) panel.createFolder(id, "/", "mods");
                    else panel.rename(id, "/", STAGE + "/mods", "mods");
                    panel.delete(id, "/", STAGE);
                    send("/", rest, dir, p, 0.9, 0.95);
                    Notes n = notes(panel.list(id, "/"));
                    n.files.keySet().removeIf(k -> k.startsWith("mods/"));
                    write(n);
                });
            }
        } finally {
            wipe(dir);
        }
    }

    private static JsonObject index(ZipFile zip) throws IOException {
        ZipEntry e = zip.getEntry("modrinth.index.json");
        if (e == null) throw new PanelException("Modpackul este stricat sau nesigur.");
        try (InputStream in = zip.getInputStream(e)) {
            return JsonParser.parseString(new String(in.readNBytes(32 << 20), StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (RuntimeException x) {
            throw new PanelException("Modpackul este stricat sau nesigur.");
        }
    }

    private static List<PackFile> files(JsonObject index) throws PanelException {
        List<PackFile> out = new ArrayList<>();
        long total = 0;
        for (JsonElement e : index.getAsJsonArray("files")) {
            JsonObject f = e.getAsJsonObject();
            if (f.has("env") && f.getAsJsonObject("env").has("server") && f.getAsJsonObject("env").get("server").getAsString().equals("unsupported")) continue;
            String path = f.get("path").getAsString();
            String url = f.getAsJsonArray("downloads").get(0).getAsString();
            if (!safePath(path) || !Store.packUrl(url)) throw new IllegalStateException();
            if (core(path)) continue;
            long size = f.get("fileSize").getAsLong();
            if (size < 0) throw new IllegalStateException();
            total += size;
            out.add(new PackFile(path, new Store.Download(url, path.substring(path.lastIndexOf('/') + 1), size, "SHA-512", f.getAsJsonObject("hashes").get("sha512").getAsString())));
        }
        if (total > MAX_PACK || out.size() > 2000) throw new PanelException("Modpackul este prea mare.");
        return out;
    }

    /** Foldere pe care un modpack nu le atinge: programul serverului si lumea jucatorilor (in afara de datapacks). */
    static boolean core(String path) {
        return path.toLowerCase(java.util.Locale.ROOT).matches("(libraries|versions|\\.fabric|\\.mixin\\.out|cache|logs|crash-reports)/.*|world[^/]*/(?!datapacks/).*");
    }

    /** O cale din modpack nu are voie sa iasa din folderul serverului sau sa inlocuiasca fisierele lui de baza. */
    static boolean safePath(String path) {
        for (String part : path.split("/", -1)) if (!part.matches("[^\\\\\\p{Cntrl}\\p{Cf}:]+") || part.equals(".") || part.equals("..")) return false;
        return path.contains("/") || !path.toLowerCase(java.util.Locale.ROOT).matches(".*\\.(jar|sh|bat|vechi)|eula\\.txt|server\\.properties|(ops|whitelist|banned-.*)\\.json|" + Pattern.quote(NOTES));
    }

    private void fetch(List<PackFile> files, Path to, Progress p) throws IOException, InterruptedException {
        long total = Math.max(1, files.stream().mapToLong(f -> f.file().size()).sum());
        AtomicLong done = new AtomicLong();
        Semaphore slots = new Semaphore(6);
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<?>> all = new ArrayList<>();
            for (int i = 0; i < files.size(); i++) {
                Store.Download d = files.get(i).file();
                Path file = to.resolve(String.valueOf(i));
                all.add(pool.submit(() -> {
                    slots.acquire();
                    try {
                        store.download(d, file, n -> p.at(Lang.t("Descarc {0}", d.name()), 0.4 * done.addAndGet(n) / total));
                    } finally {
                        slots.release();
                    }
                    return null;
                }));
            }
            try {
                for (Future<?> f : all) f.get();
            } catch (ExecutionException e) {
                pool.shutdownNow();
                throw e.getCause() instanceof IOException io ? io : new IOException(e.getCause());
            }
        }
    }

    /** server-overrides castiga in fata lui overrides. */
    private static void overrides(ZipFile zip, Path dir, Map<String, Path> mods, Map<String, Path> rest) throws IOException {
        long total = 0;
        int count = 0;
        for (String prefix : List.of("overrides/", "server-overrides/")) {
            for (var it = zip.entries(); it.hasMoreElements(); ) {
                ZipEntry e = it.nextElement();
                if (e.isDirectory() || !e.getName().startsWith(prefix)) continue;
                String path = e.getName().substring(prefix.length());
                if (!safePath(path)) {
                    if (path.contains("/")) throw new PanelException("Modpackul este stricat sau nesigur.");
                    continue; // server.properties si altele asemenea raman ale tale.
                }
                if (core(path)) continue;
                Path file = dir.resolve(String.valueOf(count++));
                try (InputStream in = zip.getInputStream(e); OutputStream out = Files.newOutputStream(file)) {
                    byte[] b = new byte[1 << 16];
                    for (int n; (n = in.read(b)) > 0; ) {
                        total += n;
                        if (total > MAX_PACK || count > 20000) throw new PanelException("Modpackul este prea mare.");
                        out.write(b, 0, n);
                    }
                }
                (path.startsWith("mods/") ? mods : rest).put(path, file);
            }
        }
    }

    /** Urca fisierele in arhive si le desface pe server: mult mai putine cereri decat unul cate unul. */
    private void send(String folder, Map<String, Path> files, Path dir, Progress p, double from, double to) throws IOException, InterruptedException {
        long total = 1;
        for (Path f : files.values()) total += Files.size(f);
        long sent = 0;
        var left = new ArrayList<>(files.entrySet());
        while (!left.isEmpty()) {
            Path zip = dir.resolve("urca.zip");
            long size = 0;
            int n = 0;
            try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(zip))) {
                while (n < left.size() && (n == 0 || size + Files.size(left.get(n).getValue()) <= CHUNK)) {
                    out.putNextEntry(new ZipEntry(left.get(n).getKey()));
                    Files.copy(left.get(n).getValue(), out);
                    size += Files.size(left.get(n).getValue());
                    n++;
                }
            }
            p.at(Lang.t("Urc {0} fișiere...", left.size()), from + (to - from) * sent / total);
            String name = "mayacraft-" + System.nanoTime() + ".zip";
            panel.upload(id, folder, name, zip);
            panel.decompress(id, folder, name);
            panel.delete(id, folder, name);
            sent += size;
            left.subList(0, n).clear();
        }
    }

    private static String sha1(Path p) throws IOException {
        try (InputStream in = Files.newInputStream(p)) {
            MessageDigest d = MessageDigest.getInstance("SHA-1");
            byte[] b = new byte[1 << 16];
            for (int n; (n = in.read(b)) > 0; ) d.update(b, 0, n);
            return HexFormat.of().formatHex(d.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IOException(e);
        }
    }

    private static void wipe(Path dir) throws IOException {
        try (var all = Files.walk(dir)) {
            for (Path f : all.sorted(java.util.Comparator.reverseOrder()).toList()) Files.deleteIfExists(f);
        }
    }
}
