package ro.mayacraft.client.desk;

import static ro.mayacraft.client.core.Lang.t;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.input.KeyEvent;
import ro.mayacraft.client.Host;
import ro.mayacraft.client.core.Lang;
import ro.mayacraft.client.core.PanelClient;
import ro.mayacraft.client.ui.Ui;

/** Fisierele serverului, direct din panel. */
final class FilesWindow extends Window {
    private static final int ROW = 14;
    private static final int MAX_EDIT = 512 * 1024;
    private final Field search = new Field("Caută în folder", 100, s -> first = 0, null);
    private String folder = "/";
    private List<PanelClient.Item> items = List.of();
    private String selected = "";
    private String message = "";
    private boolean busy;
    private int first;
    private int visible = 1;

    FilesWindow(PanelClient client, PanelClient.Server server) {
        super(client, server, "folder");
        go("/");
    }

    @Override
    String title() {
        return t("Fișiere: {0}", server.name());
    }

    private String path(String name) {
        return folder.equals("/") ? "/" + name : folder + "/" + name;
    }

    private void go(String to) {
        if (busy) return;
        busy = true;
        message = "Se citește...";
        Host.async(() -> client.list(server.id(), to), list -> {
            busy = false;
            message = list.isEmpty() ? "Folder gol." : "";
            if (!to.equals(folder)) {
                first = 0;
                selected = "";
                search.box.setValue("");
            }
            folder = to;
            items = list;
        }, why -> {
            busy = false;
            message = why;
        });
    }

    private void up() {
        if (!folder.equals("/")) go(folder.lastIndexOf('/') == 0 ? "/" : folder.substring(0, folder.lastIndexOf('/')));
    }

    /** Face schimbarea in panel, apoi citeste folderul din nou. */
    private void change(String done, Host.Job<Boolean> job) {
        if (busy) return;
        busy = true;
        Host.async(job, ok -> {
            busy = false;
            Desk.toast(done, false);
            go(folder);
        }, why -> {
            busy = false;
            Desk.toast(Lang.error(why), true);
        });
    }

    private boolean free(String name) {
        if (name.isEmpty() || name.contains("/") || name.contains("\\") || name.equals(".") || name.equals("..")) {
            Desk.toast(t("Numele nu este bun."), true);
            return false;
        }
        if (items.stream().anyMatch(i -> i.name().equals(name))) {
            Desk.toast(t("Există deja ceva cu numele ăsta."), true);
            return false;
        }
        return true;
    }

    /** Panelul ghiceste tipul dupa continut si greseste la unele configuratii; citirea refuza oricum ce nu este text. */
    private static boolean text(PanelClient.Item i) {
        return i.editable() || !i.folder() && i.name().toLowerCase(Locale.ROOT).matches(".*\\.(ya?ml|json5?|properties|txt|log|conf|cfg|ini|toml|sk|sh|bat|js|ts|py|lua|php|css|html|xml|lang|mcmeta|mcfunction|md|csv|sql|env)");
    }

    private void open(PanelClient.Item i) {
        if (i.folder()) go(path(i.name()));
        else if (!text(i)) Desk.toast(t("Fișierul nu este text."), true);
        else if (i.size() > MAX_EDIT) Desk.toast(t("Fișierul e prea mare pentru editor."), true);
        else Desk.edit(server, path(i.name()));
    }

    private void rename(PanelClient.Item i) {
        if (Desk.editing(server, path(i.name()))) {
            Desk.toast(t("Închide întâi editorul fișierului."), true);
            return;
        }
        String in = folder;
        prompt(t("Nume nou"), t("Redenumește"), i.name(), to -> {
            if (!to.equals(i.name()) && free(to)) change(t("Redenumit"), () -> {
                client.rename(server.id(), in, i.name(), to);
                return true;
            });
        });
    }

    private void delete(PanelClient.Item i) {
        String in = folder;
        ask(i.folder() ? t("Ștergi definitiv folderul {0} cu tot ce are în el?", i.title()) : t("Ștergi definitiv {0}?", i.title()), t("Șterge"), () -> change(t("Șters: {0}", i.title()), () -> {
            client.delete(server.id(), in, i.name());
            return true;
        }));
    }

    private void create(boolean dir) {
        String in = folder;
        prompt(dir ? t("Numele folderului") : t("Numele fișierului"), t("Creează"), "", name -> {
            if (free(name)) change(t("Creat: {0}", name), () -> {
                if (dir) client.createFolder(server.id(), in, name);
                else client.write(server.id(), path(in, name), "");
                return true;
            });
        });
    }

    private static String path(String in, String name) {
        return in.equals("/") ? "/" + name : in + "/" + name;
    }

    private List<PanelClient.Item> shown() {
        String s = search.get().strip().toLowerCase(Locale.ROOT);
        return s.isEmpty() ? items : items.stream().filter(i -> i.name().toLowerCase(Locale.ROOT).contains(s)).toList();
    }

    @Override
    void wheel(int d) {
        first = Math.clamp(first - d * 3, 0, Math.max(0, shown().size() - visible));
    }

    @Override
    boolean key(KeyEvent e) {
        if (typing()) return false;
        PanelClient.Item i = items.stream().filter(k -> k.name().equals(selected)).findFirst().orElse(null);
        if (e.key() == InputConstants.KEY_BACKSPACE) up();
        else if (e.key() == InputConstants.KEY_F5) go(folder);
        else if (i != null && (e.key() == InputConstants.KEY_RETURN || e.key() == InputConstants.KEY_NUMPADENTER)) open(i);
        else if (i != null && e.key() == InputConstants.KEY_DELETE) delete(i);
        else return false;
        return true;
    }

    private static String size(long b) {
        return b < 1024 ? b + " B" : b < 1048576 ? String.format(Locale.ROOT, "%.1f KB", b / 1024.0) : b < 1073741824 ? String.format(Locale.ROOT, "%.1f MB", b / 1048576.0)
                : String.format(Locale.ROOT, "%.1f GB", b / 1073741824.0);
    }

    @Override
    void body(Paint p, int x, int y, int w, int h) {
        p.tool("up", t("Folderul de sus"), x, y, 18, !folder.equals("/"), this::up);
        p.tool("restart", t("Reîncarcă"), x + 19, y, 18, true, () -> go(folder));
        p.tool("file_add", t("Fișier nou"), x + 38, y, 18, true, () -> create(false));
        p.tool("folder_add", t("Folder nou"), x + 57, y, 18, true, () -> create(true));
        p.tool("item/nether_star", t("Asistent AI"), x + 76, y, 18, true, () -> Desk.ai(server, null));
        int sw = Math.min(120, w / 3);
        search.draw(p, this, x + w - sw, y + 1, sw, 16);
        // Dintr-o cale lunga conteaza sfarsitul.
        String where = PanelTexts.end(p.font, folder, w - sw - 107);
        p.g.text(p.font, where, x + 99, y + 5, Ui.GOLD, false);

        int top = y + 21;
        List<PanelClient.Item> all = shown();
        visible = Math.max(1, (h - 34) / ROW);
        first = Math.clamp(first, 0, Math.max(0, all.size() - visible));
        for (int i = first; i < Math.min(all.size(), first + visible); i++) {
            PanelClient.Item f = all.get(i);
            int ry = top + (i - first) * ROW;
            boolean on = selected.equals(f.name());
            boolean hot = p.over(x, ry, w, ROW);
            p.g.fill(x, ry, x + w - 4, ry + ROW - 1, on ? 0x40FFCE6E : hot ? 0x30FFFFFF : i % 2 == 0 ? 0x10FFFFFF : 0);
            p.icon(f.folder() ? "folder" : text(f) ? "item/writable_book" : "item/redstone", x + 1, ry, 13);
            int right = x + w - 8;
            boolean wide = w > 330;
            p.hit(x, ry, w - 4, ROW, f.title(), (e, twice) -> {
                selected = f.name();
                if (twice) open(f);
            });
            if (on || hot) {
                p.tool("item/lava_bucket", t("Șterge {0}", f.title()), right - 12, ry, 13, true, () -> delete(f));
                p.tool("item/name_tag", t("Redenumește {0}", f.title()), right - 26, ry, 13, true, () -> rename(f));
                if (text(f)) p.tool("item/writable_book", t("Editează {0}", f.title()), right - 40, ry, 13, true, () -> open(f));
            } else if (wide && f.modified().length() >= 16) {
                String when = f.modified().substring(0, 16).replace('T', ' ');
                p.g.text(p.font, when, right - p.font.width(when), ry + 3, Paint.DIM, false);
            }
            if (!f.folder()) {
                String s = size(f.size());
                p.g.text(p.font, s, right - (wide ? 96 : 46) - p.font.width(s), ry + 3, Paint.DIM, false);
            }
            p.text(f.title(), x + 16, ry + 3, w - (wide ? 180 : 114), Ui.WHITE);
        }
        p.scrollbar(x + w - 2, top, visible * ROW, first, visible, all.size());
        p.text(message.isEmpty() ? t("{0} elemente. Dublu click deschide.", all.size()) : Lang.error(message), x + 1, y + h - 9, w - 2, Paint.DIM);
    }
}
