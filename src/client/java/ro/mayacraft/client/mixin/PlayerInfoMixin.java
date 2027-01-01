package ro.mayacraft.client.mixin;

import com.mojang.authlib.GameProfile;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.world.entity.player.PlayerSkin;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import ro.mayacraft.client.cosmetic.Skins;

/** Aceleasi skinuri si la capetele din lista Tab. */
@Mixin(PlayerInfo.class)
abstract class PlayerInfoMixin {
    @Shadow @Final private GameProfile profile;

    @Inject(method = "getSkin", at = @At("HEAD"), cancellable = true)
    private void mayacraft$seen(CallbackInfoReturnable<PlayerSkin> cir) {
        PlayerSkin s = Skins.seen(profile);
        if (s != null) cir.setReturnValue(s);
    }
}
