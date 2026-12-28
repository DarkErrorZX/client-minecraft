package ro.mayacraft.client;

import static ro.mayacraft.client.core.Lang.t;

import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.network.chat.Component;
import ro.mayacraft.client.core.Module;
import ro.mayacraft.client.ui.MayaButton;

/** Butonul "Reconectează" dupa o deconectare; cu modulul pornit, apasa singur dupa cateva secunde. */
public final class Reconnect {
    private static final int WAIT_TICKS = 200;
    private static final int MAX_TRIES = 5;
    private static ServerData last;
    private static int tries;
    private static int stable;

    private Reconnect() {}

    public static void register() {
        ScreenEvents.AFTER_INIT.register((mc, screen, w, h) -> {
            if (!(screen instanceof DisconnectedScreen) || last == null) return;
            MayaButton b = new MayaButton(w / 2 - 100, h - 28, 200, 20, "Reconectează", "restart", MayaButton.Style.DARK, () -> go(mc));
            Screens.getWidgets(screen).add(b);
            if (!MayaCraftClient.config().on(Module.RECONNECT) || tries >= MAX_TRIES) return;
            int[] left = {WAIT_TICKS};
            ScreenEvents.afterTick(screen).register(s -> {
                if (--left[0] == 0) {
                    tries++;
                    go(mc);
                } else if (left[0] > 0) {
                    b.setMessage(Component.literal(t("Reconectează ({0})", left[0] / 20 + 1)));
                }
            });
        });
    }

    private static void go(Minecraft mc) {
        ServerStatus.connect(new TitleScreen(), last.name, last.ip);
    }

    public static void tick(Minecraft mc) {
        if (mc.player == null) {
            stable = 0;
            return;
        }
        if (mc.isLocalServer()) last = null;
        else if (mc.getCurrentServer() != null) last = mc.getCurrentServer();
        if (++stable > 600) tries = 0;
    }
}
