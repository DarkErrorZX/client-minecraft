package ro.mayacraft.client.ui;

import java.util.EnumMap;
import java.util.Map;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.network.chat.Component;
import ro.mayacraft.client.FpsBoost;
import ro.mayacraft.client.MayaCraftClient;
import ro.mayacraft.client.core.Anim;
import ro.mayacraft.client.core.Module;

public final class ModulesScreen extends MayaScreen {
    private final Map<Module, Anim> switches = new EnumMap<>(Module.class);
    private Module hovered;
    private int page;

    public ModulesScreen(Screen parent) {
        super("Module MayaCraft", parent);
        for (Module m : Module.values()) switches.put(m, new Anim(MayaCraftClient.config().on(m) ? 1 : 0, 16));
    }

    @Override
    protected void init() {
        layout(400, 264);
        int cols = pw < 360 ? 2 : 3;
        Module[] all = Module.values();
        int rows = Math.min((all.length + cols - 1) / cols, Math.max(1, (ph - 74) / 21));
        int per = rows * cols;
        page = page * per >= all.length ? 0 : page;
        int cw = (pw - 20 - (cols - 1) * 4) / cols;
        int ch = Math.min(36, (ph - 74) / rows - 3);
        for (int i = 0; i < per && page * per + i < all.length; i++) {
            addRenderableWidget(new Card(all[page * per + i], px + 10 + i % cols * (cw + 4), py + 28 + i / cols * (ch + 3), cw, ch));
        }
        addRenderableWidget(new MayaButton(px + pw / 2 - 70, py + ph - 26, 140, 20, "Editează HUD", "edit", MayaButton.Style.DARK,
                () -> minecraft.gui.setScreen(new HudEditorScreen(this))));
        if (per < all.length) {
            addRenderableWidget(new MayaButton(px + pw - 80, py + ph - 26, 70, 20, "Altele", null, MayaButton.Style.DARK, () -> {
                page++;
                rebuildWidgets();
            }));
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        int mouseX = g.mouseX();
        int mouseY = g.mouseY();
        hovered = null;
        super.extractRenderState(g);
        if (hovered != null) g.centeredText(font, Ui.fit(font, hovered.description, pw - 20), px + pw / 2, py + ph - 39, Ui.MUTED);
    }

    private final class Card extends AbstractButton {
        private final Module module;

        Card(Module module, int x, int y, int w, int h) {
            super(x, y, w, h, Component.literal(module.title));
            this.module = module;
        }

        @Override
        public void onPress(InputWithModifiers input) {
            var s = MayaCraftClient.config().get(module);
            s.enabled = !s.enabled;
            if (module == Module.BOOST) FpsBoost.set(s.enabled);
            MayaCraftClient.saveConfig();
        }

        @Override
        protected void extractContents(GuiGraphicsExtractor g) {
            int mouseX = g.mouseX();
            int mouseY = g.mouseY();
            boolean on = MayaCraftClient.config().on(module);
            Anim a = switches.get(module);
            a.to(on ? 1 : 0);
            float k = a.get(System.nanoTime());
            boolean hot = (isHovered() || isFocused());
            if (hot) hovered = module;
            int x = getX();
            int y = getY();
            int w = getWidth();
            int h = getHeight();
            Ui.slice(g, Ui.gui(hot ? "button_hover" : "button"), x, y, w, h, Ui.WHITE);
            int size = Math.min(20, h - 6);
            if (module == Module.COORDS && hot) Ui.compass(g, (int) (Ui.seconds() * 16), x + 5, y + (h - size) / 2, size);
            else Ui.icon(g, module.id, x + 5, y + (h - size) / 2 - (hot ? 1 : 0), size);
            g.text(font, Ui.fit(font, module.title, w - size - 34), x + size + 9, y + (h - 8) / 2 - 1, on ? Ui.INK : 0xFF8A6E5A, false);
            int box = Math.min(16, h - 6);
            Ui.icon(g, "off", x + w - box - 6, y + (h - box) / 2 - 1, box);
            if (k > 0.02f) {
                g.pose().pushMatrix();
                g.pose().translate(x + w - box / 2f - 6, y + h / 2f - 1);
                g.pose().scale(k, k);
                Ui.icon(g, "on", -box / 2, -box / 2, box);
                g.pose().popMatrix();
            }
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput out) {
            defaultButtonNarrationText(out);
        }
    }
}
