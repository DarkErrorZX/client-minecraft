package ro.mayacraft.client.mixin;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import ro.mayacraft.client.Freecam;

@Mixin(Camera.class)
abstract class CameraMixin {
    @Shadow private boolean detached;

    @Shadow protected abstract void setRotation(float yaw, float pitch);

    @Shadow protected abstract void setPosition(Vec3 pos);

    @Inject(method = "setup", at = @At("TAIL"))
    private void mayacraft$freecam(Level level, Entity entity, boolean thirdPerson, boolean inverse, float partial, CallbackInfo ci) {
        if (!Freecam.active()) return;
        Freecam.move(Minecraft.getInstance());
        setRotation(Freecam.yaw(), Freecam.pitch());
        setPosition(Freecam.position());
        detached = true; // corpul jucatorului ramane vizibil
    }
}
