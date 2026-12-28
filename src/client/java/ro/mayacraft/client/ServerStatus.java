package ro.mayacraft.client;

import static ro.mayacraft.client.core.Lang.t;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.ServerStatusPinger;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.server.network.EventLoopGroupHolder;

/** Verifica daca serverul MayaCraft este pornit si cati jucatori are. */
public final class ServerStatus {
    public enum State { NONE, CHECKING, ONLINE, OFFLINE }

    private static final ServerStatusPinger PINGER = new ServerStatusPinger();
    private static final long REFRESH_MS = 30_000;
    private static final long TIMEOUT_MS = 10_000;
    private static ServerData data;
    private static volatile State state = State.NONE;
    private static long lastCheck;

    private ServerStatus() {}

    public static void tick() {
        PINGER.tick();
        if (state == State.CHECKING && System.currentTimeMillis() - lastCheck > TIMEOUT_MS) state = State.OFFLINE;
    }

    /** Apelat de meniu; reimprospateaza cel mult o data la 30 de secunde. */
    public static void refresh() {
        String address = MayaCraftClient.config().serverAddress;
        if (address.isBlank()) {
            state = State.NONE;
            data = null;
            return;
        }
        long now = System.currentTimeMillis();
        if (data != null && data.ip.equals(address) && now - lastCheck < REFRESH_MS) return;
        lastCheck = now;
        ServerData current = new ServerData(MayaCraftClient.config().serverName, address, ServerData.Type.OTHER);
        data = current;
        state = State.CHECKING;
        boolean nativeTransport = Minecraft.getInstance().options.useNativeTransport();
        Thread.ofVirtual().start(() -> {
            try {
                PINGER.pingServer(current, () -> {}, () -> {
                    if (data == current) state = State.ONLINE;
                }, EventLoopGroupHolder.remote(nativeTransport));
            } catch (Exception e) {
                if (data == current) state = State.OFFLINE;
            }
        });
    }

    public static State state() {
        return state;
    }

    public static String label() {
        ServerData d = data;
        return switch (state) {
            case NONE -> t("Server nesetat");
            case CHECKING -> t("Se verifică...");
            case OFFLINE -> t("Offline");
            case ONLINE -> d != null && d.players != null ? t("Online") + "  " + d.players.online() + "/" + d.players.max() : t("Online");
        };
    }

    public static void connect(Screen parent, String name, String address) {
        ServerData target = new ServerData(name, address, ServerData.Type.OTHER);
        ConnectScreen.startConnecting(parent, Minecraft.getInstance(), ServerAddress.parseString(address), target, false, null);
    }
}
