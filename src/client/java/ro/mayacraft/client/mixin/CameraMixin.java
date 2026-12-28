package ro.mayacraft.client.mixin;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import ro.mayacraft.client.Freecam;
import ro.mayacraft.client.MayaCraftClient;

@Mixin(Camera.class)
abstract class CameraMixin {
    @Shadow private boolean detached;

    @Shadow protected abstract void setRotation(float yaw, float pitch);

    @Shadow protected abstract void setPosition(Vec3 pos);

    @Inject(method = "alignWithEntity", at = @At("TAIL"))
    private void mayacraft$freecam(float partial, CallbackInfo ci) {
        if (!Freecam.active()) return;
        Freecam.move(Minecraft.getInstance());
        setRotation(Freecam.yaw(), Freecam.pitch());
        setPosition(Freecam.position());
        detached = true; // corpul jucatorului ramane vizibil
    }

    @Inject(method = "calculateFov", at = @At("RETURN"), cancellable = true)
    private void mayacraft$zoom(float partial, CallbackInfoReturnable<Float> cir) {
        cir.setReturnValue(cir.getReturnValue() * MayaCraftClient.zoomFactor());
    }
}
