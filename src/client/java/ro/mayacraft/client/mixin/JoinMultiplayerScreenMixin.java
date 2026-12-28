package ro.mayacraft.client.mixin;

import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.gui.screens.multiplayer.ServerSelectionList;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.ServerList;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import ro.mayacraft.client.Host;
import ro.mayacraft.client.core.PanelClient;
import ro.mayacraft.client.ui.HostScreen;
import ro.mayacraft.client.ui.MayaButton;
import ro.mayacraft.client.ui.StartServerScreen;

/** Butonul Host in Multiplayer, reincarcarea listei dupa sincronizare si pornirea serverelor oprite. */
@Mixin(JoinMultiplayerScreen.class)
abstract class JoinMultiplayerScreenMixin extends Screen {
    @Shadow protected ServerSelectionList serverSelectionList;
    @Shadow private ServerList servers;
    @Unique private MayaButton mayacraft$host;
    @Unique private int mayacraft$seen;

    private JoinMultiplayerScreenMixin(Component title) {
        super(title);
    }

    @Inject(method = "init", at = @At("TAIL"))
    private void mayacraft$init(CallbackInfo ci) {
        mayacraft$seen = Host.revision();
        mayacraft$host = addRenderableWidget(new MayaButton(width - 28, 5, 22, 22, "Hostul meu", "host", MayaButton.Style.ICON,
                () -> minecraft.gui.setScreen(new HostScreen(this))));
    }

    @Inject(method = "repositionElements", at = @At("TAIL"))
    private void mayacraft$place(CallbackInfo ci) {
        if (mayacraft$host == null) return;
        int x = width - 28;
        // ViaFabricPlus isi pune butonul in acelasi colt: stam langa el, nu peste el.
        for (var e : children())
            if (e instanceof AbstractWidget w && w != mayacraft$host && w.getY() < 27 && w.getBottom() > 5 && w.getX() < x + 22 && w.getRight() > x) x = w.getX() - 26;
        mayacraft$host.setX(x);
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void mayacraft$reload(CallbackInfo ci) {
        mayacraft$place(ci);
        if (mayacraft$seen == Host.revision()) return;
        mayacraft$seen = Host.revision();
        servers.load();
        serverSelectionList.updateOnlineServers(servers);
    }

    @Inject(method = "join", at = @At("HEAD"), cancellable = true)
    private void mayacraft$start(ServerData data, CallbackInfo ci) {
        PanelClient.Server s = Host.byAddress(data.ip);
        if (s == null || !Host.offline(s)) return;
        minecraft.gui.setScreen(new StartServerScreen(this, s));
        ci.cancel();
    }
}
