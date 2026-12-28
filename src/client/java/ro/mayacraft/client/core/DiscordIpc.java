package ro.mayacraft.client.core;

import com.google.gson.JsonObject;
import java.io.EOFException;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.net.StandardProtocolFamily;
import java.net.UnixDomainSocketAddress;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.ByteChannel;
import java.nio.channels.SocketChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Vorbeste cu aplicatia Discord de pe acelasi calculator. Fiecare cerere isi asteapta raspunsul; nu se foloseste pe firul jocului. */
public final class DiscordIpc implements AutoCloseable {
    private static final int MAX_FRAME = 1 << 20;
    private final ByteChannel channel;

    private DiscordIpc(ByteChannel channel) {
        this.channel = channel;
    }

    /** null cand Discord nu este pornit. */
    public static DiscordIpc open(String appId) throws IOException {
        if (System.getProperty("os.name").startsWith("Windows")) {
            for (int i = 0; i < 10; i++) {
                RandomAccessFile pipe;
                try {
                    pipe = new RandomAccessFile("\\\\.\\pipe\\discord-ipc-" + i, "rw");
                } catch (IOException e) {
                    continue;
                }
                return hello(pipe.getChannel(), appId);
            }
            return null;
        }
        List<Path> dirs = new ArrayList<>();
        for (String v : new String[] {"XDG_RUNTIME_DIR", "TMPDIR", "TMP", "TEMP"}) {
            String d = System.getenv(v);
            if (d != null && !d.isBlank()) dirs.add(Path.of(d));
        }
        dirs.add(Path.of("/tmp"));
        for (Path d : dirs) {
            for (String sub : new String[] {"", "app/com.discordapp.Discord", "snap.discord"}) {
                for (int i = 0; i < 10; i++) {
                    Path p = d.resolve(sub).resolve("discord-ipc-" + i);
                    if (Files.exists(p)) {
                        try {
                            return open(p, appId);
                        } catch (IOException e) {
                            // Ramas de la un Discord inchis; incercam urmatorul.
                        }
                    }
                }
            }
        }
        return null;
    }

    static DiscordIpc open(Path socket, String appId) throws IOException {
        SocketChannel c = SocketChannel.open(StandardProtocolFamily.UNIX);
        try {
            c.connect(UnixDomainSocketAddress.of(socket));
        } catch (IOException | RuntimeException e) {
            c.close();
            throw e instanceof IOException io ? io : new IOException(e);
        }
        return hello(c, appId);
    }

    private static DiscordIpc hello(ByteChannel c, String appId) throws IOException {
        DiscordIpc ipc = new DiscordIpc(c);
        try {
            JsonObject o = new JsonObject();
            o.addProperty("v", 1);
            o.addProperty("client_id", appId);
            ipc.write(0, o.toString());
            ipc.reply();
            return ipc;
        } catch (IOException e) {
            ipc.close();
            throw e;
        }
    }

    /** activity == null sterge starea. */
    public void activity(JsonObject activity) throws IOException {
        JsonObject args = new JsonObject();
        args.addProperty("pid", ProcessHandle.current().pid());
        if (activity != null) args.add("activity", activity);
        JsonObject o = new JsonObject();
        o.addProperty("cmd", "SET_ACTIVITY");
        o.add("args", args);
        o.addProperty("nonce", UUID.randomUUID().toString());
        write(1, o.toString());
        reply();
    }

    private void write(int op, String json) throws IOException {
        byte[] b = json.getBytes(StandardCharsets.UTF_8);
        ByteBuffer f = ByteBuffer.allocate(8 + b.length).order(ByteOrder.LITTLE_ENDIAN).putInt(op).putInt(b.length).put(b).flip();
        while (f.hasRemaining()) channel.write(f);
    }

    private String reply() throws IOException {
        while (true) {
            ByteBuffer head = read(8).order(ByteOrder.LITTLE_ENDIAN);
            int op = head.getInt();
            int size = head.getInt();
            if (size < 0 || size > MAX_FRAME) throw new IOException("Raspuns Discord nevalid");
            String body = StandardCharsets.UTF_8.decode(read(size)).toString();
            if (op == 2) throw new IOException("Discord a inchis legatura: " + body);
            if (op == 3) write(4, body);
            else return body;
        }
    }

    private ByteBuffer read(int n) throws IOException {
        ByteBuffer b = ByteBuffer.allocate(n);
        while (b.hasRemaining()) if (channel.read(b) < 0) throw new EOFException();
        return b.flip();
    }

    @Override
    public void close() throws IOException {
        channel.close();
    }
}
