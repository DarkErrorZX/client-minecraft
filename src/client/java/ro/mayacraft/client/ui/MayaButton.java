package ro.mayacraft.client.ui;

import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.network.chat.Component;
import ro.mayacraft.client.core.Anim;
import ro.mayacraft.client.core.Lang;

/** Buton cu iconita si animatie la hover. ROW are textul la stanga, LINK este fara cadru. */
public final class MayaButton extends AbstractButton {
    public enum Style { ROW, PLAY, LINK, DARK, ICON }

    private final Style style;
    private String icon;
    private final Runnable action;
    private final Anim hover = new Anim(0, 16);
    private Supplier<String> note;
    private boolean cut;

    public MayaButton(int x, int y, int w, int h, String text, String icon, Style style, Runnable action) {
        super(x, y, w, h, Component.literal(Lang.t(text)));
        this.style = style;
        this.icon = icon;
        this.action = action;
    }

    /** Un rand mic sub text, folosit de PLAY. */
    public MayaButton note(Supplier<String> note) {
        this.note = note;
        return this;
    }

    public void icon(String icon) {
        this.icon = icon;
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
            case ROW -> {
                g.pose().translate(3 * k, 0);
                Ui.slice(g, Ui.gui(texture), x, y, w, h, Ui.WHITE);
            }
            case PLAY -> {
                float pulse = 1 + 0.03f * k;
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
        boolean bare = style == Style.ICON || style == Style.LINK && w <= h;
        int size = bare ? Math.min(20, Math.min(w, h) - 6) : icon == null ? 0 : Math.min(style == Style.LINK ? 12 : 16, h - 4);
        int color = !active ? 0xFF7C8698 : style == Style.PLAY ? Ui.INK : hot ? Ui.GOLD : Ui.WHITE;
        if (bare) {
            Ui.icon(g, icon, x + (w - size) / 2, y + (h - size) / 2, size);
            if (isHovered()) g.setTooltipForNextFrame(font, getMessage(), mouseX, mouseY);
        } else {
            int gap = icon == null ? 0 : 5;
            boolean play = style == Style.PLAY;
            float scale = play ? 1.5f : 1f;
            int room = (int) ((w - size - gap - 8) / scale);
            cut = font.width(text) > room;
            String shown = Ui.fit(font, text, room);
            int total = Math.round(font.width(shown) * scale) + size + gap;
            int left = play ? x + 10 : style == Style.ROW ? x + 7 : x + (w - total) / 2;
            if (icon != null) Ui.icon(g, icon, left, y + (h - size) / 2, size);
            float top = y + (h - 8 * scale) / 2f;
            if (note != null) {
                top -= 5;
                g.text(font, Ui.fit(font, note.get(), w - 18), left, y + h - 13, color, false);
            }
            g.pose().translate(left + size + gap, top);
            g.pose().scale(scale, scale);
            g.text(font, shown, 0, 0, color, !play);
        }
        g.pose().popMatrix();
    }

    /** Pentru teste: textul nu a incaput la ultima desenare. */
    public boolean cut() {
        return cut;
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
