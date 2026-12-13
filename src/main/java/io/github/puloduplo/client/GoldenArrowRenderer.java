package io.github.puloduplo.client;

import io.github.puloduplo.DoubleJumpMod;
import io.github.puloduplo.GoldenArrowEntity;
import net.minecraft.client.renderer.entity.ArrowRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;

public class GoldenArrowRenderer extends ArrowRenderer<GoldenArrowEntity> {
    private static final ResourceLocation TEXTURE =
            new ResourceLocation(DoubleJumpMod.MOD_ID, "textures/entity/projectiles/golden_arrow.png");

    public GoldenArrowRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public ResourceLocation getTextureLocation(GoldenArrowEntity arrow) {
        return TEXTURE;
    }
}
