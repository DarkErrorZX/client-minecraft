package ro.mayacraft.client.ui;

import static ro.mayacraft.client.core.Lang.t;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import ro.mayacraft.client.MayaCraftClient;
import ro.mayacraft.client.core.HudLayout;
import ro.mayacraft.client.core.Module;
import ro.mayacraft.client.hud.Hud;

/** Tragi elementele cu mouse-ul; rotita schimba marimea. */
public final class HudEditorScreen extends Screen {
    private final Screen parent;
    private Module dragged;
    private double grabX;
    private double grabY;

    public HudEditorScreen(Screen parent) {
        super(Component.literal(t("Editor HUD")));
        this.parent = parent;
    }

    @Override
    protected void init() {
        addRenderableWidget(new MayaButton(width / 2 - 104, height / 2 + 12, 100, 20, "Resetează", "restart", MayaButton.Style.DARK, () -> {
            MayaCraftClient.config().resetLayout();
            MayaCraftClient.saveConfig();
        }));
        addRenderableWidget(new MayaButton(width / 2 + 4, height / 2 + 12, 100, 20, "Gata", "on", MayaButton.Style.DARK, this::onClose));
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g) {
        int mouseX = g.mouseX();
        int mouseY = g.mouseY();
        if (minecraft.level == null) Ui.background(g, width, height, width / 2, height / 2);
        g.fill(0, 0, width, height, 0x70080A10);
        g.fill(width / 2, 0, width / 2 + 1, height, 0x30FFFFFF);
        g.fill(0, height / 2, width, height / 2 + 1, 0x30FFFFFF);
        Module hot = dragged != null ? dragged : at(mouseX, mouseY);
        for (Module m : Module.values()) {
            if (!m.hud || !MayaCraftClient.config().on(m)) continue;
            Hud.Box b = Hud.box(m, width, height, true);
            g.fill(b.x() - 2, b.y() - 2, b.x() + b.w() + 2, b.y() + b.h() + 2, m == hot ? 0x9028A87A : 0x40FFFFFF);
            Hud.draw(g, m, b, true);
        }
        g.centeredText(font, t("Trage elementele. Rotița schimbă mărimea."), width / 2, height / 2 - 6, Ui.WHITE);
    }

    private Module at(double mx, double my) {
        Module found = null;
        for (Module m : Module.values()) {
            if (m.hud && MayaCraftClient.config().on(m) && Hud.box(m, width, height, true).contains(mx, my)) found = m;
        }
        return found;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent e, boolean twice) {
        if (super.mouseClicked(e, twice)) return true;
        dragged = e.button() == InputConstants.MOUSE_BUTTON_LEFT ? at(e.x(), e.y()) : null;
        if (dragged == null) return false;
        Hud.Box b = Hud.box(dragged, width, height, true);
        grabX = e.x() - b.x();
        grabY = e.y() - b.y();
        return true;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent e, double dx, double dy) {
        if (dragged == null) return super.mouseDragged(e, dx, dy);
        Hud.Box b = Hud.box(dragged, width, height, true);
        var s = MayaCraftClient.config().get(dragged);
        s.x = HudLayout.toFraction(e.x() - grabX, width, b.w());
        s.y = HudLayout.toFraction(e.y() - grabY, height, b.h());
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent e) {
        dragged = null;
        return super.mouseReleased(e);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        Module m = at(mx, my);
        if (m == null) return super.mouseScrolled(mx, my, sx, sy);
        var s = MayaCraftClient.config().get(m);
        s.scale = Math.clamp(s.scale + (sy > 0 ? 0.1f : -0.1f), 0.5f, 2.5f);
        return true;
    }

    @Override
    public void onClose() {
        minecraft.gui.setScreen(parent);
    }

    @Override
    public void removed() {
        MayaCraftClient.saveConfig();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
