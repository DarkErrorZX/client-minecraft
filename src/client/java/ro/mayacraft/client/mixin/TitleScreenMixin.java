package ro.mayacraft.client.mixin;

import net.minecraft.client.gui.GuiGraphics;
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

    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void mayacraft$render(GuiGraphics g, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        super.render(g, mouseX, mouseY, delta);
        ci.cancel();
    }

    @Inject(method = "renderBackground", at = @At("HEAD"), cancellable = true)
    private void mayacraft$background(GuiGraphics g, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        if (mayacraft$menu != null) mayacraft$menu.renderBackground(g, mouseX, mouseY);
        ci.cancel();
    }

    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
    private void mayacraft$click(MouseButtonEvent e, boolean twice, CallbackInfoReturnable<Boolean> cir) {
        cir.setReturnValue(super.mouseClicked(e, twice) || mayacraft$menu != null && e.button() == 0 && mayacraft$menu.click(e.x(), e.y()));
    }
}
