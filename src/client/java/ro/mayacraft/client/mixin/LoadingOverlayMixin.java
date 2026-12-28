package ro.mayacraft.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.platform.NativeImage;
import java.io.FileNotFoundException;
import java.io.IOException;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.screens.LoadingOverlay;
import net.minecraft.client.renderer.texture.MipmapStrategy;
import net.minecraft.client.renderer.texture.TextureContents;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.client.renderer.texture.VanillaTextureProvider2d;
import net.minecraft.client.resources.metadata.texture.TextureMetadataSection;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Ecranul de incarcare cu logoul si culorile MayaCraft. */
@Mixin(LoadingOverlay.class)
abstract class LoadingOverlayMixin {
    @Unique private static final Identifier LOGO = Identifier.fromNamespaceAndPath("mayacraft", "textures/gui/incarcare.png");

    /** Se incarca direct din jar: la primul ecran, resursele modurilor nu sunt inca citite. */
    @Inject(method = "registerTextures", at = @At("TAIL"))
    private static void mayacraft$logo(TextureManager textures, CallbackInfo ci) {
        textures.registerProvider(LOGO, new VanillaTextureProvider2d() {
            @Override
            public TextureContents prepareState(ResourceManager manager, Identifier id) throws IOException {
                try (var in = LoadingOverlayMixin.class.getResourceAsStream("/assets/mayacraft/textures/gui/incarcare.png")) {
                    if (in == null) throw new FileNotFoundException(id.toString());
                    return new TextureContents(NativeImage.read(in), new TextureMetadataSection(true, true, MipmapStrategy.AUTO, 0));
                }
            }
        });
    }

    @ModifyExpressionValue(method = "extractRenderState", at = @At(value = "INVOKE", target = "Ljava/util/function/IntSupplier;getAsInt()I"))
    private int mayacraft$background(int color) {
        return 0xFF0B0E18;
    }

    /** Logoul Mojang are doua jumatati; in locul primei punem logoul nostru, iar a doua nu se mai deseneaza. */
    @WrapOperation(method = "extractRenderState", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;blit(Lnet/minecraft/client/gui/GuiPipeline;Lnet/minecraft/resources/Identifier;IIFFIIIIIII)V"))
    private void mayacraft$draw(GuiGraphicsExtractor g, GuiPipeline pipeline, Identifier texture, int x, int y, float u, float v, int w, int h, int uw, int vh, int tw, int th, int color, Operation<Void> original) {
        if (v != 0) return;
        int width = Math.min(g.guiWidth() / 2, 300), height = width * 260 / 380;
        g.blit(GuiPipeline.TEXTURED, LOGO, (g.guiWidth() - width) / 2, y + h / 2 - height / 2, 0, 0, width, height, 380, 260, 380, 260, color);
    }
}
