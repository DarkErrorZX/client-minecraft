package ro.mayacraft.client.mixin;

import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.player.PlayerSkin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import ro.mayacraft.client.cosmetic.Skins;

/** Skinul tau din client se vede si in joc, inclusiv pe mana; la fel si ale celorlalti, cand serverul nu le stie. */
@Mixin(AbstractClientPlayer.class)
abstract class AbstractClientPlayerMixin {
    @Inject(method = "getSkin", at = @At("HEAD"), cancellable = true)
    private void mayacraft$own(CallbackInfoReturnable<PlayerSkin> cir) {
        PlayerSkin s = Skins.seen(((AbstractClientPlayer) (Object) this).getGameProfile());
        if (s != null) cir.setReturnValue(s);
    }
}
