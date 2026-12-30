package ro.mayacraft.client.ui;

import static ro.mayacraft.client.core.Lang.t;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.network.chat.Component;
import ro.mayacraft.client.core.Anim;
import ro.mayacraft.client.core.Cosmetic;
import ro.mayacraft.client.cosmetic.Cosmetics;

/** Ce porti intr-un loc, de aproape; click deschide raftul lui. */
final class SlotTile extends AbstractButton {
    private final Cosmetic.Slot slot;
    private final Screen parent;
    private final Anim hover = new Anim(0, 14);

    SlotTile(Cosmetic.Slot slot, int x, int y, int w, int h, Screen parent) {
        super(x, y, w, h, Component.literal(t(slot.title)));
        this.slot = slot;
        this.parent = parent;
    }

    @Override
    public void onPress(InputWithModifiers input) {
        CosmeticsScreen.show(slot);
        Minecraft.getInstance().gui.setScreen(new CosmeticsScreen(parent));
    }

    @Override
    protected void extractContents(GuiGraphicsExtractor g) {
        boolean hot = isHovered() || isFocused();
        hover.to(hot ? 1 : 0);
        float k = hover.get(System.nanoTime());
        int x = getX();
        int y = getY();
        int w = getWidth();
        int h = getHeight();
        Cosmetic c = Cosmetics.progress().worn().get(slot);
        Ui.slice(g, Ui.gui(hot ? "button_hover" : "button"), x, y, w, h, Ui.WHITE);
        if (c == null) {
            CosmeticsScreen.shelf(g, slot, x + w / 2, y + (h - 16) / 2);
            g.fill(x + 2, y + 2, x + w - 2, y + h - 2, Ui.alpha(0x141A28, 0.72f - 0.45f * k));
        } else {
            g.fillGradient(x + 2, y + 2, x + w - 2, y + h - 2, Ui.alpha(c.rarity().color, 0.10f), Ui.alpha(c.rarity().color, 0.45f + 0.2f * k));
            CosmeticsScreen.piece(g, c, k, x + 2, y + 2, x + w - 2, y + h - 2);
        }
        if (isHovered()) g.setTooltipForNextFrame(Minecraft.getInstance().font, Component.literal(t(slot.title) + ": " + (c == null ? t("nimic") : t(c.title()))), g.mouseX(), g.mouseY());
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput out) {
        defaultButtonNarrationText(out);
    }
}
