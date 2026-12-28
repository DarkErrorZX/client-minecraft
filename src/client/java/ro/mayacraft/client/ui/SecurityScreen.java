package ro.mayacraft.client.ui;

import static ro.mayacraft.client.core.Lang.t;

import java.io.IOException;
import java.util.Comparator;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import ro.mayacraft.client.MayaCraftClient;
import ro.mayacraft.client.core.ModGuard;

/** Lista modurilor instalate, cu avertisment pentru cele noi sau schimbate. */
public final class SecurityScreen extends MayaScreen {
    private static final int ROW = 13;
    private int scroll;
    private String error = "";

    public SecurityScreen(Screen parent) {
        super("Securitate: modurile tale", parent);
    }

    private static List<ModGuard.Entry> sorted() {
        return MayaCraftClient.mods().stream().sorted(Comparator.comparing((ModGuard.Entry e) -> e.status() == ModGuard.Status.KNOWN)).toList();
    }

    @Override
    protected void init() {
        layout(400, 220);
        MayaButton ok = new MayaButton(px + pw / 2 - 90, py + ph - 26, 180, 20, "Le-am verificat, sunt bune", "on", MayaButton.Style.DARK, () -> {
            try {
                MayaCraftClient.approveMods();
                rebuildWidgets();
            } catch (IOException e) {
                error = "Nu am putut salva lista.";
            }
        });
        ok.active = MayaCraftClient.modWarnings() > 0;
        addRenderableWidget(ok);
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
            String tag = known ? e.sha256().substring(0, 8) : e.status() == ModGuard.Status.NEW ? t("NOU") : t("SCHIMBAT");
            g.fill(px + 10, y + 2, px + 15, y + 7, known ? Ui.GREEN : Ui.RED);
            g.text(font, Ui.fit(font, e.file(), pw - 90), px + 20, y, Ui.WHITE);
            g.text(font, tag, px + pw - 10 - font.width(tag), y, known ? Ui.MUTED : Ui.RED);
        }
        int y = py + ph - 48;
        for (var line : font.split(Component.literal(t("Ia moduri doar de pe Modrinth sau de la autor. Nu rula fișiere .jar primite pe Discord.")), pw - 20)) {
            g.text(font, line, px + 10, y, Ui.MUTED);
            y += 10;
        }
    }
}
