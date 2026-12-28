package ro.mayacraft.client;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermissions;

/** Adresa panelului si cheia API, separat de setari, ca fisierul de setari sa poata fi dat mai departe. */
public final class PanelStore {
    public record Login(String url, String key) {}

    private PanelStore() {}

    private static Path file() {
        return MayaCraftClient.configDir().resolve("mayacraft-panel-SECRET.json");
    }

    public static Login load() {
        try {
            if (!Files.exists(file())) return null;
            Login l = new Gson().fromJson(Files.readString(file()), Login.class);
            return l == null || l.url() == null || l.key() == null ? null : l;
        } catch (IOException | JsonParseException e) {
            MayaCraftClient.LOG.warn("Nu am putut citi datele panelului");
            return null;
        }
    }

    public static void save(Login login) throws IOException {
        Path f = file();
        Path tmp = f.resolveSibling(f.getFileName() + ".tmp");
        Files.deleteIfExists(tmp);
        if (f.getFileSystem().supportedFileAttributeViews().contains("posix")) {
            Files.createFile(tmp, PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")));
        }
        Files.writeString(tmp, new Gson().toJson(login));
        Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING);
    }

    public static void clear() throws IOException {
        Files.deleteIfExists(file());
    }
}
