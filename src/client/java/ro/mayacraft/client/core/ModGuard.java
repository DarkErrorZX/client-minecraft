package ro.mayacraft.client.core;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

/**
 * Tine minte amprenta SHA-256 a fiecarui mod si semnaleaza ce e nou sau schimbat.
 * Informeaza, nu blocheaza: un mod rau deja pornit ruleaza cu aceleasi drepturi ca jocul.
 */
public final class ModGuard {
    public enum Status { KNOWN, NEW, CHANGED }

    public record Entry(String file, String sha256, Status status) {}

    private final Path mods;
    private final Path store;

    public ModGuard(Path mods, Path store) {
        this.mods = mods;
        this.store = store;
    }

    public List<Entry> scan() throws IOException {
        Map<String, String> known = read();
        // Prima pornire: ce a venit cu pachetul devine punctul de plecare.
        boolean first = known == null;
        List<Entry> out = new ArrayList<>();
        if (Files.isDirectory(mods)) {
            List<Path> jars;
            try (Stream<Path> s = Files.list(mods)) {
                jars = s.filter(p -> p.getFileName().toString().endsWith(".jar") && Files.isRegularFile(p)).sorted().toList();
            }
            for (Path p : jars) {
                String name = p.getFileName().toString();
                String hash = hash(p);
                String old = first ? hash : known.get(name);
                out.add(new Entry(name, hash, old == null ? Status.NEW : old.equals(hash) ? Status.KNOWN : Status.CHANGED));
            }
        }
        if (first) approve(out);
        return out;
    }

    public void approve(List<Entry> entries) throws IOException {
        Map<String, String> map = new TreeMap<>();
        for (Entry e : entries) map.put(e.file(), e.sha256());
        Files.createDirectories(store.toAbsolutePath().getParent());
        Files.writeString(store, new Gson().toJson(map));
    }

    private Map<String, String> read() throws IOException {
        if (!Files.exists(store)) return null;
        try {
            Map<String, String> m = new Gson().fromJson(Files.readString(store), new TypeToken<TreeMap<String, String>>() {});
            return m == null ? Map.of() : m;
        } catch (JsonParseException e) {
            return Map.of(); // Lista stricata: totul apare ca nou, ca sa fie verificat iar.
        }
    }

    static String hash(Path file) throws IOException {
        try (InputStream in = Files.newInputStream(file)) {
            MessageDigest d = MessageDigest.getInstance("SHA-256");
            byte[] buf = new byte[65536];
            for (int n; (n = in.read(buf)) > 0; ) d.update(buf, 0, n);
            return HexFormat.of().formatHex(d.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
