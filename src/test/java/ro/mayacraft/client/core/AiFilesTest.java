package ro.mayacraft.client.core;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import org.junit.jupiter.api.Test;

class AiFilesTest {
    private static AiFiles.Change edit(String... p) {
        List<String[]> l = new java.util.ArrayList<>();
        for (int i = 0; i < p.length; i += 2) l.add(new String[] {p[i], p[i + 1]});
        return new AiFiles.Change("/a.yml", null, l);
    }

    @Test void readsTags() {
        var r = AiFiles.parse("Mă uit.\n<read path=\"/a.yml\"/>\n<list path=\"/plugins\"></list>\n```xml\n<edit path=\"/b.yml\"><old>x: 1</old><new>x: 2</new>\n<old>y</old><new></new></edit>\n```\n<write path=\"/c.txt\">\nunu\ndoi\n</write>\nGata.");
        assertEquals("Mă uit.\n\nGata.", r.say());
        assertEquals(List.of("/a.yml"), r.reads());
        assertEquals(List.of("/plugins"), r.lists());
        assertEquals(2, r.changes().size());
        assertArrayEquals(new String[] {"y", ""}, r.changes().get(0).edits().get(1));
        assertEquals("unu\ndoi\n", r.changes().get(1).whole());
        assertFalse(r.cut());
        var cut = AiFiles.parse("Scriu.\n<write path=\"/c.txt\">\nunu");
        assertTrue(cut.cut() && cut.changes().isEmpty());
        assertEquals("Scriu.", cut.say());
        assertEquals("a: 1\n", AiFiles.parse("<write path=\"/c.yml\">\n```yaml\na: 1\n```\n</write>").changes().getFirst().whole());
        // Un fisier mare nu blocheaza cautarea.
        assertEquals(400_001, AiFiles.parse("<write path=\"/c.txt\">" + "a<b\n".repeat(100_000) + "x</write>").changes().getFirst().whole().length());
    }

    @Test void pathsStayInside() {
        assertEquals("/a/b.yml", AiFiles.path(" a/b.yml/ "));
        assertEquals("/", AiFiles.path("/"));
        for (String s : new String[] {"/../a", "/a/../../b", "//a", "/a\\b", "/a/./b", "/a\u202eb", "/a\nb"}) assertNull(AiFiles.path(s), s);
        for (String s : new String[] {"/a.yml", "/plugins/X/config.YML", "/eula.txt", "/plugins/x/README"}) assertTrue(AiFiles.writable(s), s);
        for (String s : new String[] {"/a.jar", "/world/level.dat", "/a.exe", "/a.yml.jar"}) assertFalse(AiFiles.writable(s), s);
    }

    @Test void hidesSecretsAndPutsThemBack() throws Exception {
        String s = "rcon.password=abc 123\r\nport: 3306\n  password: \"p$1\\\\x\"  \nmysql_pass: 'q'\napi-key: k,\nlogin: mysql://root:parola@db/x\nhook: https://discord.com/api/webhooks/1/abc-D\n"
                + "token: ''\nuse-token: true\nmax-tokens: 5\nsecret:\n  - a\n\"token\": \"zz\",\nmotd: ***HIDDEN-9***\n";
        var m = AiFiles.mask(s);
        for (String x : new String[] {"abc 123", "p$1", "'q'", ": k", "parola", "abc-D", "zz", "HIDDEN-9"}) assertFalse(m.text().contains(x), x + " in " + m.text());
        for (String x : new String[] {"port: 3306", "token: ''", "use-token: true", "max-tokens: 5", "  - a", "mysql://***HIDDEN-", "@db/x", "\"token\": \"***HIDDEN-"}) assertTrue(m.text().contains(x), x + " in " + m.text());
        assertEquals(s, AiFiles.restore(m.text(), m));
        assertThrows(AiFiles.Refused.class, () -> AiFiles.restore("x: ***HIDDEN-99***", m));
        assertThrows(AiFiles.Refused.class, () -> AiFiles.restore("x: ***HIDDEN-0***", m));
        assertThrows(AiFiles.Refused.class, () -> AiFiles.restore("x: ***HIDDEN-99999999999***", m));
        // Randuri lungi, fara timp pierdut.
        assertTimeoutPreemptively(java.time.Duration.ofSeconds(3), () -> AiFiles.mask("token-".repeat(20_000)));
    }

    @Test void editsExactlyOnce() throws Exception {
        assertEquals("a: 1\r\nb: 3\r\nc: 4\r\n", AiFiles.apply("a: 1\r\nb: 2\r\n", edit("\nb: 2\n", "\nb: 3\nc: 4\n")));
        assertEquals("x$1", AiFiles.apply("x", edit("x", "x$1")));
        assertThrows(AiFiles.Refused.class, () -> AiFiles.apply("a\na\n", edit("a", "b")));
        assertThrows(AiFiles.Refused.class, () -> AiFiles.apply("a", edit("z", "b")));
        assertThrows(AiFiles.Refused.class, () -> AiFiles.apply("a", edit("", "b")));
        assertThrows(AiFiles.Refused.class, () -> AiFiles.apply("a", edit()));
        assertThrows(AiFiles.Refused.class, () -> AiFiles.apply(null, edit("a", "b")));
        assertEquals("nou\r\n", AiFiles.apply("vechi\r\n", new AiFiles.Change("/a", "nou\n", List.of())));
        assertEquals("nou\n", AiFiles.apply(null, new AiFiles.Change("/a", "nou\n", List.of())));
    }

    @Test void showsWhatChanged() {
        assertEquals(List.of(" 2", " 3", "-4", "+x", " 5", " 6", "~", " 9", " 10", "+11"), AiFiles.diff("1\n2\n3\n4\n5\n6\n7\n8\n9\n10", "1\n2\n3\nx\n5\n6\n7\n8\n9\n10\n11"));
        assertEquals(List.of("+a", "+b"), AiFiles.diff(null, "a\nb"));
        assertEquals(List.of("-a"), AiFiles.diff("a", ""));
        assertEquals(6000, AiFiles.diff("a\n".repeat(3000).strip(), "b\n".repeat(3000).strip()).size());
    }
}
