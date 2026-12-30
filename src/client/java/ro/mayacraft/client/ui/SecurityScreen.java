package ro.mayacraft.client.ui;

import static ro.mayacraft.client.core.Lang.t;

import java.io.IOException;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import ro.mayacraft.client.Host;
import ro.mayacraft.client.MayaCraftClient;
import ro.mayacraft.client.core.ModGuard;
import ro.mayacraft.client.core.Store;

/** Lista modurilor instalate, cu avertisment pentru cele noi sau schimbate. */
public final class SecurityScreen extends MayaScreen {
    private static final int ROW = 13;
    private int scroll;
    private String error = "";
    /** Raspunsul Modrinth, dupa numele fisierului; null = nu am intrebat inca. */
    private Map<String, Boolean> published;
    private boolean asking;

    public SecurityScreen(Screen parent) {
        super("Securitate: modurile tale", parent);
    }

    private static List<ModGuard.Entry> sorted() {
        return MayaCraftClient.mods().stream().sorted(Comparator.comparing((ModGuard.Entry e) -> e.status() == ModGuard.Status.KNOWN)).toList();
    }

    @Override
    protected void init() {
        layout(400, 220);
        MayaButton ok = new MayaButton(px + pw / 2 + 5, py + ph - 26, pw / 2 - 15, 20, "Le-am verificat, sunt bune", "on", MayaButton.Style.DARK, () -> {
            try {
                MayaCraftClient.approveMods();
                rebuildWidgets();
            } catch (IOException e) {
                error = "Nu am putut salva lista.";
            }
        });
        ok.active = MayaCraftClient.modWarnings() > 0;
        addRenderableWidget(ok);
        MayaButton ask = new MayaButton(px + 10, py + ph - 26, pw / 2 - 15, 20, asking ? "Se verifică..." : "Verifică pe Modrinth", "security", MayaButton.Style.DARK, this::ask);
        ask.active = !asking;
        addRenderableWidget(ask);
    }

    private void ask() {
        asking = true;
        error = "";
        rebuildWidgets();
        Host.async(() -> MayaCraftClient.guard().published(new Store()), found -> {
            published = found;
            asked("");
        }, this::asked);
    }

    private void asked(String why) {
        asking = false;
        error = why;
        if (minecraft.gui.screen() == this) rebuildWidgets();
    }

    /** Ce scrie in dreapta: raspunsul Modrinth, daca am intrebat; altfel inceputul amprentei. */
    private String origin(ModGuard.Entry e) {
        if (published == null) return e.sha256().substring(0, 8);
        if (e.file().equals(MayaCraftClient.ownFile())) return "MayaCraft";
        return published.getOrDefault(e.file(), false) ? "Modrinth" : t("nu e pe Modrinth");
    }

    private int visible() {
        return Math.max(1, (ph - 92) / ROW);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        scroll = Math.clamp(scroll - (int) Math.signum(sy), 0, Math.max(0, MayaCraftClient.mods().size() - visible()));
        return true;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        int mouseX = g.mouseX();
        int mouseY = g.mouseY();
        super.extractRenderState(g);
        int warnings = MayaCraftClient.modWarnings();
        String head = warnings > 0 ? t("Moduri noi sau schimbate: {0}. Tu le-ai pus?", warnings) : t("Nimic schimbat de la ultima verificare.");
        g.text(font, Ui.fit(font, error.isEmpty() ? head : t(error), pw - 20), px + 10, py + 28, warnings > 0 || !error.isEmpty() ? Ui.RED : Ui.GREEN);
        List<ModGuard.Entry> list = sorted();
        for (int i = 0; i < visible() && i + scroll < list.size(); i++) {
            ModGuard.Entry e = list.get(i + scroll);
            int y = py + 42 + i * ROW;
            boolean known = e.status() == ModGuard.Status.KNOWN;
            String tag = known ? origin(e) : e.status() == ModGuard.Status.NEW ? t("NOU") : t("SCHIMBAT");
            boolean strange = tag.equals(t("nu e pe Modrinth"));
            g.fill(px + 10, y + 2, px + 15, y + 7, known && !strange ? Ui.GREEN : Ui.RED);
            g.text(font, Ui.fit(font, e.file(), pw - 40 - font.width(tag)), px + 20, y, Ui.WHITE);
            g.text(font, tag, px + pw - 10 - font.width(tag), y, known && !strange ? Ui.MUTED : Ui.RED);
        }
        int y = py + ph - 48;
        for (var line : font.split(Component.literal(t("Ia moduri doar de pe Modrinth sau de la autor. Nu rula fișiere .jar primite pe Discord.")), pw - 20)) {
            g.text(font, line, px + 10, y, Ui.MUTED);
            y += 10;
        }
    }
}
