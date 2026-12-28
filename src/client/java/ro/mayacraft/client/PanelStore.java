package ro.mayacraft.client;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import com.sun.jna.platform.win32.Crypt32Util;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Base64;

/**
 * Adresa panelului si cheia API, separat de setari. Pe Windows cheia este criptata cu contul Windows (DPAPI);
 * in rest fisierul poate fi citit doar de utilizatorul lui.
 */
public final class PanelStore {
    public record Login(String url, String key) {
        /** Cheia nu ajunge din greseala in jurnale. */
        @Override
        public String toString() {
            return "Login[" + url + "]";
        }
    }

    private record Saved(String url, String key, String sealed) {}

    private static final boolean WINDOWS = System.getProperty("os.name").startsWith("Windows");

    private PanelStore() {}

    private static Path file() {
        return MayaCraftClient.configDir().resolve("mayacraft-panel-SECRET.json");
    }

    public static Login load() {
        try {
            if (!Files.exists(file())) return null;
            Saved s = new Gson().fromJson(Files.readString(file()), Saved.class);
            if (s == null || s.url() == null) return null;
            if (s.sealed() != null) {
                return new Login(s.url(), new String(Crypt32Util.cryptUnprotectData(Base64.getDecoder().decode(s.sealed())), StandardCharsets.UTF_8));
            }
            if (s.key() == null) return null;
            Login l = new Login(s.url(), s.key());
            if (WINDOWS) save(l); // fisier din versiunile vechi: il criptam
            return l;
        } catch (IOException | JsonParseException | IllegalArgumentException | LinkageError | com.sun.jna.platform.win32.Win32Exception e) {
            MayaCraftClient.LOG.warn("Nu am putut citi datele panelului");
            return null;
        }
    }

    private static Saved seal(Login l) {
        if (WINDOWS) {
            try {
                return new Saved(l.url(), null, Base64.getEncoder().encodeToString(Crypt32Util.cryptProtectData(l.key().getBytes(StandardCharsets.UTF_8))));
            } catch (LinkageError | RuntimeException e) {
                MayaCraftClient.LOG.warn("Cheia nu a putut fi criptata cu Windows");
            }
        }
        return new Saved(l.url(), l.key(), null);
    }

    public static void save(Login login) throws IOException {
        Path f = file();
        Path tmp = f.resolveSibling(f.getFileName() + ".tmp");
        Files.deleteIfExists(tmp);
        if (f.getFileSystem().supportedFileAttributeViews().contains("posix")) {
            Files.createFile(tmp, PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")));
        }
        Files.writeString(tmp, new Gson().toJson(seal(login)));
        Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING);
    }

    public static void clear() throws IOException {
        Files.deleteIfExists(file());
    }
}
