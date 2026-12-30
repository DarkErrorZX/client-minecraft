package ro.mayacraft.client;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.ServerList;
import ro.mayacraft.client.core.BillingClient;
import ro.mayacraft.client.core.HostList;
import ro.mayacraft.client.core.McPing;
import ro.mayacraft.client.core.PanelClient;
import ro.mayacraft.client.core.ServerKind;
import ro.mayacraft.client.desk.Desk;
import ro.mayacraft.client.ui.MayaScreen;
import ro.mayacraft.client.ui.StartServerScreen;

/** Contul de host legat: tine serverele la zi si le pune in lista Multiplayer. Starea se schimba doar pe firul jocului. */
public final class Host {
    private static final long LIST_MS = 60_000;
    private static final long STATS_MS = 10_000;
    private static final int MAX_POLLED = 30;
    private static PanelClient client;
    private static List<PanelClient.Server> servers = List.of();
    private static final Map<String, PanelClient.Stats> STATS = new ConcurrentHashMap<>();
    private static boolean started;
    private static boolean loading;
    private static boolean pending;
    private static int revision;
    private static int session;
    private static long lastList;
    private static long lastStats;
    /** Contul MayaBill: serverele de acolo apar in Multiplayer si fara cheia panelului. */
    private static BillingClient site;
    private static List<BillingClient.Service> siteServers = List.of();
    private static final Map<Integer, BillingClient.Live> LIVE = new ConcurrentHashMap<>();
    private static boolean siteLoading;
    private static long siteAt;
    /** Pana se citeste prima data un cont salvat, serverele lui din lista nu se sterg. */
    private static boolean panelUnread;
    private static boolean siteUnread;
    private static final String SITE = "site:";
    private static final int MAX_SITE = 15;
    private static BillingClient.Ai ai;
    private static boolean aiKnown;
    private static long aiAt;

    private Host() {}

    public interface Job<T> {
        T run() throws IOException, InterruptedException;
    }

    /** Ruleaza pe alt fir; raspunsul sau textul erorii vine pe firul jocului. */
    public static <T> void async(Job<T> job, Consumer<T> done, Consumer<String> failed) {
        Thread.ofVirtual().start(() -> {
            T value;
            try {
                value = job.run();
            } catch (Exception e) {
                String why = e instanceof PanelClient.PanelException ? e.getMessage() : "Nu mă pot conecta la panel.";
                Minecraft.getInstance().execute(() -> failed.accept(why));
                return;
            }
            Minecraft.getInstance().execute(() -> done.accept(value));
        });
    }

    public static PanelClient client() {
        return client;
    }

    public static List<PanelClient.Server> servers() {
        return servers;
    }

    public static PanelClient.Stats stats(String id) {
        return STATS.get(id);
    }

    /** Creste cand lista Multiplayer de pe disc s-a schimbat, ca ecranul deschis sa o reciteasca. */
    public static int revision() {
        return revision;
    }

    public static boolean isMinecraft(PanelClient.Server s) {
        Boolean choice = MayaCraftClient.config().hostShow.get(s.id());
        return choice != null ? choice : s.kind() == ServerKind.MINECRAFT;
    }

    public static void show(PanelClient.Server s, boolean on) {
        MayaCraftClient.config().hostShow.put(s.id(), on);
        pending = true;
    }

    public static void login(PanelStore.Login login, boolean save, Consumer<String> result) {
        PanelClient c;
        try {
            c = new PanelClient(login.url(), login.key());
        } catch (IOException e) {
            result.accept(e.getMessage());
            return;
        }
        load(c, () -> {
            String problem = null;
            if (save) {
                try {
                    PanelStore.save(PanelStore.PANEL, login);
                } catch (IOException e) {
                    problem = "Conectat, dar nu am putut salva datele.";
                }
            }
            result.accept(problem);
        }, result);
    }

    private static void load(PanelClient c, Runnable done, Consumer<String> failed) {
        if (loading) {
            failed.accept("Încă se conectează. Încearcă iar în câteva secunde.");
            return;
        }
        loading = true;
        int mine = session;
        lastList = System.currentTimeMillis();
        Map<String, Boolean> known = Map.copyOf(MayaCraftClient.config().hostShow);
        Map<String, Boolean> found = new ConcurrentHashMap<>();
        async(() -> {
            List<PanelClient.Server> list = c.servers();
            List<Thread> pings = new ArrayList<>();
            Semaphore slots = new Semaphore(8);
            for (PanelClient.Server s : list) {
                if (s.kind() != ServerKind.UNKNOWN || known.containsKey(s.id()) || s.address().isEmpty() || pings.size() >= MAX_POLLED) continue;
                pings.add(Thread.ofVirtual().start(() -> {
                    slots.acquireUninterruptibly();
                    try {
                        if (McPing.isMinecraft(s.address(), 2500)) found.put(s.id(), true);
                    } finally {
                        slots.release();
                    }
                }));
            }
            for (Thread t : pings) t.join();
            return list;
        }, list -> {
            loading = false;
            // Deconectat intre timp: raspunsul vechi nu mai conteaza.
            if (mine != session) return;
            client = c;
            servers = list;
            panelUnread = false;
            MayaCraftClient.config().hostShow.putAll(found);
            pending = true;
            lastStats = 0;
            done.run();
        }, why -> {
            loading = false;
            failed.accept(why);
        });
    }

    public static void logout() throws IOException {
        PanelStore.clear(PanelStore.PANEL);
        session++;
        client = null;
        Desk.clear();
        servers = List.of();
        panelUnread = false;
        STATS.clear();
        pending = true;
    }

    /** Lista de servere, cel mult o data pe minut. */
    public static void refresh() {
        if (client != null && !loading && System.currentTimeMillis() - lastList > LIST_MS) load(client, () -> {}, why -> {});
    }

    /** Dupa ce adresa unui server s-a schimbat: citeste lista imediat. */
    public static void refreshNow() {
        lastList = 0;
        refresh();
    }

    public static void refreshStats(boolean now) {
        PanelClient c = client;
        long t = System.currentTimeMillis();
        if (c == null || !now && t - lastStats < STATS_MS) return;
        lastStats = t;
        servers.stream().limit(MAX_POLLED).forEach(s -> Thread.ofVirtual().start(() -> {
            try {
                PanelClient.Stats st = c.stats(s.id());
                Minecraft.getInstance().execute(() -> {
                    if (client == c) STATS.put(s.id(), st);
                });
            } catch (Exception e) {
                Minecraft.getInstance().execute(() -> STATS.remove(s.id()));
            }
        }));
    }

    public static void tick(Minecraft mc) {
        if (!started && mc.gui.screen() instanceof TitleScreen) {
            started = true;
            PanelStore.Login saved = PanelStore.load(PanelStore.PANEL);
            PanelStore.Login account = PanelStore.load(PanelStore.BILLING);
            panelUnread = saved != null;
            siteUnread = account != null;
            if (account != null && site == null) {
                try {
                    site = new BillingClient(account.url(), account.key());
                } catch (IOException e) {
                    MayaCraftClient.LOG.warn("Contul de pe site nu a putut fi citit: {}", e.getMessage());
                }
                refreshSite();
            }
            if (saved != null && client == null) login(saved, false, why -> {
                if (why != null) MayaCraftClient.LOG.warn("Hostul nu a putut fi citit: {}", why);
            });
        }
        if (mc.gui.screen() instanceof JoinMultiplayerScreen) {
            refresh();
            refreshStats(false);
            refreshSite();
        }
        // Cat timp jucatorul editeaza un server, lista e tinuta in memorie de joc si ne-ar suprascrie.
        if (pending && (mc.gui.screen() == null || mc.gui.screen() instanceof TitleScreen || mc.gui.screen() instanceof MayaScreen || mc.gui.screen() instanceof JoinMultiplayerScreen)) {
            pending = false;
            sync(mc);
        }
    }

    private static void sync(Minecraft mc) {
        var config = MayaCraftClient.config();
        Map<String, HostList.Entry> wanted = new LinkedHashMap<>();
        for (PanelClient.Server s : servers) {
            if (isMinecraft(s) && !s.suspended() && !s.address().isEmpty()) wanted.put(s.id(), new HostList.Entry(s.name(), s.address()));
        }
        for (BillingClient.Service s : siteServers) {
            String id = SITE + s.id();
            BillingClient.Live live = LIVE.get(s.id());
            // Serverul vazut si prin panel apare o singura data.
            if (live == null || live.address().isEmpty() || Boolean.FALSE.equals(config.hostShow.get(id)) || panelUnread && config.hostServers.containsKey(s.panel()) || servers.stream().anyMatch(k -> k.id().equals(s.panel()))) continue;
            wanted.put(id, new HostList.Entry(s.shown(), live.address()));
        }
        config.hostServers.forEach((id, e) -> {
            if (id.startsWith(SITE) ? siteUnread : panelUnread) wanted.putIfAbsent(id, e);
        });
        ServerList list = new ServerList(mc);
        list.load();
        List<HostList.Entry> now = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) now.add(new HostList.Entry(list.get(i).name, list.get(i).ip));
        HostList.Plan plan = HostList.plan(now, config.hostServers, wanted);
        int top = 0;
        for (HostList.Op op : plan.ops()) {
            if (op.old() == null) {
                list.add(new ServerData(op.now().name(), op.now().ip(), ServerData.Type.OTHER), false);
                // Serverele tale stau primele.
                for (int i = list.size() - 1; i > top; i--) list.swap(i, i - 1);
                top++;
                continue;
            }
            ServerData d = list.get(op.old().ip());
            if (d == null) continue;
            if (op.now() == null) {
                list.remove(d);
            } else {
                d.name = op.now().name();
                d.ip = op.now().ip();
            }
        }
        if (!plan.ops().isEmpty()) {
            list.save();
            revision++;
        }
        config.hostServers.clear();
        config.hostServers.putAll(plan.managed());
        plan.hidden().forEach(id -> config.hostShow.put(id, false));
        MayaCraftClient.saveConfig();
    }

    /** Contul de pe site s-a legat sau, cu null, s-a deconectat. */
    public static void site(BillingClient c) {
        site = c;
        ai = null;
        aiKnown = false;
        aiAt = 0;
        // Legat din nou: serverele sterse candva din lista revin.
        if (c != null) MayaCraftClient.config().hostShow.keySet().removeIf(k -> k.startsWith(SITE));
        siteServers = List.of();
        LIVE.clear();
        siteUnread = false;
        siteLoading = false;
        siteAt = 0;
        pending = true;
        refreshSite();
    }

    /** Contul legat, sau null. */
    public static BillingClient site() {
        return site;
    }

    public static BillingClient.Ai ai() {
        return ai;
    }

    /** Site-ul a raspuns cel putin o data daca are AI. */
    public static boolean aiKnown() {
        return aiKnown;
    }

    public static void refreshAi(boolean now) {
        BillingClient c = site;
        long t = System.currentTimeMillis();
        if (c == null || !now && t < aiAt) return;
        aiAt = t + 15_000;
        async(c::assistant, a -> {
            if (site != c) return;
            ai = a;
            aiKnown = true;
        }, why -> {
            if (site == c) aiKnown = true;
        });
    }

    public static BillingClient.Live live(int service) {
        return LIVE.get(service);
    }

    /** Dupa o comanda, starea se citeste din nou peste cateva secunde. */
    public static void siteSoon() {
        siteAt = System.currentTimeMillis() + 3000;
    }

    /** Serverele de pe site si starea lor: o data pe minut sau mai des cat timp unul porneste ori se opreste. */
    public static void refreshSite() {
        BillingClient c = site;
        if (c == null || siteLoading || System.currentTimeMillis() < siteAt) return;
        siteLoading = true;
        Map<Integer, BillingClient.Live> found = new ConcurrentHashMap<>();
        async(() -> {
            List<BillingClient.Service> list = c.services().stream().filter(BillingClient.Service::live).limit(MAX_SITE).toList();
            for (BillingClient.Service s : list) {
                try {
                    found.put(s.id(), c.status(s.id()));
                } catch (PanelClient.PanelException e) {
                    // Panelul nu raspunde pentru serverul asta: ramane ce stiam.
                    BillingClient.Live old = LIVE.get(s.id());
                    if (old != null) found.put(s.id(), old);
                }
            }
            return list;
        }, list -> {
            if (site != c) return;
            siteLoading = false;
            boolean moving = found.values().stream().anyMatch(l -> l.state().equals("starting") || l.state().equals("stopping"));
            siteAt = System.currentTimeMillis() + (moving ? 6000 : LIST_MS);
            siteServers = list;
            LIVE.keySet().retainAll(found.keySet());
            LIVE.putAll(found);
            // Un server fara raspuns la prima citire isi pastreaza locul din lista.
            siteUnread = found.size() < list.size();
            pending = true;
        }, why -> {
            if (site != c) return;
            siteLoading = false;
            siteAt = System.currentTimeMillis() + LIST_MS;
            MayaCraftClient.LOG.info("Serverele de pe site nu au putut fi citite: {}", why);
        });
    }

    /** Serverul din host de la adresa asta, sau null. */
    public static PanelClient.Server byAddress(String ip) {
        for (PanelClient.Server s : servers) if (s.address().equals(ip) && isMinecraft(s)) return s;
        return null;
    }

    /** Intra pe server; daca stim ca este oprit, propune intai pornirea. */
    public static void join(Screen parent, PanelClient.Server s) {
        if (offline(s)) Minecraft.getInstance().gui.setScreen(new StartServerScreen(parent, s));
        else ServerStatus.connect(parent, s.name(), s.address());
    }

    public static boolean offline(PanelClient.Server s) {
        PanelClient.Stats st = STATS.get(s.id());
        return st != null && !st.state().equals("running");
    }
}
