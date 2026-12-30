package ro.mayacraft.client.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import ro.mayacraft.mock.MockPanel;
import ro.mayacraft.mock.MockStore;

class InstallerTest {
    private static final Installer.Progress QUIET = (text, part) -> { };
    private MockPanel panel;
    private MockStore web;
    private Store store;
    private Installer installer;

    @BeforeEach
    void start() throws Exception {
        panel = new MockPanel();
        web = new MockStore();
        Store.mirror = web.url();
        store = new Store();
        installer = new Installer(new PanelClient(panel.url(), "ptlc_test"), "srv0", store);
    }

    @AfterEach
    void stop() throws Exception {
        Store.mirror = null;
        web.close();
        panel.close();
        assertTrue(web.requests.stream().noneMatch(r -> r.contains("ptlc_")), "cheia panelului a plecat spre alt site");
        assertFalse(panel.requests.contains("CHEIE TRIMISA LA WINGS"));
    }

    private Store.Version latest(String project, Software s) throws Exception {
        return Store.best(store.versions(project, s.loaders, "26.4.1"));
    }

    @Test
    void installsWithNeedsAndReplacesOldFile() throws Exception {
        panel.files.put("/plugins/Permisiuni-1.0.jar", "PK vechi");
        Installer.Info on = installer.inspect();
        assertEquals(new Installer.Info(Software.PAPER, "26.4.1", "server.jar"), on);
        assertEquals(2, installer.install(latest("perms", Software.PAPER), on, "", QUIET));
        assertEquals("PK nou", panel.files.get("/plugins/Permisiuni-2.0.jar"));
        assertEquals("PK librarie", panel.files.get("/plugins/Librarie-3.1.jar"));
        assertFalse(panel.files.containsKey("/plugins/Permisiuni-1.0.jar"));
        // A doua oara libraria exista deja.
        assertEquals(1, installer.install(latest("perms", Software.PAPER), on, "", QUIET));
        var list = installer.installed(Software.PAPER);
        assertEquals(List.of("Librarie", "Permisiuni"), list.stream().map(Installer.Content::title).toList());
        installer.toggle(Software.PAPER, list.get(1));
        var off = installer.installed(Software.PAPER).get(1);
        assertFalse(off.enabled());
        assertEquals("Permisiuni", off.title());
        installer.toggle(Software.PAPER, off);
        installer.remove(Software.PAPER, list.get(1));
        assertEquals(1, installer.installed(Software.PAPER).size());
    }

    @Test
    void identifiesByHashAndFindsUpdate() throws Exception {
        panel.files.put("/plugins/drepturi.jar", "PK vechi");
        panel.files.put("/plugins/propriu.jar", "PK al meu");
        var all = installer.installed(Software.PAPER);
        assertEquals("perms", installer.identify(Software.PAPER, all.get(0)));
        assertEquals("", installer.identify(Software.PAPER, all.get(1)));
        var known = installer.installed(Software.PAPER).get(0);
        assertEquals("1.0", known.number());
        Map<String, Store.Version> up = store.updates(List.of(known.sha1()), Software.PAPER.loaders, "26.4.1");
        installer.install(up.get(known.sha1()), installer.inspect(), known.file(), QUIET);
        assertFalse(panel.files.containsKey("/plugins/drepturi.jar"));
        assertTrue(panel.files.containsKey("/plugins/Permisiuni-2.0.jar"));
        assertTrue(panel.files.containsKey("/plugins/propriu.jar"));
    }

    @Test
    void badDownloadChangesNothing() throws Exception {
        Store.Version v = latest("perms", Software.PAPER);
        Installer.Info on = installer.inspect();
        web.blobs.put("cdn.modrinth.com/Permisiuni-2.0.jar", "PK rau".getBytes(StandardCharsets.UTF_8));
        web.blobs.put("fill-data.papermc.io/paper.jar", "PK trunchiat....".getBytes(StandardCharsets.UTF_8));
        Map<String, String> before = Map.copyOf(panel.files);
        assertThrows(PanelClient.PanelException.class, () -> installer.install(v, on, "", QUIET));
        web.blobs.remove("cdn.modrinth.com/lithium-fabric-0.27.jar");
        assertThrows(PanelClient.PanelException.class, () -> installer.modpack(latest("pack", Software.FABRIC), on, QUIET));
        assertEquals(before, panel.files);
        assertEquals("running", panel.states.get("srv0"));
    }

    @Test
    void changesVersionAndKeepsOldJar() throws Exception {
        panel.variable = "1.21.4";
        assertEquals("1.21.4", installer.inspect().game());
        assertEquals("", installer.change(Software.PAPER, "26.4.1", installer.inspect(), QUIET));
        assertEquals("PK paper 26.4.1", panel.files.get("/server.jar"));
        assertEquals("PK\0", panel.files.get("/server.jar.vechi"));
        assertEquals("26.4.1", panel.variable);
        assertEquals("yolks:java_25", panel.image);
        assertEquals("starting", panel.states.get("srv0"));
        // Un jar pus apoi din panel nu mai este cel stiut de noi.
        installer.change(Software.VANILLA, "26.4.1", installer.inspect(), QUIET);
        assertEquals(Software.VANILLA, installer.inspect().software());
        panel.files.put("/server.jar", "PK altul, mai lung");
        assertEquals(Software.PAPER, installer.inspect().software());
    }

    @Test
    void installsModpackAndKeepsOldMods() throws Exception {
        panel.files.put("/mods/", "");
        panel.files.put("/mods/vechi.jar", "PK");
        String mine = panel.files.get("/server.properties");
        assertEquals("", installer.modpack(latest("pack", Software.FABRIC), installer.inspect(), QUIET));
        assertEquals("PK lithium", panel.files.get("/mods/lithium-fabric-0.27.jar"));
        assertEquals("setare=1", panel.files.get("/config/lithium.properties"));
        assertEquals("PK fabric", panel.files.get("/server.jar"));
        assertEquals(mine, panel.files.get("/server.properties"));
        assertFalse(panel.files.containsKey("/mods/vechi.jar"));
        assertTrue(panel.files.keySet().stream().anyMatch(k -> k.matches("/mods-vechi-[0-9-]+/vechi\\.jar")));
        assertTrue(panel.files.keySet().stream().noneMatch(k -> k.contains("mayacraft-nou") || k.endsWith(".zip")), panel.files.keySet().toString());
        assertEquals(new Installer.Info(Software.FABRIC, "26.4.1", "server.jar"), installer.inspect());
    }

    @Test
    void knowsWhichModsArePublished(@org.junit.jupiter.api.io.TempDir java.nio.file.Path dir) throws Exception {
        var mods = java.nio.file.Files.createDirectory(dir.resolve("mods"));
        var e = web.blobs.entrySet().stream().filter(x -> x.getKey().contains("Permisiuni")).findFirst().orElseThrow();
        java.nio.file.Files.write(mods.resolve("bun.jar"), e.getValue());
        java.nio.file.Files.writeString(mods.resolve("strain.jar"), "altceva");
        assertEquals(Map.of("bun.jar", true, "strain.jar", false), new ModGuard(mods, dir.resolve("m.json")).published(new Store()));
    }

    @Test
    void refusesPackThatEscapes() throws Exception {
        Installer.Info on = installer.inspect();
        Map<String, String> before = Map.copyOf(panel.files);
        for (String[] bad : new String[][] {{"../../rau.jar", "config/a"}, {"/etc/rau.jar", "config/a"}, {"mods\\\\rau.jar", "config/a"}, {"mods/a.jar", "config/../../rau"}}) {
            web.blobs.put("cdn.modrinth.com/pachet.mrpack", web.pack(bad[0], bad[1]));
            assertThrows(PanelClient.PanelException.class, () -> installer.modpack(latest("pack", Software.FABRIC), on, QUIET), bad[0]);
        }
        assertEquals(before, panel.files);
        assertFalse(Installer.safePath("server.jar"));
        assertTrue(Installer.safePath("config/a.jar"));
        assertFalse(Store.packUrl("https://rau.example/a.jar"));
        assertFalse(Store.packUrl("https://cdn.modrinth.com@rau.example/a.jar"));
        assertFalse(Store.safeName("../a.jar"));
        for (String p : new String[] {"libraries/a/b.jar", "Versions/x.jar", ".fabric/server/s.jar", "world/level.dat", "world_nether/DIM-1/r.mca"}) assertTrue(Installer.core(p), p);
        for (String p : new String[] {"mods/a.jar", "config/libraries/a.json", "world/datapacks/a.zip", "worldedit.txt"}) assertFalse(Installer.core(p), p);
        var from = java.net.URI.create("https://1.1.1.1/a");
        assertTrue(Store.redirect(from, java.net.URI.create("https://8.8.8.8/b"), false));
        assertTrue(Store.redirect(from, java.net.URI.create("https://1.1.1.1/b"), true));
        assertFalse(Store.redirect(from, java.net.URI.create("https://8.8.8.8/b"), true));
        for (String bad : new String[] {"http://8.8.8.8/b", "https://127.0.0.1/b", "https://192.168.1.1/b", "https://[::1]/b", "file:///etc/passwd", "https://localhost/b"})
            assertFalse(Store.redirect(from, java.net.URI.create(bad), false), bad);
    }

    @Test
    void picksJavaAndNames() {
        List<String> images = List.of("yolks:java_8", "yolks:java_17", "yolks:java_21", "yolks:java_25");
        assertEquals("yolks:java_25", Installer.image(images, 25));
        assertEquals("yolks:java_17", Installer.image(images, 16));
        assertEquals("yolks:java_8", Installer.image(images, 8));
        assertEquals("", Installer.image(List.of("nodejs_20"), 21));
        assertEquals("fabric-api", Installer.stem("fabric-api-0.170.1+26.4.1.jar"));
        assertEquals("luckperms", Installer.stem("LuckPerms-Bukkit-5.5.95.jar"));
        assertEquals("sodium", Installer.stem("sodium-fabric-0.9.4+mc26.4.jar.disabled"));
        assertEquals("vault", Installer.stem("Vault.jar"));
    }
}
