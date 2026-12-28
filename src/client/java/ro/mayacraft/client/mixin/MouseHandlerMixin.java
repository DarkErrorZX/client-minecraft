package ro.mayacraft.client.mixin;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.input.MouseButtonInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import ro.mayacraft.client.MayaCraftClient;

@Mixin(MouseHandler.class)
abstract class MouseHandlerMixin {
    @Inject(method = "onButton", at = @At("HEAD"))
    private void mayacraft$count(long window, MouseButtonInfo info, int action, CallbackInfo ci) {
        if (action != InputConstants.PRESS || Minecraft.getInstance().gui.screen() != null) return;
        if (info.button() == InputConstants.MOUSE_BUTTON_LEFT) MayaCraftClient.LEFT.click(System.currentTimeMillis());
        else if (info.button() == InputConstants.MOUSE_BUTTON_RIGHT) MayaCraftClient.RIGHT.click(System.currentTimeMillis());
    }
}
