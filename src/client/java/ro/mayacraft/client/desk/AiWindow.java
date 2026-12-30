package ro.mayacraft.client.desk;

import static ro.mayacraft.client.core.Lang.t;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import ro.mayacraft.client.Host;
import ro.mayacraft.client.core.AiFiles;
import ro.mayacraft.client.core.BillingClient;
import ro.mayacraft.client.core.Lang;
import ro.mayacraft.client.core.PanelClient;
import ro.mayacraft.client.ui.Ui;

/**
 * Asistentul AI al unui server. AI-ul (ales de site) cere foldere si fisiere, iar jocul i le citeste din panel, fara parole.
 * Schimbarile lui sunt doar propuneri: se scriu cand jucatorul apasa Aplica.
 */
final class AiWindow extends Window {
    private static final int MAX_STEPS = 8;
    private static final int MAX_FILES = 10;
    private static final int MAX_LISTED = 200;
    private static final int MAX_TALK = 200_000;
    private static final int LINE = 10;

    private enum Who { ME, AI, NOTE, BAD }

    private record Said(Who who, String text) {}

    /** was, now: cu parolele ascunse; original: exact ce era pe server, null = fisier nou. */
    private record Proposal(String path, String original, AiFiles.Masked was, String now, List<String> diff) {}

    private record Undo(String path, String before, String after) {}

    private record Outcome(BillingClient.Said reply, AiFiles.Reply parsed, String results, List<String> notes, Map<String, Proposal> proposals) {}

    private final Field input = new Field("Scrie ce vrei să schimbe", 1000, null, this::send);
    private final List<BillingClient.Message> talk = new ArrayList<>();
    private final List<Said> lines = new ArrayList<>();
    private final Map<String, Proposal> pending = new LinkedHashMap<>();
    private final List<Undo> done = new ArrayList<>();
    /** Ce a facut jucatorul cu propunerile, spus AI-ului la urmatorul mesaj. */
    private final StringBuilder news = new StringBuilder();
    /** Ce s-a trimis cu ultimul mesaj, pus la loc daca mesajul nu a ajuns. */
    private String sentNews = "";
    private String open;
    private boolean told;
    private boolean thinking;
    private boolean writing;
    private int run;
    private String shown;
    private int scroll;
    private int rows;
    private int visible = 1;

    AiWindow(PanelClient client, PanelClient.Server server) {
        super(client, server, "item/nether_star");
    }

    @Override
    String title() {
        return t("Asistent AI: {0}", server.name());
    }

    @Override
    boolean dirty() {
        return !pending.isEmpty();
    }

    /** Deschis din editor sau din fisiere: AI-ul afla la ce se uita jucatorul. */
    void about(String path) {
        open = path;
        told = false;
        focus(input);
    }

    private void say(Who who, String text) {
        lines.add(new Said(who, text));
        scroll = 0;
    }

    private void send() {
        String s = input.get().strip();
        BillingClient site = Host.site();
        if (s.isEmpty() || thinking || writing || site == null) return;
        input.box.setValue("");
        say(Who.ME, s);
        StringBuilder b = new StringBuilder();
        if (talk.isEmpty()) b.append("[Server: ").append(server.name()).append("]\n");
        if (open != null && !told) b.append("[The player is looking at ").append(open).append("]\n");
        told = true;
        b.append(news);
        sentNews = news.toString();
        news.setLength(0);
        talk.add(new BillingClient.Message(true, b + s));
        thinking = true;
        step(site, ++run, 1);
    }

    private void step(BillingClient site, int mine, int step) {
        trim();
        List<BillingClient.Message> now = List.copyOf(talk);
        Map<String, Proposal> known = new HashMap<>(pending);
        Host.async(() -> {
            BillingClient.Said reply = site.ai(now);
            return work(reply, known);
        }, o -> {
            if (mine != run || closed) return;
            talk.add(new BillingClient.Message(false, o.reply().text()));
            if (!o.parsed().say().isEmpty()) say(Who.AI, o.parsed().say());
            o.notes().forEach(n -> say(Who.NOTE, n));
            pending.putAll(o.proposals());
            if (o.results().isEmpty()) {
                thinking = false;
                if (o.reply().left() < 10) say(Who.NOTE, t("Mai ai {0} răspunsuri AI azi.", o.reply().left()));
                return;
            }
            talk.add(new BillingClient.Message(true, o.results()));
            if (step < MAX_STEPS) {
                step(site, mine, step + 1);
                return;
            }
            // Discutia trebuie sa se termine cu AI-ul, ca jucatorul sa poata continua.
            news.append(talk.removeLast().text()).append('\n');
            thinking = false;
            say(Who.NOTE, t("AI-ul s-a oprit după mai mulți pași. Scrie „continuă” ca să meargă mai departe."));
        }, why -> {
            if (mine != run || closed) return;
            thinking = false;
            if (step > 1) news.insert(0, talk.removeLast().text() + "\n");
            else {
                talk.removeLast();
                if (input.get().isEmpty() && lines.getLast().who() == Who.ME) input.box.setValue(lines.removeLast().text());
                told = false;
                news.insert(0, sentNews);
            }
            say(Who.BAD, Lang.error(why));
        });
    }

    /** O discutie lunga pierde intai fisierele vechi: AI-ul le poate citi din nou. */
    private void trim() {
        int sum = talk.stream().mapToInt(m -> m.text().length()).sum();
        for (int i = 0; i < talk.size() - 1 && sum > MAX_TALK; i++) {
            BillingClient.Message m = talk.get(i);
            if (m.text().length() < 400) continue;
            String small = m.text().substring(0, 200) + "\n[shortened; read the file again if you need it]";
            sum -= m.text().length() - small.length();
            talk.set(i, new BillingClient.Message(m.player(), small));
        }
        while (talk.size() > 50) talk.subList(0, 2).clear();
    }

    /** Pe alt fir: citeste ce a cerut AI-ul si pregateste propunerile. */
    private Outcome work(BillingClient.Said reply, Map<String, Proposal> known) throws IOException, InterruptedException {
        AiFiles.Reply r = AiFiles.parse(reply.text());
        StringBuilder out = new StringBuilder();
        List<String> notes = new ArrayList<>();
        Map<String, Proposal> proposals = new LinkedHashMap<>();
        for (String raw : r.lists().stream().distinct().limit(MAX_FILES).toList()) {
            String p = AiFiles.path(raw);
            out.append("<folder path=\"").append(raw).append("\">\n");
            try {
                if (p == null) throw new PanelClient.PanelException("bad path");
                List<PanelClient.Item> all = client.list(server.id(), p);
                all.stream().limit(MAX_LISTED).forEach(i -> out.append(i.name()).append(i.folder() ? "/" : " " + i.size()).append('\n'));
                if (all.size() > MAX_LISTED) out.append("[and ").append(all.size() - MAX_LISTED).append(" more]\n");
                notes.add(t("S-a uitat în {0}", p));
            } catch (PanelClient.PanelException e) {
                out.append("[error: ").append(e.getMessage()).append("]\n");
            }
            out.append("</folder>\n");
        }
        int room = 150_000;
        for (String raw : r.reads().stream().distinct().limit(MAX_FILES).toList()) {
            String p = AiFiles.path(raw);
            out.append("<file path=\"").append(raw).append("\">\n");
            try {
                if (p == null) throw new PanelClient.PanelException("bad path");
                String s = known.containsKey(p) ? known.get(p).now() : AiFiles.mask(client.read(server.id(), p)).text();
                int max = Math.min(AiFiles.MAX_SHOWN, room);
                if (s.length() > max) {
                    // Dintr-un jurnal conteaza sfarsitul.
                    s = p.contains("/logs/") || p.endsWith(".log") ? "[only the end is shown]\n" + s.substring(s.length() - max) : s.substring(0, max) + "\n[only the beginning is shown; do not use <write> on this file]";
                }
                room -= Math.min(room, s.length());
                out.append(s);
                notes.add(t("A citit {0}", p));
            } catch (PanelClient.PanelException e) {
                out.append("[error: ").append(e.getMessage()).append("]");
            }
            out.append("\n</file>\n");
        }
        for (AiFiles.Change c : r.changes()) {
            String p = AiFiles.path(c.path());
            try {
                if (p == null || p.equals("/")) throw new PanelClient.PanelException("bad path");
                if (!AiFiles.writable(p)) throw new PanelClient.PanelException("only text and config files can be changed");
                Proposal before = proposals.getOrDefault(p, known.get(p));
                String original = before != null ? before.original() : exists(p) ? client.read(server.id(), p) : null;
                AiFiles.Masked was = before != null ? before.was() : AiFiles.mask(original == null ? "" : original);
                if (c.whole() != null && was.text().length() > AiFiles.MAX_SHOWN) throw new PanelClient.PanelException("the file is too large for <write>; use <edit>");
                String now = AiFiles.apply(before != null ? before.now() : original == null ? null : was.text(), c);
                AiFiles.restore(now, was);
                if (original != null && now.equals(was.text())) throw new PanelClient.PanelException("this changes nothing");
                proposals.put(p, new Proposal(p, original, was, now, AiFiles.diff(original == null ? null : was.text(), now)));
            } catch (PanelClient.PanelException | AiFiles.Refused e) {
                out.append("[the change to ").append(c.path()).append(" was not proposed: ").append(e.getMessage()).append("]\n");
            }
        }
        if (r.cut() || reply.cut()) out.append("[your answer was cut off; the last change was lost. Send it again in smaller <edit> pieces]\n");
        if (r.lists().size() > MAX_FILES || r.reads().size() > MAX_FILES) out.append("[only the first ").append(MAX_FILES).append(" were shown]\n");
        return new Outcome(reply, r, out.toString(), notes, proposals);
    }

    private boolean exists(String path) throws IOException, InterruptedException {
        int at = path.lastIndexOf('/');
        String name = path.substring(at + 1);
        String folder = "/";
        // Folderul poate lipsi si el; panelul da eroare, nu o lista goala.
        for (String part : path.substring(1, Math.max(1, at)).split("/")) {
            if (part.isEmpty()) continue;
            if (client.list(server.id(), folder).stream().noneMatch(i -> i.folder() && i.name().equals(part))) return false;
            folder = folder.equals("/") ? "/" + part : folder + "/" + part;
        }
        for (PanelClient.Item i : client.list(server.id(), folder)) {
            if (!i.name().equals(name)) continue;
            if (i.folder()) throw new PanelClient.PanelException("this is a folder");
            return true;
        }
        return false;
    }

    private void apply(List<Proposal> all) {
        if (writing || thinking) return;
        for (Proposal p : all) {
            if (Desk.unsaved(server, p.path())) {
                Desk.toast(t("Salvează sau închide întâi editorul fișierului."), true);
                return;
            }
        }
        writing = true;
        List<Undo> written = java.util.Collections.synchronizedList(new ArrayList<>());
        Host.async(() -> {
            for (Proposal p : all) {
                String now = exists(p.path()) ? client.read(server.id(), p.path()) : null;
                if (!java.util.Objects.equals(now, p.original())) throw new PanelClient.PanelException("Fișierul s-a schimbat pe server între timp. Cere din nou schimbarea.");
                String text;
                try {
                    text = AiFiles.restore(p.now(), p.was());
                } catch (AiFiles.Refused e) {
                    throw new PanelClient.PanelException("Schimbarea nu este bună. Cere-o din nou.");
                }
                client.write(server.id(), p.path(), text);
                written.add(new Undo(p.path(), p.original(), text));
            }
            return true;
        }, ok -> after(written, null), why -> after(written, why));
    }

    private void after(List<Undo> written, String why) {
        writing = false;
        for (Undo u : written) {
            pending.remove(u.path());
            done.add(u);
            news.append("[The player applied your change to ").append(u.path()).append("]\n");
            say(Who.NOTE, t("Scris: {0}", u.path()));
            Desk.reload(server, u.path());
        }
        shown = null;
        if (why != null) say(Who.BAD, Lang.error(why));
        else Desk.toast(t("Gata. Unele schimbări cer repornirea serverului."), false);
    }

    private void reject(Proposal p) {
        pending.remove(p.path());
        news.append("[The player rejected your change to ").append(p.path()).append("]\n");
        say(Who.NOTE, t("Refuzat: {0}", p.path()));
        shown = null;
    }

    private void undo() {
        if (writing || thinking || done.isEmpty()) return;
        Undo u = done.getLast();
        if (Desk.unsaved(server, u.path())) {
            Desk.toast(t("Salvează sau închide întâi editorul fișierului."), true);
            return;
        }
        ask(u.before() == null ? t("Ștergi definitiv {0}?", u.path()) : t("Pui la loc {0} cum era înainte?", u.path()), t("Pune la loc"), () -> {
            writing = true;
            Host.async(() -> {
                if (!exists(u.path()) || !client.read(server.id(), u.path()).equals(u.after())) throw new PanelClient.PanelException("Fișierul s-a schimbat între timp, deci nu îl mai pot pune la loc.");
                int at = u.path().lastIndexOf('/');
                if (u.before() == null) client.delete(server.id(), at == 0 ? "/" : u.path().substring(0, at), u.path().substring(at + 1));
                else client.write(server.id(), u.path(), u.before());
                return true;
            }, ok -> {
                writing = false;
                done.remove(u);
                news.append("[The player undid your change to ").append(u.path()).append("]\n");
                say(Who.NOTE, t("Pus la loc: {0}", u.path()));
                if (u.before() != null) Desk.reload(server, u.path());
            }, why -> {
                writing = false;
                done.remove(u);
                say(Who.BAD, Lang.error(why));
            });
        });
    }

    private void fresh() {
        run++;
        thinking = false;
        talk.clear();
        lines.clear();
        pending.clear();
        news.setLength(0);
        shown = null;
        told = false;
        scroll = 0;
    }

    @Override
    void wheel(int d) {
        // In discutie 0 este jos; in schimbari 0 este sus.
        scroll = Math.clamp(scroll + (shown == null ? d : -d) * 3, 0, Math.max(0, rows - visible));
    }

    @Override
    void body(Paint p, int x, int y, int w, int h) {
        BillingClient site = Host.site();
        BillingClient.Ai ai = Host.ai();
        if (site == null || ai == null) {
            String why = site == null ? t("Asistentul AI merge prin contul tău de pe site. Leagă-l întâi.")
                    : Host.aiKnown() ? t("Asistentul AI nu este pornit pe site sau contul tău nu are voie să îl folosească.") : t("Se citește...");
            int at = y + 14;
            for (var l : p.font.split(Component.literal(why), w - 16)) {
                p.g.text(p.font, l, x + 8, at, Ui.WHITE, false);
                at += LINE;
            }
            if (site == null) p.button("MayaBill", "item/emerald", x + 8, at + 6, 100, 18, Ui.GREEN, true, Desk::billing);
            else Host.refreshAi(false);
            return;
        }
        int bottom = y + h - 20;
        if (!pending.isEmpty()) bottom -= 18 * Math.min(4, pending.size()) + 2;
        int top = y + 18;
        String head = t("Trimite fișierele citite la {0}, fără parolele găsite.", ai.name());
        p.text(shown == null ? head : shown, x + 1, y + 4, w - 42, shown == null ? Paint.DIM : Ui.GOLD);
        if (shown == null && p.over(x, y, w - 42, 14)) p.tip = head;
        if (shown != null) p.tool("back", t("Înapoi la discuție"), x + w - 35, y, 16, true, () -> {
            shown = null;
            scroll = 0;
        });
        else p.tool("item/clock_00", t("Pune la loc ultima schimbare"), x + w - 35, y, 16, !done.isEmpty() && !writing && !thinking, this::undo);
        p.tool("restart", t("Discuție nouă"), x + w - 17, y, 16, !writing, () -> {
            if (pending.isEmpty()) fresh();
            else ask(t("Renunți la schimbările nescrise?"), t("Discuție nouă"), this::fresh);
        });
        p.g.fill(x, top, x + w, bottom, 0xFF08080A);
        visible = Math.max(1, (bottom - top - 4) / LINE);
        Proposal see = shown == null ? null : pending.get(shown);
        if (see != null) changes(p, see, x, top, w);
        else talk(p, x, top, w);
        proposals(p, x, bottom + 2, w);
        int by = y + h - 17;
        int bw = Math.clamp(w / 5, 54, 84);
        input.draw(p, this, x, by, w - bw - 3, 17);
        if (thinking) p.button(t("Oprește"), null, x + w - bw, by, bw, 17, Ui.RED, true, () -> {
            run++;
            thinking = false;
            // Ultimul mesaj ramane fara raspuns: AI-ul il primeste odata cu urmatorul.
            news.insert(0, talk.removeLast().text() + "\n");
            say(Who.NOTE, t("Oprit."));
        });
        else p.button(t("Trimite"), null, x + w - bw, by, bw, 17, Ui.GREEN, !writing && !input.get().isBlank(), this::send);
    }

    private void changes(Paint p, Proposal see, int x, int top, int w) {
        List<String> d = see.diff();
        rows = d.size();
        scroll = Math.clamp(scroll, 0, Math.max(0, rows - visible));
        for (int i = scroll; i < Math.min(rows, scroll + visible); i++) {
            String s = d.get(i);
            int ry = top + 3 + (i - scroll) * LINE;
            char k = s.charAt(0);
            if (k == '+' || k == '-') p.g.fill(x, ry - 1, x + w - 4, ry + LINE - 1, k == '+' ? 0x40208020 : 0x40902020);
            // Semnul paragrafului ar colora textul in loc sa se vada.
            String text = k == '~' ? "..." : (k == ' ' ? "  " : k + " ") + s.substring(1).replace('\u00a7', '&').replace("\t", "  ").replaceAll("[\\p{Cntrl}\\p{Cf}]", "·");
            p.text(text, x + 4, ry, w - 12, k == '+' ? Ui.GREEN : k == '-' ? Ui.RED : Paint.DIM);
            if (p.over(x, ry - 1, w - 4, LINE) && p.font.width(text) > w - 12) p.tip = text.substring(0, Math.min(200, text.length()));
        }
        p.scrollbar(x + w - 2, top, visible * LINE, scroll, visible, rows);
    }

    private void talk(Paint p, int x, int top, int w) {
        record Row(FormattedCharSequence text, int color, int in) {}
        List<Row> all = new ArrayList<>();
        if (lines.isEmpty()) {
            String[] hints = {t("Spune-mi ce vrei la server. De exemplu:"), t("- pune 50 de locuri și MOTD-ul „Bun venit”"), t("- de ce nu pornește serverul? uită-te în loguri"), t("- fă un mesaj de intrare în configurația de chat"), "",
                    t("AI-ul poate greși. Vezi fiecare schimbare înainte să apeși Aplică.")};
            for (String s : hints) for (var l : p.font.split(Component.literal(s.isEmpty() ? " " : s), w - 14)) all.add(new Row(l, Ui.MUTED, 0));
        }
        for (Said s : lines) {
            int in = s.who() == Who.ME ? 24 : 0;
            int color = switch (s.who()) {
                case ME -> Ui.GOLD;
                case AI -> Ui.WHITE;
                case NOTE -> Paint.DIM;
                case BAD -> Ui.RED;
            };
            String clean = s.text().replace("\r", "").replace('\u00a7', '&').replace("\t", "  ").replaceAll("[\\p{Cntrl}\\p{Cf}&&[^\\n]]", "");
            for (var l : p.font.split(Component.literal(clean), w - 14 - in)) all.add(new Row(l, color, in));
            if (s.who() == Who.ME || s.who() == Who.AI) all.add(new Row(FormattedCharSequence.EMPTY, 0, 0));
        }
        if (thinking || writing) all.add(new Row(FormattedCharSequence.forward((writing ? t("Se scrie") : t("AI-ul lucrează")) + ".".repeat((int) (System.currentTimeMillis() / 400 % 4)), net.minecraft.network.chat.Style.EMPTY), Ui.GOLD, 0));
        rows = all.size();
        scroll = Math.clamp(scroll, 0, Math.max(0, rows - visible));
        int from = Math.max(0, rows - visible - scroll);
        for (int i = from; i < Math.min(rows, from + visible); i++) p.g.text(p.font, all.get(i).text(), x + 5 + all.get(i).in(), top + 3 + (i - from) * LINE, all.get(i).color(), false);
        p.scrollbar(x + w - 2, top, visible * LINE, from, visible, rows);
    }

    private void proposals(Paint p, int x, int y, int w) {
        List<Proposal> all = List.copyOf(pending.values());
        int bw = Math.clamp((w - 60) / 5, 44, 76);
        boolean can = !writing && !thinking;
        for (int i = 0; i < Math.min(4, all.size()); i++) {
            Proposal c = all.get(i);
            int ry = y + i * 18;
            boolean more = i == 3 && all.size() > 4;
            p.g.fill(x, ry, x + w, ry + 17, c.path().equals(shown) ? 0x40FFCE6E : 0x18FFFFFF);
            p.button(t("Aplică"), t("Aplică") + " " + c.path(), null, x + w - bw, ry + 1, bw, 15, Ui.GREEN, can, () -> apply(List.of(c)));
            p.button(t("Refuză"), t("Refuză") + " " + c.path(), null, x + w - 2 * bw - 2, ry + 1, bw, 15, Paint.EDGE, can, () -> reject(c));
            p.button(t("Vezi"), t("Vezi") + " " + c.path(), null, x + w - 3 * bw - 4, ry + 1, bw, 15, Paint.BLUE, true, () -> {
                shown = c.path();
                scroll = 0;
            });
            String name = (c.original() == null ? t("Nou: {0}", c.path()) : c.path()) + (more ? "  (+" + (all.size() - 4) + ")" : "");
            p.g.text(p.font, PanelTexts.end(p.font, name, w - 3 * bw - 12), x + 4, ry + 5, Ui.WHITE, false);
            if (p.over(x, ry, w - 3 * bw - 8, 17)) p.tip = name;
        }
    }
}
