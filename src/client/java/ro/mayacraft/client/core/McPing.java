package ro.mayacraft.client.core;

import com.google.gson.JsonParser;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

/** Intreaba o adresa "esti server de Minecraft?" cu cererea de stare din lista de servere. Blocheaza cel mult cateva secunde. */
public final class McPing {
    private static final int MAX_REPLY = 1 << 20;

    private McPing() {}

    public static boolean isMinecraft(String address, int timeoutMs) {
        int colon = address.lastIndexOf(':');
        if (colon < 1) return false;
        try (Socket s = new Socket()) {
            String host = address.substring(0, colon);
            int port = Integer.parseInt(address.substring(colon + 1));
            s.connect(new InetSocketAddress(host, port), timeoutMs);
            s.setSoTimeout(timeoutMs);
            ByteArrayOutputStream hello = new ByteArrayOutputStream();
            DataOutputStream d = new DataOutputStream(hello);
            varInt(d, 0);
            varInt(d, -1);
            byte[] h = host.getBytes(StandardCharsets.UTF_8);
            varInt(d, h.length);
            d.write(h);
            d.writeShort(port);
            varInt(d, 1);
            DataOutputStream out = new DataOutputStream(s.getOutputStream());
            varInt(out, hello.size());
            hello.writeTo(out);
            out.write(new byte[] {1, 0});
            out.flush();
            DataInputStream in = new DataInputStream(s.getInputStream());
            readVarInt(in);
            if (readVarInt(in) != 0) return false;
            int size = readVarInt(in);
            if (size < 2 || size > MAX_REPLY) return false;
            byte[] json = new byte[size];
            in.readFully(json);
            return JsonParser.parseString(new String(json, StandardCharsets.UTF_8)).getAsJsonObject().has("version");
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    private static void varInt(DataOutputStream out, int v) throws IOException {
        while ((v & ~0x7F) != 0) {
            out.writeByte(v & 0x7F | 0x80);
            v >>>= 7;
        }
        out.writeByte(v);
    }

    private static int readVarInt(DataInputStream in) throws IOException {
        int v = 0;
        for (int shift = 0; shift < 35; shift += 7) {
            byte b = in.readByte();
            v |= (b & 0x7F) << shift;
            if (b >= 0) return v;
        }
        throw new IOException("varint");
    }
}
