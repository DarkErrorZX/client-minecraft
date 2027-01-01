package ro.mayacraft.client.ui;

import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.gui.screens.PauseScreen;
import ro.mayacraft.client.cosmetic.Cosmetics;
import ro.mayacraft.client.cosmetic.Skins;

/** Jucatorul 3D si in meniul de pauza, in dreapta butoanelor jocului. */
public final class PauseStage {
    /** Jumatate din latimea butoanelor jocului, cu putin loc. */
    private static final int HALF = 112;

    private PauseStage() {}

    public static void register() {
        ScreenEvents.AFTER_INIT.register((mc, screen, w, h) -> {
            int left = w / 2 + HALF;
            int room = Math.min(150, w - 8 - left);
            if (!(screen instanceof PauseScreen p) || !p.showsPauseMenu() || room < 60) return;
            int bottom = Math.min(h - 8, h / 2 + 110);
            int top = Math.max(26, bottom - 210);
            var add = Screens.getWidgets(screen);
            add.add(new PlayerStage(left, top, room, bottom - 70 - top, mc.getUser().getName(), Skins::own, () -> Cosmetics.progress().worn()));
            add.add(new MayaButton(left, bottom - 66, room, 20, "Skinuri", "singleplayer", MayaButton.Style.DARK, () -> mc.gui.setScreen(new SkinScreen(screen))));
            add.add(new MayaButton(left, bottom - 44, room, 20, "Cosmetice", "item/nether_star", MayaButton.Style.DARK, () -> mc.gui.setScreen(new CosmeticsScreen(screen))));
            add.add(new MayaButton(left, bottom - 22, room - 24, 20, "Prieteni", "players", MayaButton.Style.DARK, () -> mc.gui.setScreen(new FriendsScreen(screen))));
            add.add(new MayaButton(left + room - 20, bottom - 22, 20, 20, "Muzică", "music", MayaButton.Style.ICON, () -> mc.gui.setScreen(new MusicScreen(screen))));
        });
    }
}
