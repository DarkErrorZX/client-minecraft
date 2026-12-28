package ro.mayacraft.client.mixin;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import ro.mayacraft.client.ui.Ui;

/** Jungla animata si in spatele meniurilor jocului: setari, lumi, servere, incarcare. */
@Mixin(Screen.class)
abstract class ScreenMixin {
    @Shadow public int width;
    @Shadow public int height;

    @Inject(method = "renderPanorama", at = @At("HEAD"), cancellable = true)
    private void mayacraft$panorama(GuiGraphics g, float delta, CallbackInfo ci) {
        Ui.background(g, width, height, width / 2, height / 2);
        ci.cancel();
    }
}
