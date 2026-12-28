package ro.mayacraft.client.mixin;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import ro.mayacraft.client.ui.MainMenu;

/** Pastram clasa TitleScreen, ca jocul si celelalte moduri sa o recunoasca, dar cu meniul nostru. */
@Mixin(TitleScreen.class)
abstract class TitleScreenMixin extends Screen {
    @Unique private MainMenu mayacraft$menu;

    private TitleScreenMixin(Component title) {
        super(title);
    }

    @Inject(method = "init", at = @At("HEAD"), cancellable = true)
    private void mayacraft$init(CallbackInfo ci) {
        if (mayacraft$menu == null) mayacraft$menu = new MainMenu(this);
        mayacraft$menu.init(this::addRenderableWidget);
        ci.cancel();
    }

    @Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
    private void mayacraft$render(GuiGraphicsExtractor g, CallbackInfo ci) {
        super.extractRenderState(g);
        ci.cancel();
    }

    @Inject(method = "extractBackground", at = @At("HEAD"), cancellable = true)
    private void mayacraft$background(GuiGraphicsExtractor g, CallbackInfo ci) {
        if (mayacraft$menu != null) mayacraft$menu.renderBackground(g, g.mouseX(), g.mouseY());
        ci.cancel();
    }

    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
    private void mayacraft$click(MouseButtonEvent e, boolean twice, CallbackInfoReturnable<Boolean> cir) {
        cir.setReturnValue(super.mouseClicked(e, twice) || mayacraft$menu != null && e.button() == InputConstants.MOUSE_BUTTON_LEFT && mayacraft$menu.click(e.x(), e.y()));
    }
}
