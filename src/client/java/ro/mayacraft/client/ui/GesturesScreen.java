package ro.mayacraft.client.ui;

import static ro.mayacraft.client.core.Lang.t;

import java.util.List;
import java.util.Map;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import org.joml.Vector3f;
import ro.mayacraft.client.MayaCraftClient;
import ro.mayacraft.client.core.Anim;
import ro.mayacraft.client.core.Gesture;
import ro.mayacraft.client.cosmetic.Cosmetics;
import ro.mayacraft.client.cosmetic.Gestures;

/** Opt gesturi in jurul jucatorului; click sau tastele 1-8 pornesc unul, rotita schimba pagina. */
public final class GesturesScreen extends MayaScreen {
    private static final int[][] PLACES = {{0, 0}, {1, 0}, {2, 0}, {0, 1}, {2, 1}, {0, 2}, {1, 2}, {2, 2}};
    private static int page;
    private Gesture shown;
    private float shownAt;
    private int cw;
    private int ch;

    public GesturesScreen(Screen parent) {
        super("Gesturi", parent);
    }

    public static void show(int to) {
        page = to;
    }

    @Override
    protected void init() {
        layout(360, 300);
        cw = (pw - 28) / 3;
        ch = (ph - 62) / 3;
        List<Gesture> here = Gesture.page(page);
        for (int i = 0; i < here.size(); i++) addRenderableWidget(new Card(here.get(i), i + 1, px + 10 + PLACES[i][0] * (cw + 4), py + 28 + PLACES[i][1] * (ch + 4), cw, ch));
        int y = py + ph - 24;
        MayaButton left = new MayaButton(px + 10, y, 18, 18, "Gesturile înapoi", "back", MayaButton.Style.ICON, () -> turn(-1));
        addRenderableWidget(left);
        addRenderableWidget(new MayaButton(px + pw - 28, y, 18, 18, "Gesturile înainte", "next", MayaButton.Style.ICON, () -> turn(1)));
    }

    private void turn(int by) {
        page = Math.floorMod(page + by, Gesture.pages());
        shown = null;
        rebuildWidgets();
    }

    private void play(Gesture g) {
        if (minecraft.player == null) return;
        minecraft.gui.setScreen(null);
        Gestures.play(minecraft, g);
    }

    private void draw(GuiGraphicsExtractor g, Gesture gesture, float time, float size, int x0, int y0, int x1, int y1) {
        float t = gesture.endless() ? time : time % (gesture.seconds() + 0.6f);
        float w = Math.clamp(Math.min(t, gesture.seconds() - t) / 0.2f, 0, 1);
        boolean emoji = gesture.emoji() >= 0;
        CosmeticsScreen.player(g, Cosmetics.progress().worn(), w > 0 ? new Gestures.Now(gesture, t, w, 0) : null, 24, size * (emoji ? 0.68f : 1), new Vector3f(0, emoji ? 1.5f : 1.0f, 0), x0, y0, x1, y1);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g) {
        super.extractBackground(g);
        Ui.slice(g, Cosmetics.texture("dulap"), px, py, pw, ph, Ui.WHITE);
        g.text(font, t("Gesturi"), px + 10, py + 10, Ui.GOLD);
        String name = t(Gesture.page(page).getFirst().pageTitle()) + "  " + (page + 1) + "/" + Gesture.pages();
        g.text(font, name, px + (pw - font.width(name)) / 2, py + ph - 19, Ui.GOLD);
        int x = px + 14 + cw;
        int y = py + 32 + ch;
        Ui.slice(g, Cosmetics.texture("raft_ales"), x, y, cw, ch, Ui.WHITE);
        g.fillGradient(x + 3, y + 3, x + cw - 3, y + ch - 3, Ui.alpha(0xFFCE6E, 0.05f), Ui.alpha(0xFFCE6E, 0.3f));
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        Gesture before = shown;
        super.extractRenderState(g);
        if (shown != before) shownAt = Ui.seconds();
        Gesture big = shown != null ? shown : Gesture.page(page).getFirst();
        int x = px + 14 + cw;
        int y = py + 32 + ch;
        draw(g, big, Ui.seconds() - shownAt, (ch - 16) / 1.95f, x + 3, y + 3, x + cw - 3, y + ch - 12);
        CosmeticsScreen.small(font, g, big.endless() ? t("Se oprește când te miști") : t(big.title()), x, y + ch - 10, cw, 0xFFF3E3CF);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        if (sy == 0) return super.mouseScrolled(mx, my, sx, sy);
        turn(sy > 0 ? -1 : 1);
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent e) {
        if (MayaCraftClient.isGesturesKey(e)) {
            onClose();
            return true;
        }
        var keys = minecraft.options.keyHotbarSlots;
        List<Gesture> here = Gesture.page(page);
        for (int i = 0; i < here.size(); i++) {
            if (keys[i].matches(e)) {
                play(here.get(i));
                return true;
            }
        }
        return super.keyPressed(e);
    }

    private final class Card extends AbstractButton {
        private final Gesture gesture;
        private final int number;
        private final Anim hover = new Anim(0, 14);

        Card(Gesture gesture, int number, int x, int y, int w, int h) {
            super(x, y, w, h, Component.literal(t(gesture.title())));
            this.gesture = gesture;
            this.number = number;
        }

        @Override
        public void onPress(InputWithModifiers input) {
            shown = gesture;
            shownAt = Ui.seconds();
            play(gesture);
        }

        @Override
        protected void extractContents(GuiGraphicsExtractor g) {
            boolean hot = isHovered() || isFocused();
            if (hot) shown = gesture;
            hover.to(hot ? 1 : 0);
            float k = hover.get(System.nanoTime());
            int x = getX();
            int y = getY();
            int w = getWidth();
            int h = getHeight();
            Ui.slice(g, Cosmetics.texture(hot ? "raft_sub" : "raft"), x, y, w, h, Ui.WHITE);
            g.fillGradient(x + 3, y + 3, x + w - 3, y + h - 12, Ui.alpha(0xFF9C4A, 0.04f), Ui.alpha(0xFF9C4A, 0.22f + 0.2f * k));
            draw(g, gesture, Ui.seconds() + number * 0.37f, (h - 16) / 1.95f * (1 + 0.06f * k), x + 3, y + 3, x + w - 3, y + h - 12);
            g.text(font, String.valueOf(number), x + 6, y + 6, Ui.alpha(0xFFCE6E, 0.6f + 0.4f * k));
            CosmeticsScreen.small(font, g, getMessage().getString(), x, y + h - 10, w, hot ? Ui.GOLD : 0xFFF3E3CF);
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput out) {
            defaultButtonNarrationText(out);
        }
    }
}
