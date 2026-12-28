package ro.mayacraft.client.ui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import ro.mayacraft.client.core.Anim;
import ro.mayacraft.client.core.Lang;

/** Baza ecranelor MayaCraft: fundal animat in meniu, estompat in joc, si panou cu titlu. */
public abstract class MayaScreen extends Screen {
    protected final Screen parent;
    /** Netradus: limba se poate schimba cat timp ecranul asteapta in spate. */
    private final String name;
    private final long opened = System.nanoTime();
    protected int px;
    protected int py;
    protected int pw;
    protected int ph;

    protected MayaScreen(String title, Screen parent) {
        super(Component.literal(Lang.t(title)));
        this.name = title;
        this.parent = parent;
    }

    protected void layout(int maxW, int maxH) {
        pw = Math.min(maxW, width - 16);
        ph = Math.min(maxH, height - 16);
        px = (width - pw) / 2;
        py = (height - ph) / 2;
        addRenderableWidget(new MayaButton(px + pw - 24, py + 5, 18, 18, "Înapoi", "back", MayaButton.Style.ICON, this::onClose));
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g) {
        int mouseX = g.mouseX();
        int mouseY = g.mouseY();
        if (minecraft.level == null) Ui.background(g, width, height, mouseX, mouseY);
        else extractBlurredBackground(g);
        float k = Anim.easeOutCubic((System.nanoTime() - opened) / 2.2e8f);
        g.fill(0, 0, width, height, Ui.alpha(0x080A10, 0.45f * k));
        int slide = Math.round((1 - k) * 14);
        Ui.panel(g, px, py + slide, pw, ph - slide);
        g.text(font, Lang.t(name), px + 10, py + 10 + slide, Ui.GOLD);
    }

    @Override
    public void onClose() {
        minecraft.gui.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
