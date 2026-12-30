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
 * Adresa si cheia panelului sau ale site-ului MayaBill, separat de setari. Pe Windows cheia este criptata cu contul Windows (DPAPI);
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

    public static final String PANEL = "mayacraft-panel-SECRET.json";
    public static final String BILLING = "mayacraft-mayabill-SECRET.json";
    private static final boolean WINDOWS = System.getProperty("os.name").startsWith("Windows");

    private PanelStore() {}

    private static Path file(String name) {
        return MayaCraftClient.configDir().resolve(name);
    }

    public static Login load(String name) {
        try {
            if (!Files.exists(file(name))) return null;
            Saved s = new Gson().fromJson(Files.readString(file(name)), Saved.class);
            if (s == null || s.url() == null) return null;
            if (s.sealed() != null) {
                return new Login(s.url(), new String(Crypt32Util.cryptUnprotectData(Base64.getDecoder().decode(s.sealed())), StandardCharsets.UTF_8));
            }
            if (s.key() == null) return null;
            Login l = new Login(s.url(), s.key());
            if (WINDOWS) {
                try {
                    save(name, l); // fisier din versiunile vechi: il criptam
                } catch (IOException e) {
                    MayaCraftClient.LOG.warn("Cheia veche nu a putut fi criptata; fisierul necriptat se sterge");
                    clear(name);
                }
            }
            return l;
        } catch (IOException | JsonParseException | IllegalArgumentException | LinkageError | com.sun.jna.platform.win32.Win32Exception e) {
            MayaCraftClient.LOG.warn("Nu am putut citi datele salvate");
            return null;
        }
    }

    /** Pe Windows, fara criptare nu se salveaza nimic: cheia ramane doar cat e jocul pornit. */
    private static Saved seal(Login l) throws IOException {
        if (WINDOWS) {
            try {
                return new Saved(l.url(), null, Base64.getEncoder().encodeToString(Crypt32Util.cryptProtectData(l.key().getBytes(StandardCharsets.UTF_8))));
            } catch (LinkageError | RuntimeException e) {
                throw new IOException("Cheia nu a putut fi criptata cu Windows");
            }
        }
        return new Saved(l.url(), l.key(), null);
    }

    public static void save(String name, Login login) throws IOException {
        String text = new Gson().toJson(seal(login));
        Path f = file(name);
        Path tmp = f.resolveSibling(f.getFileName() + ".tmp");
        Files.deleteIfExists(tmp);
        if (f.getFileSystem().supportedFileAttributeViews().contains("posix")) {
            Files.createFile(tmp, PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")));
        }
        try {
            Files.writeString(tmp, text);
            Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    public static void clear(String name) throws IOException {
        Files.deleteIfExists(file(name));
    }
}
