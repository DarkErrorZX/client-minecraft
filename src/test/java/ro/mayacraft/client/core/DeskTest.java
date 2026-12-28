package ro.mayacraft.client.core;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import org.junit.jupiter.api.Test;
import ro.mayacraft.mock.MockPanel;

class DeskTest {
    @Test void editsText() {
        TextBuffer t = new TextBuffer("a: 1\r\n  b: 2\r\n");
        assertEquals("a: 1\r\n  b: 2\r\n", t.text());
        t.moveTo(1, 99, false);
        t.newLine();
        t.insert("c");
        t.insert(":");
        assertEquals("a: 1\r\n  b: 2\r\n  c:\r\n", t.text());
        t.undo();
        assertEquals("a: 1\r\n  b: 2\r\n  \r\n", t.text());
        t.redo();
        assertEquals("a: 1\r\n  b: 2\r\n  c:\r\n", t.text());
        t.moveTo(0, 1, false);
        t.moveTo(2, 2, true);
        assertEquals(": 1\n  b: 2\n  ", t.copy());
        t.insert("X\nY");
        assertEquals("aX\r\nYc:\r\n", t.text());
        t.undo();
        t.selectAll();
        t.erase(false);
        assertEquals("", t.text());
        t.erase(false);
        t.erase(true);
        t.insert("\ud83d\ude00z");
        t.moveTo(0, 0, false);
        t.right(false);
        assertEquals(2, t.col());
        t.erase(false);
        assertEquals("z", t.text());
        t.left(false);
        t.right(false);
        t.right(false);
        assertEquals(1, t.col());
    }

    @Test void playsClip() throws Exception {
        byte[] b;
        try (var in = java.nio.file.Files.newInputStream(java.nio.file.Path.of("src/main/resources/assets/mayacraft/clip/meniu.mjpg"))) {
            b = in.readAllBytes();
        }
        var f = Mjpeg.frames(b);
        assertTrue(f.size() > 150, "cadre: " + f.size());
        for (int[] a : f) assertTrue((b[a[0]] & 255) == 0xFF && (b[a[0] + 1] & 255) == 0xD8);
        assertEquals(b.length, f.getLast()[0] + f.getLast()[1]);
        assertEquals(99, Mjpeg.at(0, 9, 100));
        assertEquals(0, Mjpeg.at(9, 9, 100));
        assertEquals(99, Mjpeg.at(18, 9, 100));
    }

    @Test void findsText() {
        TextBuffer t = new TextBuffer("Unu\ndoi unu\ntrei");
        assertTrue(t.find("UNU"));
        assertEquals(0, t.row());
        assertTrue(t.find("unu"));
        assertArrayEquals(new int[] {1, 4, 1, 7}, t.selection());
        assertTrue(t.find("unu"));
        assertEquals(0, t.row());
        assertFalse(t.find("patru"));
        assertFalse(t.find(""));
    }

    @Test void colorsKeepEveryCharacter() {
        for (String l : new String[] {"motd=\u00a7aSalut # nu", "# comentariu", "  - cheie: 'a: b' # c", "\"k\": [1, true, \"x\"],", "http://x.y/z", "", "\"neinchis", "\t x"}) {
            for (String f : new String[] {"a.yml", "a.properties", "a.json", "fara"}) {
                StringBuilder b = new StringBuilder();
                Syntax.color(f, l).forEach(r -> b.append(r.text()));
                assertEquals(l, b.toString());
            }
        }
        assertEquals("  b", Syntax.color("a.yml", "  b: 2").getFirst().text());
        assertNotEquals(Syntax.color("a.json", "\"k\": \"v\"").getFirst().rgb(), Syntax.color("a.json", "\"k\": \"v\"").getLast().rgb());
        assertTimeout(java.time.Duration.ofSeconds(2), () -> Syntax.color("a.yml", "\"\\".repeat(2000)));
    }

    @Test void readsPlayersFromConsole() {
        PlayerLog p = new PlayerLog();
        // Randuri copiate de pe servere reale (26.4.1, Paper, 1.8).
        assertTrue(p.line("[03:17:20] [Server thread/INFO]: System chat: Player644 joined the game"));
        assertTrue(p.line("\u001b[33m[12:00:01 INFO]: Alex joined the game\u001b[m"));
        assertEquals(List.of("Alex", "Player644"), List.copyOf(p.names()));
        assertFalse(p.line("[12:00:01 INFO]: <Alex> Fals joined the game"));
        assertFalse(p.line("[12:00:01 INFO]: [Not Secure] <Alex> Fals joined the game"));
        assertTrue(p.line("[12:00:01 INFO]: Alex left the game"));
        assertTrue(p.line("[03:17:21] [Server thread/INFO]: System chat: There are 2 of a max of 20 players online: A_b, .Bedrock"));
        assertEquals(List.of(".Bedrock", "A_b"), List.copyOf(p.names()));
        assertEquals(20, p.max());
        p.line("[12:00:01 INFO]: There are 1/50 players online:");
        p.line("[12:00:01 INFO]: Vechi");
        assertEquals(List.of("Vechi"), List.copyOf(p.names()));

        assertEquals(List.of("data get entity Vechi Health", "data get entity Vechi Nimic", "data get entity Vechi Pos"), p.ask("Vechi", "Health", "Nimic", "Pos"));
        p.line("[03:17:21] [Server thread/INFO]: System chat: Vechi has the following entity data: 20.0f");
        p.line("[03:17:21] [Server thread/INFO]: System chat: Found no elements matching Nimic");
        p.line("[03:17:21] [Server thread/INFO]: System chat: Vechi has the following entity data: [1.5d, 2.0d, 3.0d]");
        assertEquals(java.util.Map.of("Health", "20.0f", "Pos", "[1.5d, 2.0d, 3.0d]"), p.data("Vechi"));
        assertTrue(p.ask("x; op eu", "Health").isEmpty());
        assertFalse(PlayerLog.valid("a b"));
        assertFalse(PlayerLog.valid("@a"));
    }

    @Test void managesFiles() throws Exception {
        try (MockPanel mock = new MockPanel()) {
            PanelClient c = new PanelClient(mock.url(), "k");
            assertEquals(List.of("plugins", "world", "ops.json", "server.jar", "server.properties"), c.list("srv0", "/").stream().map(PanelClient.Item::name).toList());
            assertThrows(java.io.IOException.class, () -> c.read("srv0", "/server.jar"));
            c.write("srv0", "/plugins/a b&c+ș.txt", "ăîș\r\n\"x\"");
            assertEquals("ăîș\r\n\"x\"", c.read("srv0", "/plugins/a b&c+ș.txt"));
            c.rename("srv0", "/plugins", "a b&c+ș.txt", "d.txt");
            assertEquals("ăîș\r\n\"x\"", mock.files.get("/plugins/d.txt"));
            c.createFolder("srv0", "/plugins", "nou");
            assertTrue(c.list("srv0", "/plugins").stream().anyMatch(i -> i.folder() && i.name().equals("nou")));
            c.delete("srv0", "/plugins", "d.txt");
            assertFalse(mock.files.containsKey("/plugins/d.txt"));
            assertThrows(java.io.IOException.class, () -> c.list("../x", "/"));
        }
    }
}
