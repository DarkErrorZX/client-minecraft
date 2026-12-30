package ro.mayacraft.client.desk;

import static ro.mayacraft.client.core.Lang.t;

import java.io.IOException;
import java.net.URI;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.network.chat.Component;
import ro.mayacraft.client.Host;
import ro.mayacraft.client.MayaCraftClient;
import ro.mayacraft.client.PanelStore;
import ro.mayacraft.client.core.BillingClient;
import ro.mayacraft.client.core.Lang;
import ro.mayacraft.client.core.PanelClient;
import ro.mayacraft.client.ui.Ui;

/** Contul de pe site: servere, facturi, magazin si adresa serverului. Parola si plata cu cardul raman in browser. */
final class BillingWindow extends Window {
    private enum Tab { SERVERS, INVOICES, SHOP }

    private static final int ROW = 26;
    private static final int PLAN = 48;
    private static final long REFRESH_MS = 45_000;
    private final Field site = new Field("Adresa site-ului", 200, null, this::connect);
    private final Field name = new Field("numele serverului", 32, null, this::rename);
    private final Field key = new Field("Lipește cheia API", 100, null, this::useKey);
    private BillingClient billing;
    private BillingClient.Start start;
    private BillingClient.Account account;
    private Tab tab = Tab.SERVERS;
    private List<BillingClient.Service> services = List.of();
    private List<BillingClient.Invoice> invoices = List.of();
    private List<BillingClient.Product> products = List.of();
    /** Durata aleasa in magazin, in luni. */
    private int months = 1;
    /** Serverul caruia i se schimba adresa; null = listele obisnuite. */
    private BillingClient.Service moving;
    private BillingClient.Address address;
    private int domain;
    private String message = "";
    private int reads;
    private boolean busy;
    private long last;
    private int first;
    private int visible = 1;

    BillingWindow() {
        super(null, null, "item/emerald");
        PanelStore.Login saved = PanelStore.load(PanelStore.BILLING);
        site.box.setValue(saved != null ? saved.url() : MayaCraftClient.setting("billing"));
        if (saved == null) return;
        try {
            billing = new BillingClient(saved.url(), saved.key());
            refresh(false);
        } catch (IOException e) {
            message = e.getMessage();
        }
    }

    @Override
    String title() {
        return account == null ? "MayaBill" : "MayaBill: " + account.site();
    }

    /** Daca jocul a fost deconectat de pe site, ramane formularul, cu motivul. */
    private <T> void send(Host.Job<T> job, Consumer<T> done, Consumer<String> failed) {
        BillingClient used = billing;
        boolean[] unlinked = {false};
        Host.async(() -> {
            try {
                return job.run();
            } catch (BillingClient.Unlinked e) {
                unlinked[0] = true;
                throw e;
            }
        }, v -> {
            if (!closed && billing == used) done.accept(v);
        }, why -> {
            if (closed || billing != used) return;
            if (unlinked[0]) {
                forget();
                message = why;
            } else {
                failed.accept(why);
            }
        });
    }

    private <T> void read(boolean quiet, Host.Job<T> job, Consumer<T> done) {
        int mine = ++reads;
        last = System.currentTimeMillis();
        if (!quiet) message = "Se citește...";
        send(job, v -> {
            if (mine != reads) return;
            if (!quiet) message = "";
            done.accept(v);
        }, why -> {
            if (mine == reads) message = why;
        });
    }

    private <T> void work(Host.Job<T> job, Consumer<T> done) {
        if (busy) return;
        busy = true;
        reads++;
        message = "Se lucrează...";
        send(job, v -> {
            busy = false;
            message = "";
            done.accept(v);
        }, why -> {
            busy = false;
            message = why;
            Desk.toast(Lang.error(why), true);
        });
    }

    private record State(BillingClient.Account account, List<BillingClient.Service> services, List<BillingClient.Invoice> invoices, List<BillingClient.Product> products) {}

    private void refresh(boolean quiet) {
        BillingClient c = billing;
        Tab now = tab;
        read(quiet, () -> {
            BillingClient.Account a = c.account();
            return new State(a, now == Tab.SERVERS ? c.services() : null, now == Tab.INVOICES ? c.invoices() : null, now == Tab.SHOP && a.shop() ? c.shop() : null);
        }, s -> {
            account = s.account();
            if (s.services() != null) services = s.services();
            if (s.invoices() != null) invoices = s.invoices();
            if (s.products() != null) products = s.products();
            if (!quiet && (now == Tab.SERVERS && services.isEmpty() || now == Tab.SHOP && products.isEmpty())) message = "Nu este nimic aici.";
            if (!quiet && now == Tab.INVOICES && invoices.isEmpty()) message = "Nu ai nimic de plătit.";
        });
    }

    private void show(Tab to) {
        tab = to;
        moving = null;
        first = 0;
        refresh(false);
    }

    private static void open(URI page) {
        Minecraft mc = Minecraft.getInstance();
        ConfirmLinkScreen.confirmLinkNow(mc.gui.screen(), page);
    }

    private void connect() {
        if (busy || start != null) return;
        BillingClient c;
        try {
            c = new BillingClient(site.get(), "");
        } catch (IOException e) {
            message = e.getMessage();
            return;
        }
        String computer = Minecraft.getInstance().getUser().getName() + " - " + System.getProperty("os.name");
        work(() -> c.start(computer), s -> {
            start = s;
            wait(c, s);
            open(s.page());
        });
    }

    /** Cheia facuta de om pe site: fara browser si fara cod. */
    private void useKey() {
        if (busy) return;
        String k = key.get().strip();
        if (!k.matches("mck_[0-9a-f]{64}")) {
            message = "Cheia începe cu mck_ și se face pe site, la Client Minecraft.";
            return;
        }
        BillingClient c;
        try {
            c = new BillingClient(site.get(), k);
        } catch (IOException e) {
            message = e.getMessage();
            return;
        }
        busy = true;
        message = "Se lucrează...";
        Host.async(c::account, a -> {
            if (closed) return;
            busy = false;
            key.box.setValue("");
            linked(c.url(), k);
        }, why -> {
            busy = false;
            message = why;
        });
    }

    private void wait(BillingClient c, BillingClient.Start s) {
        long until = System.currentTimeMillis() + s.seconds() * 1000L;
        Host.async(() -> {
            int misses = 0;
            while (start == s && !closed && System.currentTimeMillis() < until) {
                Thread.sleep(s.interval() * 1000L);
                if (start != s || closed) break;
                try {
                    BillingClient.Answer a = c.poll(s);
                    if (!a.state().equals("pending")) return a;
                    misses = 0;
                } catch (IOException e) {
                    // O intrerupere scurta de retea nu pierde codul.
                    if (++misses > 5) throw e;
                }
            }
            return new BillingClient.Answer("expired", "");
        }, a -> {
            if (start != s || closed) return;
            start = null;
            if (a.state().equals("ok")) linked(c.url(), a.token());
            else message = a.state().equals("denied") ? "Ai refuzat legarea pe site." : "Codul a expirat. Încearcă din nou.";
        }, why -> {
            if (start != s || closed) return;
            start = null;
            message = why;
        });
    }

    private void linked(String url, String token) {
        try {
            billing = new BillingClient(url, token);
            site.box.setValue(url);
            Host.site(billing);
            PanelStore.save(PanelStore.BILLING, new PanelStore.Login(url, token));
        } catch (IOException e) {
            Desk.toast(t("Conectat, dar nu am putut salva datele."), true);
        }
        focus(null);
        show(Tab.SERVERS);
    }

    private void forget() {
        try {
            PanelStore.clear(PanelStore.BILLING);
        } catch (IOException e) {
            Desk.toast(t("Nu am putut șterge datele salvate."), true);
        }
        billing = null;
        Host.site(null);
        account = null;
        moving = null;
        busy = false;
        reads++;
        services = List.of();
        invoices = List.of();
        products = List.of();
        message = "";
    }

    private void logout() {
        BillingClient c = billing;
        ask(t("Deconectezi contul de pe site din joc?"), t("Deconectează"), () -> {
            // Si cheia de pe site se sterge; daca nu merge, se poate revoca din pagina contului.
            Host.async(() -> {
                c.logout();
                return true;
            }, ok -> { }, why -> Desk.toast(t("Site-ul nu a răspuns. Deconectează jocul și din contul de pe site."), true));
            forget();
        });
    }

    private void power(BillingClient.Service s, boolean on) {
        BillingClient c = billing;
        Runnable go = () -> work(() -> {
            c.power(s.id(), on ? "start" : "stop");
            return true;
        }, ok -> {
            Desk.toast(on ? t("{0}: pornește", s.shown()) : t("{0}: se oprește", s.shown()), false);
            Host.siteSoon();
        });
        if (on) go.run();
        else ask(t("Oprești {0}? Jucătorii vor fi deconectați.", s.shown()), t("Oprește"), go);
    }

    private static String state(BillingClient.Live l) {
        return switch (l.state()) {
            case "running" -> t("Pornit") + (l.online() >= 0 ? " " + l.online() + "/" + l.max() : "");
            case "starting" -> t("Pornește...");
            case "stopping" -> t("Se oprește...");
            default -> t("Oprit");
        };
    }

    private void renew(BillingClient.Service s) {
        BillingClient c = billing;
        work(() -> c.renew(s.id()), this::askPay);
    }

    private void askPay(BillingClient.Invoice i) {
        if (i.credit()) ask(t("Plătești {0} din credit pentru factura {1}?", i.left(), i.number()), t("Plătește"), () -> pay(i));
        else ask(t("Factura {0} este de {1}. O deschid pe site, ca să o plătești?", i.number(), i.left()), t("Deschide"), () -> open(i.page()));
    }

    private void pay(BillingClient.Invoice i) {
        BillingClient c = billing;
        work(() -> c.pay(i.id()), p -> {
            Desk.toast(p.paid() ? t("Factura {0} este plătită.", i.number()) : t("Creditul a fost folosit, dar factura nu este plătită complet."), !p.paid());
            refresh(false);
        });
    }

    private void address(BillingClient.Service s) {
        BillingClient c = billing;
        read(false, () -> c.address(s.id()), a -> {
            moving = s;
            address = a;
            domain = a.domain();
            first = 0;
            String end = domainName();
            name.box.setValue(!end.isEmpty() && a.name().endsWith("." + end) ? a.name().substring(0, a.name().length() - end.length() - 1) : "");
        });
    }

    private String domainName() {
        return address.domains().stream().filter(d -> d.id() == domain).map(BillingClient.Domain::name).findFirst().orElse("");
    }

    private void nextDomain() {
        List<BillingClient.Domain> all = address.domains();
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i).id() == domain) {
                domain = all.get((i + 1) % all.size()).id();
                return;
            }
        }
    }

    private void rename() {
        if (moving == null || !address.nameLeft()) return;
        String wanted = name.get().strip().toLowerCase(java.util.Locale.ROOT);
        if (!wanted.matches("[a-z0-9](?:[a-z0-9-]{0,30}[a-z0-9])")) {
            message = "Numele: 2-32 de litere mici, cifre sau cratimă.";
            return;
        }
        BillingClient c = billing;
        BillingClient.Service s = moving;
        int d = domain;
        String full = wanted + "." + domainName();
        ask(address.name().isEmpty() ? t("Pui serverului adresa {0}?", full) : t("Schimbi {0} în {1}? Numele vechi nu va mai merge.", address.name(), full), t("Schimbă"), () -> work(() -> c.rename(s.id(), wanted, d), now -> {
            Desk.toast(t("Adresa nouă: {0}. Poate dura 1-2 minute.", now), false);
            address(s);
        }));
    }

    private void move(BillingClient.Free to) {
        BillingClient c = billing;
        BillingClient.Service s = moving;
        String question = t("Muți {0} pe {1}? Adresa veche nu va mai merge și serverul trebuie repornit.", s.label().isEmpty() ? s.name() : s.label(), to.address());
        if (address.name().isEmpty()) question += " " + t("Jucătorii trebuie să folosească adresa nouă.");
        ask(question, t("Schimbă"), () -> work(() -> c.move(s.id(), to.id()), m -> {
            Host.refreshNow();
            Desk.toast(t("Adresa nouă: {0}", m.address()), false);
            if (!m.named()) Desk.toast(t("Numele serverului nu s-a mutat. Salvează-l din nou."), true);
            address(s);
            Host.servers().stream().filter(k -> k.id().equals(m.panel())).findFirst().ifPresentOrElse(k -> {
                if (Host.offline(k)) return;
                ask(t("Adresa nouă: {0}. Repornești serverul acum?", m.address()), t("Repornește"), () -> Desk.power(k, PanelClient.Power.RESTART));
            }, () -> Desk.toast(t("Repornește serverul ca să meargă adresa nouă."), false));
        }));
    }

    @Override
    void wheel(int d) {
        first = Math.max(0, first - d);
    }

    @Override
    void body(Paint p, int x, int y, int w, int h) {
        if (billing == null) {
            if (start == null) form(p, x, y, w, h);
            else code(p, x, y, w, h);
            return;
        }
        Host.refreshSite();
        if (moving == null && !busy && System.currentTimeMillis() - last > REFRESH_MS) refresh(true);
        int bw = Math.min(100, (w - 48) / 3);
        tab(p, Tab.SERVERS, t("Serverele mele"), x, y, bw);
        tab(p, Tab.INVOICES, account == null || account.unpaid() == 0 ? t("Facturi") : t("Facturi ({0})", account.unpaid()), x + bw + 2, y, bw);
        if (account == null || account.shop()) tab(p, Tab.SHOP, t("Magazin"), x + 2 * (bw + 2), y, bw);
        p.tool("restart", t("Citește din nou"), x + w - 34, y, 16, !busy, () -> {
            if (moving == null) refresh(false);
            else address(moving);
        });
        p.tool("quit", t("Deconectează"), x + w - 16, y, 16, !busy, this::logout);
        int top = y + 20;
        int bottom = y + h - 12;
        if (moving != null) address(p, x, top, w, bottom);
        else switch (tab) {
            case SERVERS -> servers(p, x, top, w, bottom);
            case INVOICES -> invoices(p, x, top, w, bottom);
            case SHOP -> shop(p, x, top, w, bottom);
        }
        String credit = account == null || account.credit().isEmpty() ? "" : t("Credit: {0}", account.credit());
        p.g.text(p.font, credit, x + w - p.font.width(credit), y + h - 8, Ui.GREEN, false);
        p.text(Lang.error(message), x + 1, y + h - 8, w - p.font.width(credit) - 8, busy ? Ui.GOLD : Paint.DIM);
        if (!Lang.error(message).equals(Ui.fit(p.font, Lang.error(message), w - p.font.width(credit) - 8)) && p.over(x, y + h - 10, w, 10)) p.tip = Lang.error(message);
    }

    private int paragraph(Paint p, String text, int x, int y, int w, int color) {
        for (var line : p.font.split(Component.literal(text), w)) {
            p.g.text(p.font, line, x, y, color, false);
            y += 10;
        }
        return y;
    }

    private void form(Paint p, int x, int y, int w, int h) {
        int fw = Math.min(320, w - 8);
        int fx = x + (w - fw) / 2;
        int at = y + Math.max(2, (h - 160) / 2);
        at = paragraph(p, t("Leagă contul de pe site: vezi serverele și facturile, cumperi, reînnoiești și schimbi adresa serverului."), fx, at, fw, Ui.WHITE) + 6;
        site.draw(p, this, fx, at, fw, 18);
        p.button(t("Conectează"), "item/emerald", fx, at + 22, fw, 20, Ui.GREEN, !busy, this::connect);
        at = paragraph(p, t("Se deschide browserul și confirmi un cod. Parola nu se scrie niciodată în joc."), fx, at + 48, fw, Ui.MUTED) + 4;
        int kw = Math.min(110, fw / 3);
        key.draw(p, this, fx, at, fw - kw - 4, 18);
        p.button(t("Folosește cheia"), null, fx + fw - kw, at, kw, 18, Paint.BLUE, !busy, this::useKey);
        at += 23;
        paragraph(p, Lang.error(message), fx, at, fw, busy ? Ui.GOLD : Ui.RED);
    }

    private void code(Paint p, int x, int y, int w, int h) {
        int at = y + Math.max(2, (h - 110) / 2);
        p.g.centeredText(p.font, Ui.fit(p.font, t("Confirmă pe site codul ăsta:"), w), x + w / 2, at, Ui.WHITE);
        p.g.pose().pushMatrix();
        p.g.pose().translate(x + w / 2f, at + 16);
        p.g.pose().scale(3, 3);
        p.g.centeredText(p.font, start.code(), 0, 0, Ui.GOLD);
        p.g.pose().popMatrix();
        p.g.centeredText(p.font, Ui.fit(p.font, t("Apoi întoarce-te aici. Se conectează singur."), w), x + w / 2, at + 50, Ui.MUTED);
        int bw = Math.min(150, (w - 6) / 2);
        URI page = start.page();
        p.button(t("Renunță"), null, x + w / 2 - bw - 2, at + 68, bw, 18, Paint.EDGE, true, () -> start = null);
        p.button(t("Deschide pagina"), null, x + w / 2 + 2, at + 68, bw, 18, Ui.GREEN, true, () -> open(page));
    }

    private void tab(Paint p, Tab which, String text, int x, int y, int w) {
        p.button(text, null, x, y, w, 16, tab == which ? Ui.GREEN : Paint.EDGE, !busy, () -> show(which));
    }

    private int rows(int top, int bottom, int size, int count) {
        visible = Math.max(1, (bottom - top - 2) / size);
        first = Math.clamp(first, 0, Math.max(0, count - visible));
        return Math.min(count, first + visible);
    }

    private static void row(Paint p, int x, int y, int w, int h, int i) {
        p.g.fill(x, y, x + w - 4, y + h - 1, p.over(x, y, w - 4, h - 1) ? 0x30FFFFFF : i % 2 == 0 ? 0x10FFFFFF : 0);
    }

    /** AAAA-LL-ZZ -> ZZ.LL.AAAA */
    private static String date(String iso) {
        return iso.length() == 10 ? iso.substring(8) + "." + iso.substring(5, 7) + "." + iso.substring(0, 4) : iso;
    }

    private static String period(int months) {
        if (months <= 0) return t("o singură dată");
        if (months == 1) return t("1 lună");
        if (months == 12) return t("1 an");
        return months % 12 == 0 ? t("{0} ani", months / 12) : t("{0} luni", months);
    }

    private static String price(String price, int months) {
        return price.isEmpty() ? t("Gratuit") : price + " / " + period(months);
    }

    private static String status(String s) {
        return switch (s) {
            case "Active" -> t("Activ");
            case "Suspended" -> t("Suspendat");
            default -> t("În așteptare");
        };
    }

    private void servers(Paint p, int x, int top, int w, int bottom) {
        int end = rows(top, bottom, ROW, services.size());
        int bw = Math.clamp((w - 40) / 5, 34, 76);
        for (int i = first; i < end; i++) {
            BillingClient.Service s = services.get(i);
            int ry = top + (i - first) * ROW;
            row(p, x, ry, w, ROW, i);
            String title = s.label().isEmpty() ? s.name() : s.name() + " (" + s.label() + ")";
            int right = x + w - 7;
            p.tool("social_domain", t("Deschide pe site: {0}", title), right - 17, ry + 4, 17, true, () -> open(s.page()));
            p.button(t("Reînnoiește"), t("Reînnoiește") + " " + title, null, right - 20 - bw, ry + 4, bw, 17, Ui.GREEN, !busy && s.renew(), () -> renew(s));
            p.button(t("Adresa"), t("Adresa") + " " + title, null, right - 23 - 2 * bw, ry + 4, bw, 17, Paint.BLUE, !busy && s.address(), () -> address(s));
            BillingClient.Live live = s.live() ? Host.live(s.id()) : null;
            boolean off = live != null && live.state().equals("offline");
            if (live != null && s.power()) {
                p.tool(off ? "power_on" : "power_off", off ? t("Pornește {0}", title) : t("Oprește {0}", title), right - 43 - 2 * bw, ry + 4, 17, !busy && (off || live.state().equals("running")), () -> power(s, off));
            }
            int room = w - 2 * bw - 58;
            p.text(title, x + 4, ry + 3, room, Ui.WHITE);
            String info = live != null ? state(live) : status(s.status());
            if (!s.due().isEmpty()) info += "  " + t("până la {0}", date(s.due()));
            info += "  " + price(s.price(), s.months());
            p.text(info, x + 4, ry + 14, room, s.status().equals("Active") ? off ? Paint.DIM : Ui.GREEN : s.status().equals("Suspended") ? Ui.RED : Ui.GOLD);
        }
        p.scrollbar(x + w - 2, top, visible * ROW, first, visible, services.size());
    }

    private void invoices(Paint p, int x, int top, int w, int bottom) {
        int end = rows(top, bottom, ROW, invoices.size());
        int bw = Math.clamp((w - 40) / 5, 40, 80);
        for (int i = first; i < end; i++) {
            BillingClient.Invoice v = invoices.get(i);
            int ry = top + (i - first) * ROW;
            row(p, x, ry, w, ROW, i);
            int right = x + w - 7;
            p.button(t("Plătește"), t("Plătește") + " " + v.number(), null, right - bw, ry + 4, bw, 17, Ui.GREEN, !busy, () -> open(v.page()));
            if (v.credit()) p.button(t("Din credit"), t("Din credit") + " " + v.number(), null, right - 2 * bw - 3, ry + 4, bw, 17, Ui.GOLD, !busy, () -> askPay(v));
            int room = w - (v.credit() ? 2 : 1) * (bw + 3) - 16;
            p.text(v.number() + "  " + v.left() + (v.due().isEmpty() ? "" : "  " + t("până la {0}", date(v.due()))), x + 4, ry + 3, room, Ui.WHITE);
            p.text(v.text(), x + 4, ry + 14, room, Ui.MUTED);
        }
        p.scrollbar(x + w - 2, top, visible * ROW, first, visible, invoices.size());
    }

    private void shop(Paint p, int x, int y, int w, int bottom) {
        List<Integer> spans = products.stream().flatMap(k -> k.cycles().stream()).filter(c -> c.months() > 0).map(BillingClient.Cycle::months).distinct().sorted().toList();
        int top = y;
        if (spans.size() > 1) {
            int bw = Math.min(70, (w - 4) / spans.size() - 2);
            for (int i = 0; i < spans.size(); i++) {
                int m = spans.get(i);
                p.button(period(m), null, x + i * (bw + 2), y, bw, 14, months == m ? Ui.GOLD : Paint.EDGE, true, () -> months = m);
            }
            top += 18;
        }
        int end = rows(top, bottom, PLAN, products.size());
        for (int i = first; i < end; i++) {
            BillingClient.Product k = products.get(i);
            BillingClient.Cycle c = k.cycles().stream().filter(o -> o.months() == months).findFirst().orElse(k.cycles().getFirst());
            int ry = top + (i - first) * PLAN;
            row(p, x, ry, w, PLAN, i);
            int bw = Math.min(96, w / 3);
            int right = x + w - 7;
            String cost = price(c.price(), c.months());
            // Fara optiuni pretul este exact; cu optiuni este doar cel de pornire.
            if (k.options() && !c.price().isEmpty()) cost = t("de la {0}", cost);
            boolean can = k.stock() && !k.limit();
            String text = !k.stock() ? t("Stoc epuizat") : k.limit() ? t("Îl ai deja") : t("Cumpără");
            p.button(text, text + " " + k.name(), null, right - bw, ry + 24, bw, 18, Ui.GREEN, can, () -> ask(t("Deschid comanda pentru {0} pe site? Acolo alegi opțiunile și plătești.", k.name()), t("Deschide"), () -> open(k.page(c))));
            int cw = Math.min(p.font.width(cost), w / 2);
            p.text(cost, right - cw, ry + 5, cw, Ui.GOLD);
            p.text(k.name(), x + 4, ry + 5, w - cw - 20, Ui.WHITE);
            List<String> lines = k.lines();
            int room = w - bw - 20;
            for (int n = 0; n < Math.min(3, lines.size()); n++) {
                // Al treilea rand strange tot ce a ramas.
                String line = n == 2 ? String.join(", ", lines.subList(2, lines.size())) : lines.get(n);
                p.text(line, x + 4, ry + 16 + n * 10, room, Ui.MUTED);
            }
            if (!c.setup().isEmpty()) p.text(t("Instalare: {0}", c.setup()), x + w / 2, ry + 15, w / 2 - 8, Paint.DIM);
        }
        p.scrollbar(x + w - 2, top, visible * PLAN, first, visible, products.size());
    }

    private void address(Paint p, int x, int y, int w, int bottom) {
        p.tool("back", t("Înapoi"), x, y, 16, !busy, () -> {
            moving = null;
            message = "";
            first = 0;
        });
        String title = moving.label().isEmpty() ? moving.name() : moving.label();
        if (!address.now().isEmpty()) title += "  " + t("acum: {0}", address.now());
        p.text(title, x + 21, y + 4, w - 24, Ui.GOLD);
        int at = y + 22;
        if (!address.domains().isEmpty()) {
            String end = "." + domainName();
            int save = Math.min(60, w / 5);
            int dw = Math.min(p.font.width(end) + 14, w / 2 - 20);
            int fw = w - dw - save - 8;
            name.draw(p, this, x, at, fw, 16);
            p.button(end, t("Alt domeniu"), null, x + fw + 2, at, dw, 16, Paint.EDGE, address.domains().size() > 1, this::nextDomain);
            p.button(t("Salvează"), null, x + w - save, at, save, 16, Ui.GREEN, !busy && address.nameLeft(), this::rename);
            at += 20;
            if (!address.nameLeft()) {
                p.text(t("Ai schimbat numele de prea multe ori azi. Încearcă mâine."), x + 2, at, w - 4, Paint.DIM);
                at += 11;
            }
        }
        boolean can = address.ipLeft() && !address.free().isEmpty();
        p.text(can ? t("Alege altă adresă IP:port") : t("IP-ul nu se poate schimba acum."), x + 2, at + 2, w - 4, can ? Ui.WHITE : Paint.DIM);
        if (!can) return;
        int top = at + 14;
        List<BillingClient.Free> free = address.free();
        int cols = Math.max(1, w / 170);
        int cw = (w - 6) / cols;
        int lines = (free.size() + cols - 1) / cols;
        int end = rows(top, bottom, 18, lines);
        for (int i = first * cols; i < Math.min(free.size(), end * cols); i++) {
            BillingClient.Free f = free.get(i);
            p.button(f.address(), null, x + i % cols * cw, top + (i / cols - first) * 18, cw - 3, 16, f.same() ? Paint.EDGE : Paint.BLUE, !busy, () -> move(f));
        }
        p.scrollbar(x + w - 2, top, visible * 18, first, visible, lines);
    }
}
