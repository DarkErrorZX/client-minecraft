package ro.mayacraft.client.cosmetic;

import static ro.mayacraft.client.core.Lang.t;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.components.toasts.ToastManager;
import ro.mayacraft.client.core.Cosmetic;
import ro.mayacraft.client.ui.CosmeticsScreen;
import ro.mayacraft.client.ui.Ui;

/** "Cosmetic nou", in coltul din dreapta sus. */
final class UnlockToast implements Toast {
    private static final long SHOWN_MS = 5000;
    private final Cosmetic cosmetic;
    private Visibility wanted = Visibility.SHOW;

    UnlockToast(Cosmetic cosmetic) {
        this.cosmetic = cosmetic;
    }

    @Override
    public Visibility getWantedVisibility() {
        return wanted;
    }

    @Override
    public void update(ToastManager m, long shown) {
        wanted = shown >= SHOWN_MS * m.getNotificationDisplayTimeMultiplier() ? Visibility.HIDE : Visibility.SHOW;
    }

    @Override
    public Object getToken() {
        return cosmetic;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, Font font, long shown) {
        Ui.slice(g, Cosmetics.texture("raft_ales"), 0, 0, width(), height(), Ui.WHITE);
        CosmeticsScreen.badge(g, cosmetic, 8, 8, 16);
        g.text(font, Ui.fit(font, t("Cosmetic nou!"), width() - 40), 32, 7, Ui.GOLD);
        g.text(font, Ui.fit(font, t(cosmetic.title()), width() - 40), 32, 18, 0xFF000000 | cosmetic.rarity().color);
    }
}
