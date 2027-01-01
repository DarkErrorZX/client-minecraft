package ro.mayacraft.client;

import com.mojang.blaze3d.platform.NativeImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;
import ro.mayacraft.client.core.MayaFm;
import ro.mayacraft.client.core.MayaFm.Song;
import ro.mayacraft.client.core.MayaFm.State;
import ro.mayacraft.client.core.Module;
import ro.mayacraft.client.ui.MusicScreen;
import ro.mayacraft.client.ui.Ui;

/** Maya FM in joc: starea vine de pe un fir separat, iar comenzile pleaca tot de acolo, deci jocul nu asteapta niciodata. */
public final class Music {
    public static final String SITE = "https://mayafm.vercel.app";
    private static final int COVERS = 48;

    private record Command(String what, Object value) {}

    /** O coperta ceruta; id ramane null cat se descarca sau daca nu a mers. */
    private static final class Cover {
        Identifier id;
    }

    private static volatile MayaFm app = new MayaFm(MayaFm.file(System.getProperty("os.name"), System.getProperty("user.home"), System.getenv("APPDATA")), null);
    private static final LinkedBlockingQueue<Command> COMMANDS = new LinkedBlockingQueue<>(64);
    private static final Semaphore LOADING = new Semaphore(4);
    private static int made;
    private static final Map<String, Cover> PICTURES = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Cover> e) {
            if (size() <= COVERS) return false;
            if (e.getValue().id != null) Minecraft.getInstance().getTextureManager().release(e.getValue().id);
            return true;
        }
    };
    private static volatile State state;
    private static volatile long taken;
    private static volatile boolean screen;
    private static int ticks;

    private Music() {}

    public static void start() {
        Thread.ofVirtual().name("MayaCraft muzica").start(Music::loop);
    }

    /** Doar pentru teste: fisierul unei aplicatii false. */
    public static void test(Path file, String covers) {
        app = new MayaFm(file, covers);
    }

    private static boolean wanted() {
        return screen || MayaCraftClient.config().on(Module.MUSIC);
    }

    private static void loop() {
        while (true) {
            try {
                boolean here = wanted() && app.present();
                Command c = COMMANDS.poll(here ? 1000 : 2000, TimeUnit.MILLISECONDS);
                if (c != null) app.send(c.what, c.value);
                // Aplicatia isi schimba starea imediat dupa comanda, nu in acelasi moment.
                if (c != null && COMMANDS.isEmpty()) Thread.sleep(120);
                if (!COMMANDS.isEmpty()) continue;
                State s = wanted() && app.present() ? app.state() : null;
                taken = System.nanoTime();
                state = s;
            } catch (IOException e) {
                state = null;
            } catch (InterruptedException e) {
                return;
            }
        }
    }

    public static void tick(Minecraft mc) {
        screen = mc.gui.screen() instanceof MusicScreen;
        // Doua melodii deodata nu suna bine: cea a jocului tace cat canta Maya FM.
        if (++ticks % 20 == 0 && playing()) mc.getMusicManager().stopPlaying();
    }

    /** null = aplicatia nu este pornita. */
    public static State state() {
        return state;
    }

    public static boolean playing() {
        State s = state;
        return s != null && s.playing();
    }

    /** Secunda de acum, socotita si intre doua raspunsuri. */
    public static double position() {
        State s = state;
        if (s == null) return 0;
        double at = s.position() + (s.playing() ? (System.nanoTime() - taken) / 1e9 : 0);
        return s.song().seconds() > 0 ? Math.min(at, s.song().seconds()) : at;
    }

    public static void send(String what, Object value) {
        COMMANDS.removeIf(c -> c.what.equals(what) && (what.equals("volume") || what.equals("seek")));
        if (state != null) COMMANDS.offer(new Command(what, value));
    }

    /** Aplicatia instalata cu instalatorul ei, doar pe Windows. */
    private static Path installed() {
        String base = System.getenv("LOCALAPPDATA");
        if (base == null || !System.getProperty("os.name").startsWith("Windows")) return null;
        Path exe = Path.of(base, "Programs", "MayaFM", "Maya FM.exe");
        return Files.isRegularFile(exe) ? exe : null;
    }

    public static boolean canOpen() {
        return installed() != null;
    }

    public static boolean open() {
        Path exe = installed();
        if (exe == null) return false;
        try {
            new ProcessBuilder(exe.toString()).directory(exe.getParent().toFile())
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(ProcessBuilder.Redirect.DISCARD).start();
            return true;
        } catch (IOException e) {
            MayaCraftClient.LOG.warn("Maya FM nu a pornit: {}", e.getMessage());
            return false;
        }
    }

    /** Coperta piesei sau, pana vine, un disc din joc. */
    public static void cover(GuiGraphicsExtractor g, Song song, int x, int y, int size) {
        Identifier id = picture(song.cover());
        g.fill(x, y, x + size, y + size, 0xFF1B1E2A);
        if (id != null) Ui.image(g, id, x, y, size, size, MayaFm.COVER, MayaFm.COVER);
        else Ui.icon(g, "item/music_disc_cat", x + size / 8, y + size / 8, size - size / 4);
    }

    private static Identifier picture(String url) {
        if (url.isEmpty()) return null;
        Cover c = PICTURES.get(url);
        if (c == null) {
            Cover wanted = new Cover();
            PICTURES.put(url, wanted);
            Thread.ofVirtual().name("MayaCraft coperta").start(() -> load(url, wanted));
            return null;
        }
        return c.id;
    }

    private static void load(String url, Cover into) {
        try {
            LOADING.acquire();
            byte[] png;
            try {
                png = app.cover(url);
            } finally {
                LOADING.release();
            }
            Minecraft.getInstance().execute(() -> show(url, png, into));
        } catch (IOException e) {
            MayaCraftClient.LOG.debug("Coperta lipseste: {}", e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static void show(String url, byte[] png, Cover into) {
        if (PICTURES.get(url) != into) return;
        Identifier id = Identifier.fromNamespaceAndPath("mayacraft", "muzica/" + made++);
        try (NativeImage image = NativeImage.read(png)) {
            Ui.upload(id, image);
            into.id = id;
        } catch (IOException e) {
            MayaCraftClient.LOG.debug("Coperta stricata: {}", e.getMessage());
        }
    }
}
