package ro.mayacraft.test.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/** Pe calculatoare fara placa video lumea de proba se incarca mai greu decat limita Fabric de 1200 de tick-uri. */
@Pseudo
@Mixin(targets = "net.fabricmc.fabric.impl.client.gametest.util.ClientGameTestImpl", remap = false)
abstract class WorldLoadTimeoutMixin {
    @ModifyConstant(method = "waitForWorldLoad", constant = @Constant(intValue = 1200), remap = false)
    private static int mayacraft$patience(int old) {
        return 6000;
    }
}
