package ro.mayacraft.client.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.player.PlayerSkin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import ro.mayacraft.client.cosmetic.Skins;

/** Skinul tau din client se vede si in joc, inclusiv pe mana de la persoana intai. */
@Mixin(AbstractClientPlayer.class)
abstract class AbstractClientPlayerMixin {
    @Inject(method = "getSkin", at = @At("HEAD"), cancellable = true)
    private void mayacraft$own(CallbackInfoReturnable<PlayerSkin> cir) {
        AbstractClientPlayer p = (AbstractClientPlayer) (Object) this;
        if (p != Minecraft.getInstance().player) return;
        PlayerSkin s = Skins.inWorld(p.getGameProfile());
        if (s != null) cir.setReturnValue(s);
    }
}
