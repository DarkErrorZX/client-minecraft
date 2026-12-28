package ro.mayacraft.client.ui;

import static ro.mayacraft.client.core.Lang.t;

import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public final class NewsScreen extends MayaScreen {
    public record Entry(String title, String image, String text) {}

    public static final List<Entry> ENTRIES = List.of(
            new Entry("Biroul", "news_1", "Nou în 2.5: Magazinul. Pui și schimbi pluginuri, moduri, modpackuri și versiunea serverului direct din joc. Apasă B, apoi alege serverul."),
            new Entry("Hostul tău", "news_2", "Leagă-ți contul din Host și serverele tale Minecraft apar singure la Multiplayer. Ai și consolă live, iar pe cele oprite le pornești dintr-un click."));

    public NewsScreen(Screen parent) {
        super("Noutăți", parent);
    }

    @Override
    protected void init() {
        layout(360, 200);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        int mouseX = g.mouseX();
        int mouseY = g.mouseY();
        super.extractRenderState(g);
        g.centeredText(font, Ui.fit(font, t("Nu este produs oficial Minecraft. Fără legătură cu Mojang."), pw - 12), px + pw / 2, py + ph - 14, 0xFF8C96A6);
        int row = (ph - 48) / ENTRIES.size();
        int iw = Math.min(120, (row - 8) * 16 / 9);
        for (int i = 0; i < ENTRIES.size(); i++) {
            Entry e = ENTRIES.get(i);
            int y = py + 30 + i * row;
            Ui.image(g, Ui.gui(e.image()), px + 10, y, iw, iw * 9 / 16, 384, 216);
            int tx = px + iw + 20;
            g.text(font, t(e.title()), tx, y, Ui.GREEN);
            int ty = y + 12;
            for (var line : font.split(Component.literal(t(e.text())), px + pw - 10 - tx)) {
                g.text(font, line, tx, ty, Ui.MUTED);
                ty += 10;
            }
        }
    }
}
