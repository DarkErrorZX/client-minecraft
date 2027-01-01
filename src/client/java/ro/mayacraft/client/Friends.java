package ro.mayacraft.client;

import com.mojang.authlib.services.response.PresenceStatus;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.OnlineOptionsScreen;
import net.minecraft.client.gui.screens.social.PlayerSocialManager;
import net.minecraft.client.gui.screens.social.RemoteFriendListUpdateHandler;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import ro.mayacraft.client.core.BillingClient;
import ro.mayacraft.client.core.Module;
import ro.mayacraft.client.cosmetic.Cosmetics;
import ro.mayacraft.client.ui.FriendsScreen;

/**
 * Prietenii din contul Minecraft: lista oficiala de la Mojang, aceeasi in joc si in launcher. Mojang nu spune pe ce server este
 * un prieten; cine vrea isi arata serverul prin site-ul MayaCraft, si doar prietenilor lui.
 */
public final class Friends {
    /** OFF = jucatorul nu a pornit lista in Minecraft. */
    public enum State { OFF, LOADING, ERROR, READY }

    public record Friend(UUID id, String name) {}

    /** De unde vin prietenii; in teste este o lista falsa. */
    public interface Source {
        State state();

        List<Friend> friends();

        List<Friend> incoming();

        List<Friend> outgoing();

        PresenceStatus status(UUID id);

        void add(String name);

        void accept(UUID id);

        void decline(UUID id);

        void revoke(UUID id);

        void remove(UUID id);

        void enable(Screen parent);
    }

    private static final class Mojang implements Source {
        private static PlayerSocialManager social() {
            return Minecraft.getInstance().getPlayerSocialManager();
        }

        private static List<Friend> list(List<PlayerSocialManager.PlayerData> from) {
            return from.stream().map(p -> new Friend(p.id(), p.name())).toList();
        }

        @Override
        public State state() {
            if (!Minecraft.getInstance().friendsEnabled()) return State.OFF;
            RemoteFriendListUpdateHandler.State s = social().getFriendListState();
            return s == RemoteFriendListUpdateHandler.State.SUCCESS ? State.READY : s == RemoteFriendListUpdateHandler.State.LOADING ? State.LOADING : State.ERROR;
        }

        @Override
        public List<Friend> friends() {
            return list(social().getFriends());
        }

        @Override
        public List<Friend> incoming() {
            return list(social().getIncomingRequests());
        }

        @Override
        public List<Friend> outgoing() {
            return list(social().getOutgoingRequests());
        }

        @Override
        public PresenceStatus status(UUID id) {
            var now = social().getPresenceHandler().getLatestPresence();
            if (now != null) for (var p : now.presence()) if (p.profileId().equals(id)) return p.status();
            return PresenceStatus.OFFLINE;
        }

        // Jocul arata singur un mesaj cand Mojang refuza ceva.
        @Override
        public void add(String name) {
            social().sendFriendRequest(name);
        }

        @Override
        public void accept(UUID id) {
            social().acceptIncomingFriendRequest(id);
        }

        @Override
        public void decline(UUID id) {
            social().declineIncomingFriendRequest(id);
        }

        @Override
        public void revoke(UUID id) {
            social().revokeOutgoingFriendRequest(id);
        }

        @Override
        public void remove(UUID id) {
            social().removeFriend(id);
        }

        @Override
        public void enable(Screen parent) {
            Minecraft mc = Minecraft.getInstance();
            OnlineOptionsScreen.confirmFriendsListEnabled(mc, () -> mc.gui.setScreen(parent), parent);
        }
    }

    /** Un nume de cont Minecraft; restul nu pleaca spre Mojang. */
    public static final Pattern NAME = Pattern.compile("[A-Za-z0-9_]{2,16}");
    private static final Pattern ADDRESS = Pattern.compile("[a-z0-9][a-z0-9.-]{2,117}(:\\d{1,5})?");
    /** Site-ul uita serverul dupa 5 minute. */
    private static final long AGAIN_MS = 120_000;
    private static final long READ_MS = 20_000;
    public static Source source = new Mojang();
    /** Doar pentru teste: site fals. */
    public static volatile String test;
    private static volatile Map<UUID, String> servers = Map.of();
    private static volatile boolean busy;
    private static String sent = "";
    private static long sentAt;
    private static long readAt;
    private static long pauseUntil;
    private static int ticks;

    private Friends() {}

    /** Intai cei din joc, apoi cei online, apoi restul; la egalitate dupa nume. */
    public static List<Friend> sorted() {
        List<Friend> out = new ArrayList<>(source.friends());
        out.sort(Comparator.comparingInt((Friend f) -> rank(f.id())).thenComparing(f -> f.name().toLowerCase(java.util.Locale.ROOT)));
        return out;
    }

    private static int rank(UUID id) {
        PresenceStatus s = source.status(id);
        return !server(id).isEmpty() ? 0 : s == PresenceStatus.OFFLINE ? 3 : s == PresenceStatus.ONLINE ? 2 : 1;
    }

    /** Serverul pe care este prietenul, daca el il arata; altfel gol. */
    public static String server(UUID id) {
        return MayaCraftClient.config().friendServers ? servers.getOrDefault(id, "") : "";
    }

    public static String label(UUID id) {
        return server(id).isEmpty() ? switch (source.status(id)) {
            case ONLINE -> "Online";
            case PLAYING_OFFLINE -> "Joacă singur";
            case PLAYING_REALMS -> "Pe un Realm";
            case PLAYING_SERVER -> "Pe un server";
            case PLAYING_HOSTED_SERVER -> "În multiplayer";
            case OFFLINE -> "Offline";
        } : server(id);
    }

    public static boolean online(UUID id) {
        return source.status(id) != PresenceStatus.OFFLINE || !server(id).isEmpty();
    }

    public static int requests() {
        return source.state() == State.READY ? source.incoming().size() : 0;
    }

    public static void share(boolean on) {
        MayaCraftClient.config().friendServers = on;
        MayaCraftClient.saveConfig();
        servers = Map.of();
        readAt = 0;
        pauseUntil = 0;
    }

    /** Adresa jucatorului de acum, doar daca este un server public; retelele de acasa si Realms raman private. */
    private static String here(Minecraft mc) {
        var c = MayaCraftClient.config();
        var s = mc.level == null || mc.isLocalServer() ? null : mc.getCurrentServer();
        if (s == null || !c.friendServers || c.on(Module.STREAMER) || s.isLan() || s.isRealm()) return "";
        String ip = s.ip.toLowerCase(java.util.Locale.ROOT);
        return ADDRESS.matcher(ip).matches() && ip.contains(".") ? ip : "";
    }

    static void tick(Minecraft mc) {
        if (++ticks % 40 != 0 || busy) return;
        long now = System.currentTimeMillis();
        String site = test != null ? test : MayaCraftClient.setting("billing");
        if (now < pauseUntil || site.isEmpty() || source.state() != State.READY) return;
        List<UUID> ids = source.friends().stream().map(Friend::id).filter(u -> u.version() == 4).limit(200).toList();
        String where = ids.isEmpty() ? "" : here(mc);
        String what = where.isEmpty() ? "" : where + ids;
        if (!what.equals(sent) || !what.isEmpty() && now - sentAt > AGAIN_MS) {
            run(mc, site, (web, key) -> {
                web.shareServer(mc.getUser().getProfileId(), key, where, where.isEmpty() ? List.of() : ids);
                sent = what;
                sentAt = System.currentTimeMillis();
            });
        } else if (MayaCraftClient.config().friendServers && !ids.isEmpty() && mc.gui.screen() instanceof FriendsScreen && now - readAt > READ_MS) {
            readAt = now;
            run(mc, site, (web, key) -> {
                Map<UUID, String> good = new HashMap<>();
                // Adresa vine de la alt jucator: se arata si se foloseste doar daca este una obisnuita.
                web.friendServers(mc.getUser().getProfileId(), key, ids).forEach((u, a) -> {
                    if (ids.contains(u) && ADDRESS.matcher(a).matches() && ServerAddress.isValidAddress(a)) good.put(u, a);
                });
                servers = Map.copyOf(good);
            });
        }
    }

    private static void run(Minecraft mc, String site, Cosmetics.Signed<BillingClient> call) {
        busy = true;
        Cosmetics.Identity who = Cosmetics.identity(mc, site);
        Thread.ofVirtual().name("MayaCraft prieteni").start(() -> {
            try {
                who.call(call);
            } catch (Exception e) {
                pauseUntil = System.currentTimeMillis() + 5 * 60_000;
                MayaCraftClient.LOG.info("Serverele prietenilor nu sunt disponibile: {}", e.getMessage());
            } finally {
                busy = false;
            }
        });
    }

    public static void join(Screen parent, Friend f) {
        String a = server(f.id());
        if (!a.isEmpty()) ServerStatus.connect(parent, f.name(), a);
    }
}
