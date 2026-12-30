package ro.mayacraft.client.mixin;

import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.world.entity.Avatar;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import ro.mayacraft.client.cosmetic.AvatarLayers;

@Mixin(Avatar.class)
abstract class AvatarMixin implements AvatarLayers {
    @Shadow @Final protected static EntityDataAccessor<Byte> DATA_PLAYER_MODE_CUSTOMISATION;

    @Override
    public byte mayacraft$layers() {
        return ((Avatar) (Object) this).getEntityData().get(DATA_PLAYER_MODE_CUSTOMISATION);
    }

    @Override
    public void mayacraft$layers(byte layers) {
        ((Avatar) (Object) this).getEntityData().set(DATA_PLAYER_MODE_CUSTOMISATION, layers);
    }
}
