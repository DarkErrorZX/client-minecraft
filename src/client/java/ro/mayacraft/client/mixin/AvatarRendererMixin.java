package ro.mayacraft.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.Avatar;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import ro.mayacraft.client.cosmetic.Cosmetics;
import ro.mayacraft.client.cosmetic.Gestures;

@Mixin(AvatarRenderer.class)
abstract class AvatarRendererMixin {
    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V", at = @At("TAIL"))
    private void mayacraft$dress(Avatar who, AvatarRenderState state, float partial, CallbackInfo ci) {
        if (!(who instanceof AbstractClientPlayer p)) return;
        Gestures.extract(p, state);
        Cosmetics.dress(state, Cosmetics.look(p.getUUID()));
    }

    @Inject(method = "setupRotations(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;FF)V", at = @At("RETURN"))
    private void mayacraft$gesture(AvatarRenderState state, PoseStack pose, float bodyRot, float scale, CallbackInfo ci) {
        Gestures.body(state, pose);
    }
}
