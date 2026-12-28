package ro.mayacraft.client.core;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonObject;
import java.net.StandardProtocolFamily;
import java.net.UnixDomainSocketAddress;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.ServerSocketChannel;
import java.nio.channels.SocketChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ro.mayacraft.mock.MockPanel;

class HostTest {
    private static ServerKind kind(String image, String run, String... features) {
        return ServerKind.of(List.of(features), image, run);
    }

    @Test void tellsMinecraftFromBots() {
        assertEquals(ServerKind.MINECRAFT, kind("yolks:java_21", "java -jar x.jar", "eula"));
        assertEquals(ServerKind.MINECRAFT, kind("yolks:java_21", "java -Xms128M -Dterminal.jline=false -jar paper-1.21.jar"));
        assertEquals(ServerKind.MINECRAFT, kind("yolks:java_17", "java @unix_args.txt nogui"));
        assertEquals(ServerKind.UNKNOWN, kind("yolks:java_21", "java -jar bot.jar"));
        assertEquals(ServerKind.UNKNOWN, kind("", ""));
        assertEquals(ServerKind.OTHER, kind("yolks:nodejs_20", "npm start"));
        assertEquals(ServerKind.OTHER, kind("yolks:python_3.12", "python minecraft_bot.py"));
        assertEquals(ServerKind.OTHER, kind("yolks:javascript", "node index.js"));
        assertEquals(ServerKind.OTHER, kind("yolks:debian", "./bedrock_server", "eula"));
    }

    private static HostList.Entry e(String name, String ip) {
        return new HostList.Entry(name, ip);
    }

    @Test void syncKeepsPlayerEntries() {
        var mine = e("Prieteni", "9.9.9.9:1");
        Map<String, HostList.Entry> wanted = new LinkedHashMap<>();
        wanted.put("a", e("Survival", "1.1.1.1:1"));
        wanted.put("b", e("Lobby", "1.1.1.1:2"));
        wanted.put("c", e("Deja pus de mana", "9.9.9.9:1"));
        var p = HostList.plan(List.of(mine), Map.of(), wanted);
        assertEquals(List.of(new HostList.Op(null, wanted.get("a")), new HostList.Op(null, wanted.get("b"))), p.ops());
        assertEquals(java.util.Set.of("a", "b"), p.managed().keySet());

        // Nimic nou: nicio schimbare.
        var list = List.of(wanted.get("a"), wanted.get("b"), mine);
        assertTrue(HostList.plan(list, p.managed(), wanted).ops().isEmpty());

        // Port schimbat in panel, nume schimbat de jucator.
        wanted.put("a", e("Survival nou", "1.1.1.1:7"));
        var renamed = List.of(e("Al meu", "1.1.1.1:1"), wanted.get("b"), mine);
        assertEquals(List.of(new HostList.Op(renamed.getFirst(), e("Al meu", "1.1.1.1:7"))), HostList.plan(renamed, p.managed(), wanted).ops());

        // Sters de jucator din lista: nu il punem la loc.
        var deleted = HostList.plan(List.of(wanted.get("b"), mine), p.managed(), wanted);
        assertEquals(java.util.Set.of("a"), deleted.hidden());
        assertTrue(deleted.ops().isEmpty());

        // Cont deconectat: pleaca doar ce am pus noi.
        var out = HostList.plan(list, p.managed(), Map.of());
        assertEquals(List.of(e("Survival", "1.1.1.1:1"), e("Lobby", "1.1.1.1:2")), out.ops().stream().map(HostList.Op::old).toList());
        assertTrue(out.managed().isEmpty());
    }

    @Test void readsPanelAndPings() throws Exception {
        try (MockPanel mock = new MockPanel()) {
            var list = new PanelClient(mock.url(), "k").servers();
            assertEquals(List.of(ServerKind.OTHER, ServerKind.MINECRAFT, ServerKind.UNKNOWN, ServerKind.OTHER, ServerKind.MINECRAFT),
                    list.stream().map(PanelClient.Server::kind).toList());
            assertEquals(8192, list.getFirst().memoryMb());
            assertTrue(McPing.isMinecraft(mock.minecraftAddress(), 2000));
            assertFalse(McPing.isMinecraft(mock.url().substring(7), 700), "un site nu este Minecraft");
            assertFalse(McPing.isMinecraft("127.0.0.1:1", 700));
        }
    }

    @Test void consoleTalks() throws Exception {
        try (MockPanel mock = new MockPanel()) {
            List<String> lines = new CopyOnWriteArrayList<>();
            var linked = new CompletableFuture<String>();
            var stats = new CompletableFuture<PanelClient.Stats>();
            var answered = new CompletableFuture<Void>();
            try (PanelSocket s = new PanelSocket(new PanelClient(mock.url(), "k"), "srv0", new PanelSocket.Listener() {
                @Override public void line(String text) {
                    lines.add(text);
                    if (text.contains("Comanda primita")) answered.complete(null);
                }
                @Override public void stats(PanelClient.Stats st) { stats.complete(st); }
                @Override public void status(String state) { }
                @Override public void link(String error) { linked.complete(error); }
            })) {
                assertNull(linked.get(5, TimeUnit.SECONDS));
                assertEquals("running", stats.get(5, TimeUnit.SECONDS).state());
                s.command("say \"salut\"");
                answered.get(5, TimeUnit.SECONDS);
            }
            assertEquals("origin " + mock.url(), mock.socketMessages.getFirst());
            assertTrue(mock.socketMessages.contains("{\"event\":\"auth\",\"args\":[\"jwt-srv0\"]}"));
            assertTrue(mock.socketMessages.contains("{\"event\":\"send command\",\"args\":[\"say \\\"salut\\\"\"]}"));
            assertEquals(4, lines.size());
        }
    }

    @Test void parsesColors() {
        assertEquals(List.of(new Ansi.Run("a", Ansi.PLAIN), new Ansi.Run("b", 0xF87171), new Ansi.Run("c", 0x010203), new Ansi.Run("d", Ansi.PLAIN)),
                Ansi.parse("a\u001b[1;31mb\u001b[38;2;1;2;3mc\u001b[m\u001b[Kd"));
        assertEquals(List.of(new Ansi.Run("x", Ansi.PLAIN)), Ansi.parse("\u001b[38;5;200mx\u0000"));
    }

    private static String frame(SocketChannel c) throws Exception {
        ByteBuffer h = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN);
        while (h.hasRemaining()) if (c.read(h) < 0) throw new java.io.EOFException();
        h.flip();
        int op = h.getInt();
        ByteBuffer b = ByteBuffer.allocate(h.getInt());
        while (b.hasRemaining()) c.read(b);
        return op + StandardCharsets.UTF_8.decode(b.flip()).toString();
    }

    private static void answer(SocketChannel c, int op, String s) throws Exception {
        byte[] b = s.getBytes(StandardCharsets.UTF_8);
        c.write(ByteBuffer.allocate(8 + b.length).order(ByteOrder.LITTLE_ENDIAN).putInt(op).putInt(b.length).put(b).flip());
    }

    @Test void discordHandshakeAndActivity(@TempDir Path dir) throws Exception {
        Path p = dir.resolve("discord-ipc-0");
        try (ServerSocketChannel server = ServerSocketChannel.open(StandardProtocolFamily.UNIX)) {
            server.bind(UnixDomainSocketAddress.of(p));
            var seen = new CompletableFuture<List<String>>();
            Thread.ofVirtual().start(() -> {
                try (SocketChannel c = server.accept()) {
                    String hello = frame(c);
                    answer(c, 1, "{\"evt\":\"READY\"}");
                    String set = frame(c);
                    answer(c, 3, "{}");
                    String pong = frame(c);
                    answer(c, 1, "{}");
                    seen.complete(List.of(hello, set, pong));
                } catch (Exception e) {
                    seen.completeExceptionally(e);
                }
            });
            try (DiscordIpc ipc = DiscordIpc.open(p, "123")) {
                JsonObject a = new JsonObject();
                a.addProperty("details", "Pe MayaCraft");
                ipc.activity(a);
            }
            List<String> f = seen.get(5, TimeUnit.SECONDS);
            assertEquals("0{\"v\":1,\"client_id\":\"123\"}", f.get(0));
            assertTrue(f.get(1).startsWith("1{\"cmd\":\"SET_ACTIVITY\"") && f.get(1).contains("Pe MayaCraft"));
            assertEquals("4{}", f.get(2));
        }
    }
}
