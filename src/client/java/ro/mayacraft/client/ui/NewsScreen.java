package ro.mayacraft.client.ui;

import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public final class NewsScreen extends MayaScreen {
    public record Entry(String title, String image, String text) {}

    public static final List<Entry> ENTRIES = List.of(
            new Entry("Client 1.1", "news_1", "Reconectare după deconectare, Discord pe profil și module noi: memorie, viteză, ziua din joc. Apasă Right Shift în joc."),
            new Entry("Hostul tău", "news_2", "Leagă-ți contul din Host și serverele tale Minecraft apar singure la Multiplayer. Ai și consolă live, iar pe cele oprite le pornești dintr-un click."));

    public NewsScreen(Screen parent) {
        super("Noutăți", parent);
    }

    @Override
    protected void init() {
        layout(360, 200);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        super.render(g, mouseX, mouseY, delta);
        g.drawCenteredString(font, Ui.fit(font, "Nu este produs oficial Minecraft. Fără legătură cu Mojang.", pw - 12), px + pw / 2, py + ph - 14, 0xFF8C96A6);
        int row = (ph - 48) / ENTRIES.size();
        int iw = Math.min(120, (row - 8) * 16 / 9);
        for (int i = 0; i < ENTRIES.size(); i++) {
            Entry e = ENTRIES.get(i);
            int y = py + 30 + i * row;
            Ui.image(g, Ui.gui(e.image()), px + 10, y, iw, iw * 9 / 16, 384, 216);
            int tx = px + iw + 20;
            g.drawString(font, e.title(), tx, y, Ui.GREEN);
            int ty = y + 12;
            for (var line : font.split(Component.literal(e.text()), px + pw - 10 - tx)) {
                g.drawString(font, line, tx, ty, Ui.MUTED);
                ty += 10;
            }
        }
    }
}
