package ro.mayacraft.client.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.input.MouseButtonInfo;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import ro.mayacraft.client.MayaCraftClient;

@Mixin(MouseHandler.class)
abstract class MouseHandlerMixin {
    @Inject(method = "onButton", at = @At("HEAD"))
    private void mayacraft$count(long window, MouseButtonInfo info, int action, CallbackInfo ci) {
        if (action != GLFW.GLFW_PRESS || Minecraft.getInstance().screen != null) return;
        if (info.button() == GLFW.GLFW_MOUSE_BUTTON_LEFT) MayaCraftClient.LEFT.click(System.currentTimeMillis());
        else if (info.button() == GLFW.GLFW_MOUSE_BUTTON_RIGHT) MayaCraftClient.RIGHT.click(System.currentTimeMillis());
    }
}
