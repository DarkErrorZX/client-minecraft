package ro.mayacraft.client.desk;

import static ro.mayacraft.client.core.Lang.t;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import ro.mayacraft.client.Host;
import ro.mayacraft.client.core.Installer;
import ro.mayacraft.client.core.Lang;
import ro.mayacraft.client.core.PanelClient;
import ro.mayacraft.client.core.Software;
import ro.mayacraft.client.core.Store;
import ro.mayacraft.client.ui.Ui;

/** Pluginuri, moduri, modpackuri si versiunea serverului, fara sa intri in panel. */
final class ShopWindow extends Window {
    private enum Tab { SEARCH, INSTALLED, PACKS, SOFTWARE }

    private static final int ROW = 25;
    private static final int LINE = 14;
    private static final Store STORE = new Store();
    private final Installer installer;
    private final Field search = new Field("Caută, apoi Enter", 60, null, () -> find(false));
    private Tab tab = Tab.SEARCH;
    private Installer.Info info;
    private List<Installer.Content> installed = List.of();
    private Map<String, Store.Version> updates = Map.of();
    private final List<Store.Project> found = new ArrayList<>();
    private boolean more;
    private boolean everyVersion;
    /** Lista de versiuni a unui proiect; null = lista obisnuita. */
    private List<Store.Version> versions;
    private String versionsTitle = "";
    /** Fisierul care se inlocuieste cand alegi o versiune. */
    private String replaces = "";
    private Software software = Software.PAPER;
    private final Map<Software, List<String>> games = new HashMap<>();
    private String message = "Se citește...";
    private int reads;
    private boolean busy;
    private volatile String step = "";
    private volatile double part;
    private int first;
    private int visible = 1;

    ShopWindow(PanelClient client, PanelClient.Server server) {
        super(client, server, "item/bundle");
        installer = new Installer(client, server.id(), STORE);
        refresh(true);
    }

    @Override
    String title() {
        return t("Magazin: {0}", server.name());
    }

    private interface Then<T> {
        void run(T value);
    }

    /** Citire: doar ultimul raspuns conteaza. */
    private <T> void read(Host.Job<T> job, Then<T> done) {
        int mine = ++reads;
        message = "Se citește...";
        Host.async(job, v -> {
            if (mine != reads) return;
            message = "";
            done.run(v);
        }, why -> {
            if (mine == reads) message = why;
        });
    }

    /** Schimbare pe server: una singura odata, cu bara de progres. */
    private void work(Host.Job<String> job) {
        if (busy) return;
        busy = true;
        step = t("Pregătesc...");
        part = 0;
        Host.async(job, done -> {
            busy = false;
            Desk.toast(done, false);
            versions = null;
            refresh(false);
        }, why -> {
            busy = false;
            message = why;
            Desk.toast(Lang.error(why), true);
        });
    }

    private void progress(String text, double at) {
        step = text;
        part = at;
    }

    private record State(Installer.Info info, List<Installer.Content> installed) {}

    private void refresh(boolean start) {
        read(() -> {
            Installer.Info i = installer.inspect();
            return new State(i, installer.installed(i.software()));
        }, s -> {
            info = s.info();
            installed = s.installed();
            updates = Map.of();
            if (start) {
                software = info.software().installable ? info.software() : Software.PAPER;
                show(info.software().loaders.isEmpty() ? Tab.SOFTWARE : Tab.SEARCH);
            }
        });
    }

    private void show(Tab to) {
        tab = to;
        first = 0;
        versions = null;
        message = "";
        reads++;
        found.clear();
        more = false;
        if (to == Tab.SOFTWARE) games(software);
        else if (to != Tab.INSTALLED) find(false);
        else if (info != null) refresh(false);
    }

    private void find(boolean next) {
        if (info == null || tab != Tab.SEARCH && tab != Tab.PACKS) return;
        versions = null;
        Store.Type type = tab == Tab.PACKS ? Store.Type.MODPACK : info.software().mods() ? Store.Type.MOD : Store.Type.PLUGIN;
        String query = search.get();
        String game = type == Store.Type.MODPACK || everyVersion ? "" : info.game();
        int from = next ? found.size() : 0;
        if (!next) first = 0;
        more = false;
        read(() -> STORE.search(type, info.software(), game, query, from), list -> {
            if (!next) found.clear();
            found.addAll(list);
            more = list.size() == Store.PAGE;
            if (found.isEmpty()) message = "Nu am găsit nimic.";
        });
    }

    private void games(Software s) {
        software = s;
        first = 0;
        if (games.containsKey(s)) return;
        read(() -> STORE.games(s), list -> games.put(s, list));
    }

    private List<String> loaders() {
        return tab == Tab.PACKS ? Software.FABRIC.loaders : info.software().loaders;
    }

    private void versions(String project, String name, String old) {
        List<String> loaders = loaders();
        read(() -> STORE.versions(project, loaders, ""), list -> {
            versions = list;
            versionsTitle = name;
            replaces = old;
            first = 0;
            if (list.isEmpty()) message = "Nu am găsit nimic.";
        });
    }

    private void versionsOf(Installer.Content c) {
        Software s = info.software();
        read(() -> installer.identify(s, c), project -> {
            if (project.isEmpty()) message = "Fișierul nu este de pe Modrinth, deci nu îi pot schimba versiunea.";
            else versions(project, c.title(), c.file());
        });
    }

    private void install(Store.Version v, String old) {
        Installer.Info on = info;
        work(() -> {
            int n = installer.install(v, on, old, this::progress);
            String name = v.file().name();
            return n == 1 ? t("Instalat: {0}. Repornește serverul.", name) : t("Instalat: {0}, plus {1} de care are nevoie. Repornește serverul.", name, n - 1);
        });
    }

    private void installLatest(Store.Project p) {
        Installer.Info on = info;
        List<String> loaders = loaders();
        boolean pack = tab == Tab.PACKS;
        read(() -> STORE.versions(p.id(), loaders, pack ? "" : on.game()), list -> {
            Store.Version v = Store.best(list);
            if (v == null) message = "Nu există versiune pentru serverul tău. Vezi toate versiunile.";
            else if (pack) askPack(v, p.title());
            else install(v, "");
        });
    }

    private void askPack(Store.Version v, String name) {
        Installer.Info on = info;
        String games = v.games().isEmpty() ? "" : v.games().getFirst();
        ask(t("Pui modpackul {0} ({1})? Serverul se oprește și trece pe Fabric. Modurile vechi rămân într-un folder separat. Lumea rămâne aceeași: fă întâi o copie, o versiune diferită o poate strica.", name, games), t("Instalează"), () -> work(() -> {
            String warning = installer.modpack(v, on, this::progress);
            return warning.isEmpty() ? t("Modpack instalat: {0}", name) : warning;
        }));
    }

    private void askSoftware(String game) {
        Installer.Info on = info;
        Software to = software;
        List<String> order = games.getOrDefault(to, List.of());
        boolean older = !on.game().isEmpty() && order.contains(on.game()) && order.indexOf(game) > order.indexOf(on.game());
        String question = older ? t("{0} {1} este mai vechi decât ce ai acum. Lumea se poate strica definitiv! Continui doar dacă ai o copie.", to.title, game)
                : t("Treci pe {0} {1}? Serverul se oprește cât schimb fișierele. Fă întâi o copie a lumii: după trecere nu mai merge înapoi.", to.title, game);
        if (!to.folder.equals(on.software().folder) && !on.software().folder.isEmpty()) question += " " + t("Ce ai în {0} nu va mai merge.", on.software().folder);
        String q = question;
        read(() -> STORE.server(to, game, "").beta(), beta -> ask(beta ? q + " " + t("Atenție: {0} {1} este încă beta.", to.title, game) : q, t("Schimbă"), () -> work(() -> {
            String warning = installer.change(to, game, on, this::progress);
            return warning.isEmpty() ? t("Serverul este acum pe {0} {1}.", to.title, game) : warning;
        })));
    }

    private void checkUpdates() {
        Installer.Info on = info;
        List<String> known = installed.stream().map(Installer.Content::sha1).filter(s -> !s.isEmpty()).toList();
        if (known.isEmpty()) {
            message = "Verific doar ce ai pus din Magazin.";
            return;
        }
        read(() -> STORE.updates(known, on.software().loaders, on.game()), map -> {
            Map<String, Store.Version> newer = new HashMap<>(map);
            newer.entrySet().removeIf(e -> e.getValue().sha1().equals(e.getKey()));
            updates = newer;
            message = newer.isEmpty() ? "Totul este la zi." : t("Actualizări găsite: {0}", newer.size());
        });
    }

    @Override
    void requestClose() {
        if (busy) Desk.toast(t("Așteaptă să termine instalarea."), true);
        else super.requestClose();
    }

    @Override
    void wheel(int d) {
        first = Math.max(0, first - d * 2);
    }

    private void tab(Paint p, Tab which, String name, int x, int y, int w, boolean active) {
        p.button(name, null, x, y, w, 16, tab == which ? Ui.GREEN : Paint.EDGE, active && !busy, () -> show(which));
    }

    @Override
    void body(Paint p, int x, int y, int w, int h) {
        boolean content = info != null && !info.software().loaders.isEmpty();
        int tw = (w - 6) / 4;
        tab(p, Tab.SEARCH, info != null && info.software().mods() ? t("Moduri") : t("Pluginuri"), x, y, tw, content);
        tab(p, Tab.INSTALLED, t("Instalate"), x + tw + 2, y, tw, content);
        tab(p, Tab.PACKS, t("Modpackuri"), x + 2 * (tw + 2), y, tw, info != null);
        tab(p, Tab.SOFTWARE, t("Versiune"), x + 3 * (tw + 2), y, tw, info != null);
        int top = y + 20;
        int bottom = y + h - 12;
        if (info != null) {
            if (versions != null) {
                p.tool("back", t("Înapoi"), x, top, 16, !busy, () -> {
                    versions = null;
                    message = "";
                    first = 0;
                });
                p.text(versionsTitle, x + 21, top + 4, w - 24, Ui.GOLD);
                versions(p, x, top + 20, w, bottom);
            } else {
                switch (tab) {
                    case SEARCH, PACKS -> projects(p, x, top, w, bottom);
                    case INSTALLED -> installed(p, x, top, w, bottom);
                    case SOFTWARE -> software(p, x, top, w, bottom);
                }
            }
        }
        if (busy) {
            p.g.fill(x, bottom - 1, x + w, y + h, 0xFF202024);
            p.bar(x, y + h - 7, 90, part, Ui.GREEN);
            p.text(step, x + 95, y + h - 8, w - 96, Ui.GOLD);
            return;
        }
        String now = info == null ? "" : info.software().title + (info.game().isEmpty() ? "" : " " + info.game());
        p.g.text(p.font, now, x + w - p.font.width(now), y + h - 8, Ui.GREEN, false);
        p.text(Lang.error(message), x + 1, y + h - 8, w - p.font.width(now) - 8, Paint.DIM);
    }

    private int rows(int top, int bottom, int size, int count) {
        visible = Math.max(1, (bottom - top - 2) / size);
        first = Math.clamp(first, 0, Math.max(0, count - visible));
        return Math.min(count, first + visible);
    }

    private void row(Paint p, int x, int y, int w, int h, int i) {
        p.g.fill(x, y, x + w - 4, y + h - 1, p.over(x, y, w - 4, h - 1) ? 0x30FFFFFF : i % 2 == 0 ? 0x10FFFFFF : 0);
    }

    private static String count(long n) {
        return n < 1000 ? String.valueOf(n) : n < 1_000_000 ? n / 1000 + "k" : String.format(Locale.ROOT, "%.1fM", n / 1e6);
    }

    private void projects(Paint p, int x, int y, int w, int bottom) {
        boolean packs = tab == Tab.PACKS;
        boolean filter = !packs && !info.game().isEmpty();
        int side = filter ? 96 : 0;
        search.draw(p, this, x, y, w - side - (side == 0 ? 0 : 3), 16);
        if (filter) p.button(everyVersion ? t("Orice versiune") : t("Doar {0}", info.game()), null, x + w - side, y, side, 16, everyVersion ? Paint.EDGE : Ui.GOLD, !busy, () -> {
            everyVersion = !everyVersion;
            find(false);
        });
        int top = y + 20;
        int end = rows(top, bottom, ROW, found.size());
        String label = t("Instalează");
        int bw = Math.min(84, p.font.width(label) + 10);
        for (int i = first; i < end; i++) {
            Store.Project f = found.get(i);
            int ry = top + (i - first) * ROW;
            row(p, x, ry, w, ROW, i);
            boolean has = !packs && installed.stream().anyMatch(c -> c.project().equals(f.id()));
            int right = x + w - 7;
            p.button(has ? t("Instalat") : label, label + " " + f.title(), null, right - bw, ry + 4, bw, 16, Ui.GREEN, !busy && !has, () -> installLatest(f));
            p.tool("item/clock_00", t("Versiuni: {0}", f.title()), right - bw - 19, ry + 4, 16, !busy, () -> versions(f.id(), f.title(), ""));
            int room = w - bw - 38;
            String by = f.author() + ", " + count(f.downloads());
            int nw = Math.min(p.font.width(f.title()), room - 20);
            p.text(f.title(), x + 4, ry + 3, room, has ? Ui.GREEN : Ui.WHITE);
            if (room - nw > 40) p.text(by, x + 10 + nw, ry + 3, room - nw - 8, Paint.DIM);
            p.text(f.description(), x + 4, ry + 13, room, Ui.MUTED);
        }
        p.scrollbar(x + w - 2, top, visible * ROW, first, visible, found.size());
        if (more && end == found.size()) find(true);
    }

    private void installed(Paint p, int x, int y, int w, int bottom) {
        int half = (w - 3) / 2;
        p.button(t("Caută actualizări"), null, x, y, half, 16, Paint.EDGE, !busy && !installed.isEmpty(), this::checkUpdates);
        p.button(t("Repornește serverul"), null, x + half + 3, y, half, 16, Ui.GOLD, !busy, () -> Desk.power(server, PanelClient.Power.RESTART));
        int top = y + 20;
        if (installed.isEmpty() && message.isEmpty()) p.text(t("Nimic instalat încă."), x + 4, top + 4, w - 8, Ui.MUTED);
        int end = rows(top, bottom, LINE, installed.size());
        Software s = info.software();
        for (int i = first; i < end; i++) {
            Installer.Content c = installed.get(i);
            int ry = top + (i - first) * LINE;
            row(p, x, ry, w, LINE, i);
            int right = x + w - 7;
            p.tool("item/lava_bucket", t("Șterge {0}", c.title()), right - 13, ry, 13, !busy, () -> ask(t("Ștergi definitiv {0}?", c.title()), t("Șterge"), () -> work(() -> {
                installer.remove(s, c);
                return t("Șters: {0}", c.title());
            })));
            p.tool(c.enabled() ? "on" : "off", c.enabled() ? t("Dezactivează {0}", c.title()) : t("Activează {0}", c.title()), right - 27, ry, 13, !busy, () -> work(() -> {
                installer.toggle(s, c);
                return t("Gata. Repornește serverul.");
            }));
            p.tool("item/clock_00", t("Schimbă versiunea: {0}", c.title()), right - 41, ry, 13, !busy, () -> versionsOf(c));
            Store.Version newer = c.sha1().isEmpty() ? null : updates.get(c.sha1());
            if (newer != null) p.tool("up", t("Actualizează la {0}", newer.number()), right - 55, ry, 13, !busy, () -> install(newer, c.file()));
            int room = w - 70;
            int nw = Math.min(p.font.width(c.title()), room);
            p.text(c.title(), x + 4, ry + 3, room, c.enabled() ? Ui.WHITE : Paint.DIM);
            if (room - nw > 30) p.text(c.number(), x + 10 + nw, ry + 3, room - nw - 8, newer == null ? Paint.DIM : Ui.GOLD);
        }
        p.scrollbar(x + w - 2, top, visible * LINE, first, visible, installed.size());
    }

    private void versions(Paint p, int x, int top, int w, int bottom) {
        boolean pack = tab == Tab.PACKS;
        int end = rows(top, bottom, LINE + 2, versions.size());
        for (int i = first; i < end; i++) {
            Store.Version v = versions.get(i);
            int ry = top + (i - first) * (LINE + 2);
            row(p, x, ry, w, LINE + 2, i);
            boolean fits = pack || info.game().isEmpty() || v.games().contains(info.game());
            int right = x + w - 7;
            p.button(t("Alege"), t("Alege") + " " + v.number(), null, right - 50, ry + 1, 50, 13, fits ? Ui.GREEN : Paint.EDGE, !busy, () -> {
                if (pack) askPack(v, versionsTitle);
                else if (fits) install(v, replaces);
                else ask(t("Versiunea asta nu este făcută pentru {0}. O pui oricum?", info.game()), t("Instalează"), () -> install(v, replaces));
            });
            int cw = (w - 66) / 2;
            p.text(v.number(), x + 4, ry + 4, cw - 4, v.channel().equals("release") ? Ui.WHITE : Ui.GOLD);
            // Modrinth le da de la vechi la nou; cateodata si invers.
            String a = v.games().isEmpty() ? "" : v.games().getFirst();
            String b = v.games().isEmpty() ? "" : v.games().getLast();
            p.text(a.equals(b) ? a : a + " - " + b, x + 4 + cw, ry + 4, cw - 4, fits ? Ui.GREEN : Paint.DIM);
        }
        p.scrollbar(x + w - 2, top, visible * (LINE + 2), first, visible, versions.size());
    }

    private void software(Paint p, int x, int y, int w, int bottom) {
        List<Software> all = List.of(Software.PAPER, Software.PURPUR, Software.FABRIC, Software.VANILLA);
        int bw = (w - 9) / 4;
        for (int i = 0; i < 4; i++) {
            Software s = all.get(i);
            p.button(s.title, null, x + i * (bw + 3), y, bw, 16, software == s ? Ui.GOLD : Paint.EDGE, !busy, () -> games(s));
        }
        p.text(switch (software) {
            case PAPER -> t("Rapid, cu pluginuri. Cel mai folosit.");
            case PURPUR -> t("Ca Paper, cu mai multe setări.");
            case FABRIC -> t("Cu moduri. Unele moduri trebuie puse și la jucători.");
            default -> t("Serverul simplu de la Mojang, fără pluginuri sau moduri.");
        }, x + 2, y + 21, w - 4, Ui.MUTED);
        int top = y + 33;
        List<String> list = games.getOrDefault(software, List.of());
        int cols = Math.max(2, w / 84);
        int cw = (w - 6) / cols;
        int lines = (list.size() + cols - 1) / cols;
        int end = rows(top, bottom, 18, lines);
        for (int i = first * cols; i < Math.min(list.size(), end * cols); i++) {
            String g = list.get(i);
            boolean here = software == info.software() && g.equals(info.game());
            p.button(g, here ? "on" : null, x + i % cols * cw, top + (i / cols - first) * 18, cw - 3, 16, here ? Ui.GREEN : Paint.EDGE, !busy, () -> askSoftware(g));
        }
        p.scrollbar(x + w - 2, top, visible * 18, first, visible, lines);
    }
}
