package ro.mayacraft.client.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.network.chat.Component;
import ro.mayacraft.client.core.Anim;

/** Buton cu iconita si animatie la hover. */
public final class MayaButton extends AbstractButton {
    public enum Style { WOOD, PLAY, LINK, DARK, ICON }

    private final Style style;
    private final String icon;
    private final Runnable action;
    private final Anim hover = new Anim(0, 16);

    public MayaButton(int x, int y, int w, int h, String text, String icon, Style style, Runnable action) {
        super(x, y, w, h, Component.literal(text));
        this.style = style;
        this.icon = icon;
        this.action = action;
    }

    @Override
    public void onPress(InputWithModifiers input) {
        action.run();
    }

    @Override
    protected void extractContents(GuiGraphicsExtractor g) {
        int mouseX = g.mouseX();
        int mouseY = g.mouseY();
        boolean hot = active && (isHovered() || isFocused());
        hover.to(hot ? 1 : 0);
        float k = hover.get(System.nanoTime());
        Font font = Minecraft.getInstance().font;
        int x = getX();
        int y = getY();
        int w = getWidth();
        int h = getHeight();
        String text = getMessage().getString();
        String texture = !active ? "button_off" : hot ? "button_hover" : "button";
        g.pose().pushMatrix();
        switch (style) {
            case WOOD -> {
                g.pose().translate(-3 * k, 0);
                Ui.slice(g, Ui.gui(texture), x, y, w, h, Ui.WHITE);
            }
            case PLAY -> {
                float pulse = 1 + 0.012f * (float) Math.sin(Ui.seconds() * 3) + 0.05f * k;
                g.pose().translate(x + w / 2f, y + h / 2f);
                g.pose().scale(pulse, pulse);
                g.pose().translate(-x - w / 2f, -y - h / 2f);
                Ui.slice(g, Ui.gui(!active ? "button_off" : hot ? "play_hover" : "play"), x, y, w, h, Ui.WHITE);
                shine(g, x, y, w, h);
            }
            case DARK, ICON -> Ui.slice(g, Ui.gui(texture), x, y, w, h, Ui.WHITE);
            case LINK -> {
                int len = Math.round((w - 8) * k);
                g.fill(x + (w - len) / 2, y + h - 3, x + (w + len) / 2, y + h - 2, Ui.GOLD);
            }
        }
        int size = style == Style.ICON ? Math.min(w, h) - 6 : icon == null ? 0 : Math.min(16, h - 4);
        boolean light = style == Style.PLAY || style == Style.LINK || !active;
        int color = !active ? 0xFFB4AAA0 : style == Style.LINK && hot ? Ui.GOLD : light ? Ui.WHITE : Ui.INK;
        if (style == Style.ICON) {
            Ui.icon(g, icon, x + (w - size) / 2, y + (h - size) / 2 - 1, size);
            if (isHovered()) g.setTooltipForNextFrame(font, getMessage(), mouseX, mouseY);
        } else {
            int gap = icon == null ? 0 : 4;
            String shown = Ui.fit(font, text, w - size - gap - 8);
            float scale = style == Style.PLAY ? 1.5f : 1f;
            int total = Math.round(font.width(shown) * scale) + size + gap;
            int left = style == Style.WOOD ? x + 6 : x + (w - total) / 2;
            if (icon != null) Ui.icon(g, icon, left, y + (h - size) / 2 - 1 - Math.round(k), size);
            g.pose().translate(left + size + gap, y + (h - 8 * scale) / 2f - 0.5f);
            g.pose().scale(scale, scale);
            g.text(font, shown, 0, 0, color, light);
        }
        g.pose().popMatrix();
    }

    private static void shine(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        float t = Ui.seconds() % 3.5f / 0.9f;
        if (t >= 1) return;
        int sx = x + 2 + (int) (t * (w - 4 - h));
        for (int row = 2; row < h - 2; row += 2) {
            int o = (h - row) / 2;
            int from = Math.max(x + 2, sx + o);
            g.fill(from, y + row, Math.min(x + w - 2, sx + o + 7), y + row + 2, 0x46FFFFFF);
        }
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput out) {
        defaultButtonNarrationText(out);
    }
}
