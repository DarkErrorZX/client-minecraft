package ro.mayacraft.client.mixin;

import net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.network.protocol.common.ClientboundResourcePackPushPacket;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import ro.mayacraft.client.core.NetGuard;

/** Tine minte ce server cere pachetul de resurse, inainte de descarcare. */
@Mixin(ClientCommonPacketListenerImpl.class)
abstract class ResourcePackGuardMixin {
    @Shadow @Final protected ServerData serverData;

    @Inject(method = "handleResourcePackPush", at = @At("HEAD"))
    private void mayacraft$remember(ClientboundResourcePackPushPacket packet, CallbackInfo ci) {
        NetGuard.serverIs(serverData == null ? null : serverData.ip);
    }
}
