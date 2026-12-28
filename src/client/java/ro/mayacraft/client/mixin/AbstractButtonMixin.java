package ro.mayacraft.client.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import ro.mayacraft.client.ui.Ui;

/** Text maro pe butoanele crem ale jocului, doar cat timp pachetul MayaCraft UI este pornit. */
@Mixin(AbstractButton.class)
abstract class AbstractButtonMixin {
    @ModifyArg(method = "extractDefaultLabel", index = 1, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/components/AbstractButton;extractScrollingStringOverContents(Lnet/minecraft/client/gui/ActiveTextCollector;Lnet/minecraft/network/chat/Component;I)V"))
    private Component mayacraft$ink(Component text) {
        AbstractButton self = (AbstractButton) (Object) this;
        if (!self.active || text.getStyle().getColor() != null
                || Minecraft.getInstance().getResourcePackRepository().getSelectedIds().stream().noneMatch(id -> id.contains("mayacraft_ui"))) return text;
        return text.copy().withColor(Ui.INK & 0xFFFFFF).withoutShadow();
    }
}
