package ro.mayacraft.client.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.google.gson.annotations.SerializedName;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Map;

/** Setarile clientului. Pozitiile sunt fractii (0..1) din spatiul liber, deci raman corecte la orice rezolutie. */
public final class ClientConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    public static final class ModuleState {
        public boolean enabled;
        public float x;
        public float y;
        public float scale = 1f;
    }

    private static final class Data {
        String serverName = "MayaCraft";
        String serverAddress = "";
        int deskScale;
        @SerializedName(value = "language", alternate = "deskLanguage")
        String language;
        boolean friendServers;
        Map<String, ModuleState> modules = new LinkedHashMap<>();
        Map<String, String> boostBackup = new LinkedHashMap<>();
        Map<String, HostList.Entry> hostServers = new LinkedHashMap<>();
        Map<String, Boolean> hostShow = new LinkedHashMap<>();
    }

    private final Path file;
    private final Map<Module, ModuleState> modules = new EnumMap<>(Module.class);
    public String serverName = "MayaCraft";
    public String serverAddress = "";
    /** Pixeli pe punct in Birou; 0 = se alege singur. */
    public int deskScale;
    /** Limba clientului, din Lang.CODES. */
    public String language = "ro";
    /** Prietenii vad serverul pe care joc, iar eu pe al lor. Oprit pana cand jucatorul il porneste. */
    public boolean friendServers;

    /** Setarile grafice dinainte de FPS Boost; gol cand este oprit. */
    public final Map<String, String> boostBackup = new LinkedHashMap<>();

    /** Serverele din host puse de noi in lista Multiplayer, dupa ID. */
    public final Map<String, HostList.Entry> hostServers = new LinkedHashMap<>();

    /** Apare sau nu la Multiplayer: alegerea jucatorului sau raspunsul la ping. Lipsa = decide tipul serverului. */
    public final Map<String, Boolean> hostShow = new LinkedHashMap<>();

    private ClientConfig(Path file) {
        this.file = file;
    }

    public static ClientConfig load(Path file) {
        ClientConfig config = new ClientConfig(file);
        Data data = null;
        if (Files.exists(file)) {
            try {
                data = GSON.fromJson(Files.readString(file), Data.class);
            } catch (IOException | JsonParseException e) {
                // Pastram fisierul stricat ca sa nu pierdem setarile utilizatorului la urmatoarea salvare.
                try {
                    Files.copy(file, file.resolveSibling(file.getFileName() + ".stricat"), StandardCopyOption.REPLACE_EXISTING);
                } catch (IOException ignored) {
                    // Pornim oricum cu setarile implicite.
                }
            }
        }
        if (data == null) data = new Data();
        if (data.serverName != null) config.serverName = data.serverName;
        if (data.serverAddress != null) config.serverAddress = data.serverAddress;
        if (data.language != null && Lang.CODES.contains(data.language)) config.language = data.language;
        config.friendServers = data.friendServers;
        config.deskScale = Math.clamp(data.deskScale, 0, 16);
        if (data.boostBackup != null) config.boostBackup.putAll(data.boostBackup);
        if (data.hostServers != null) config.hostServers.putAll(data.hostServers);
        if (data.hostShow != null) config.hostShow.putAll(data.hostShow);
        config.hostServers.values().removeIf(e -> e == null || e.ip() == null || e.name() == null);
        config.hostShow.values().removeIf(java.util.Objects::isNull);
        for (Module m : Module.values()) {
            ModuleState s = data.modules == null ? null : data.modules.get(m.id);
            if (s == null) {
                s = defaults(m);
            }
            s.x = clean(s.x, 0f, 1f, m.defaultX);
            s.y = clean(s.y, 0f, 1f, m.defaultY);
            s.scale = clean(s.scale, 0.5f, 2.5f, 1f);
            config.modules.put(m, s);
        }
        return config;
    }

    private static ModuleState defaults(Module m) {
        ModuleState s = new ModuleState();
        s.enabled = m.defaultEnabled;
        s.x = m.defaultX;
        s.y = m.defaultY;
        return s;
    }

    private static float clean(float v, float min, float max, float fallback) {
        return Float.isFinite(v) ? Math.clamp(v, min, max) : fallback;
    }

    public ModuleState get(Module m) {
        return modules.get(m);
    }

    public boolean on(Module m) {
        return modules.get(m).enabled;
    }

    public void resetLayout() {
        for (Module m : Module.values()) {
            ModuleState s = modules.get(m);
            s.x = m.defaultX;
            s.y = m.defaultY;
            s.scale = 1f;
        }
    }

    public void save() throws IOException {
        Data data = new Data();
        data.serverName = serverName;
        data.serverAddress = serverAddress;
        data.deskScale = deskScale;
        data.language = language;
        data.friendServers = friendServers;
        data.boostBackup = boostBackup;
        data.hostServers = hostServers;
        data.hostShow = hostShow;
        modules.forEach((m, s) -> data.modules.put(m.id, s));
        Files.createDirectories(file.toAbsolutePath().getParent());
        Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
        Files.writeString(tmp, GSON.toJson(data));
        Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
    }
}
