package ro.mayacraft.client.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.layouts.LayoutElement;
import net.minecraft.client.multiplayer.ServerData;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import ro.mayacraft.client.Host;
import ro.mayacraft.client.core.PanelClient;
import ro.mayacraft.client.ui.HostScreen;
import ro.mayacraft.client.ui.Ui;

/** Semnul de host si starea din panel, langa numele serverului. */
@Mixin(targets = "net.minecraft.client.gui.screens.multiplayer.ServerSelectionList$OnlineServerEntry")
abstract class OnlineServerEntryMixin {
    @Shadow @Final private ServerData serverData;

    @Inject(method = "renderContent", at = @At("TAIL"))
    private void mayacraft$badge(GuiGraphics g, int mouseX, int mouseY, boolean hovered, float delta, CallbackInfo ci) {
        PanelClient.Server s = Host.byAddress(serverData.ip);
        if (s == null) return;
        LayoutElement e = (LayoutElement) this;
        // Continutul randului incepe la 2 pixeli de margine.
        HostScreen.badge(g, Minecraft.getInstance().font, s, e.getX() + 2, e.getY() + 2, e.getWidth() - 4, serverData.name);
    }
}
