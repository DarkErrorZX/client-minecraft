package ro.mayacraft.client.core;

import static org.junit.jupiter.api.Assertions.*;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CoreTest {
    @TempDir Path dir;

    @Test void cpsCountsOnlyLastSecond() {
        ClickCounter c = new ClickCounter();
        c.click(0); c.click(500); c.click(900);
        assertEquals(3, c.count(999));
        assertEquals(2, c.count(1000));
        assertEquals(0, c.count(5000));
    }

    @Test void animReachesTarget() {
        Anim a = new Anim(0, 12);
        a.to(1);
        a.get(0);
        float mid = a.get(50_000_000L);
        assertTrue(mid > 0 && mid < 1);
        for (long t = 1; t < 40; t++) a.get(50_000_000L + t * 50_000_000L);
        assertEquals(1f, a.get(3_000_000_000L));
    }

    @Test void configRoundTripsAndClamps() throws Exception {
        Path f = dir.resolve("sub/c.json");
        ClientConfig c = ClientConfig.load(f);
        assertTrue(c.on(Module.FPS));
        c.get(Module.FPS).enabled = false;
        c.get(Module.CPS).x = 9f;
        c.serverAddress = "play.example.ro";
        c.save();
        ClientConfig d = ClientConfig.load(f);
        assertFalse(d.on(Module.FPS));
        assertEquals(1f, d.get(Module.CPS).x);
        assertEquals("play.example.ro", d.serverAddress);
    }

    @Test void brokenConfigIsBackedUp() throws Exception {
        Path f = dir.resolve("c.json");
        Files.writeString(f, "{nu e json");
        assertTrue(ClientConfig.load(f).on(Module.FPS));
        assertTrue(Files.exists(dir.resolve("c.json.stricat")));
    }

    @Test void layoutStaysOnScreenAndSnaps() {
        for (float x : new float[] {0, .3f, 1}) {
            int p = HudLayout.toPixels(x, 400, 60);
            assertTrue(p >= 0 && p + 60 <= 400);
        }
        assertEquals(0f, HudLayout.toFraction(6, 400, 60));
        assertEquals(1f, HudLayout.toFraction(999, 400, 60));
        assertEquals(0.5f, HudLayout.toFraction(172, 400, 60));
        assertEquals(0f, HudLayout.toFraction(5, 40, 60));
    }

    @Test void modGuardFlagsNewAndChanged() throws Exception {
        Path mods = Files.createDirectories(dir.resolve("mods"));
        ModGuard g = new ModGuard(mods, dir.resolve("cfg/mods.json"));
        Files.writeString(mods.resolve("a.jar"), "a");
        assertEquals(ModGuard.Status.KNOWN, g.scan().getFirst().status());
        Files.writeString(mods.resolve("a.jar"), "schimbat");
        Files.writeString(mods.resolve("b.jar"), "b");
        var list = g.scan();
        assertEquals(ModGuard.Status.CHANGED, list.get(0).status());
        assertEquals(ModGuard.Status.NEW, list.get(1).status());
        g.approve(list);
        assertTrue(g.scan().stream().allMatch(e -> e.status() == ModGuard.Status.KNOWN));
    }

    @Test void seasonFollowsMonth() {
        assertEquals(Season.IARNA, Season.of(java.time.LocalDate.of(2026, 12, 28)));
        assertEquals(Season.IARNA, Season.of(java.time.LocalDate.of(2026, 2, 28)));
        assertEquals(Season.PRIMAVARA, Season.of(java.time.LocalDate.of(2026, 3, 1)));
        assertEquals(Season.VARA, Season.of(java.time.LocalDate.of(2026, 8, 31)));
        assertEquals(Season.TOAMNA, Season.of(java.time.LocalDate.of(2026, 9, 1)));
    }

    @Test void panelRequiresHttps() {
        assertThrows(PanelClient.PanelException.class, () -> new PanelClient("http://panel.example.ro", "k"));
        assertThrows(PanelClient.PanelException.class, () -> new PanelClient("https://a@b.ro", "k"));
        assertThrows(PanelClient.PanelException.class, () -> new PanelClient("panel.example.ro", " "));
        assertDoesNotThrow(() -> new PanelClient("panel.example.ro/", "ptlc_x"));
    }

    @Test void panelListsStatsAndPower() throws Exception {
        List<String> seen = new CopyOnWriteArrayList<>();
        HttpServer s = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        s.createContext("/", x -> {
            String path = x.getRequestURI().toString();
            String body = new String(x.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            seen.add(x.getRequestMethod() + " " + path + " " + body);
            int code = 200;
            String out;
            if (!"Bearer ptlc_ok".equals(x.getRequestHeaders().getFirst("Authorization"))) { code = 401; out = "{}"; }
            else if (path.startsWith("/api/client?page=")) {
                String n = path.substring(path.length() - 1);
                out = "{\"data\":[{\"attributes\":{\"identifier\":\"abc" + n + "\",\"name\":\"Survival\",\"description\":null,"
                    + "\"relationships\":{\"allocations\":{\"data\":[{\"attributes\":{\"ip\":\"1.2.3.4\",\"ip_alias\":null,\"port\":25565,\"is_default\":true}}]}}}}],"
                    + "\"meta\":{\"pagination\":{\"total_pages\":2}}}";
            } else if (path.endsWith("/resources")) {
                out = "{\"attributes\":{\"current_state\":\"running\",\"resources\":{\"cpu_absolute\":12.5,\"memory_bytes\":1024,\"uptime\":5000}}}";
            } else { code = 204; out = ""; }
            byte[] b = out.getBytes(StandardCharsets.UTF_8);
            x.sendResponseHeaders(code, code == 204 ? -1 : b.length);
            x.getResponseBody().write(b);
            x.close();
        });
        s.start();
        try {
            String url = "http://127.0.0.1:" + s.getAddress().getPort();
            PanelClient p = new PanelClient(url, "ptlc_ok");
            List<PanelClient.Server> list = p.servers();
            assertEquals(2, list.size());
            assertEquals("1.2.3.4:25565", list.getFirst().address());
            assertEquals("running", p.stats("abc1").state());
            p.power("abc1", PanelClient.Power.RESTART);
            assertEquals("POST /api/client/servers/abc1/power {\"signal\":\"restart\"}", seen.getLast());
            assertThrows(PanelClient.PanelException.class, () -> p.stats("../x"));
            var e = assertThrows(PanelClient.PanelException.class, () -> new PanelClient(url, "bad").servers());
            assertTrue(e.getMessage().contains("Cheia API"));
        } finally {
            s.stop(0);
        }
    }
}
