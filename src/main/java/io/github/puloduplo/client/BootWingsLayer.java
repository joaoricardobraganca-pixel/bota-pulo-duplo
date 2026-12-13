package io.github.puloduplo.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.puloduplo.DoubleJumpMod;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;

/** Desenha um par de asas atrás de cada bota. A bota em si é desenhada pelo próprio jogo. */
public class BootWingsLayer<T extends LivingEntity, M extends HumanoidModel<T>> extends RenderLayer<T, M> {
    public static final ModelLayerLocation MODEL =
            new ModelLayerLocation(new ResourceLocation(DoubleJumpMod.MOD_ID, "boot_wings"), "main");

    private static final ResourceLocation TEXTURE =
            new ResourceLocation(DoubleJumpMod.MOD_ID, "textures/entity/boot_wings.png");

    private final ModelPart rightBootWings;
    private final ModelPart leftBootWings;

    public BootWingsLayer(RenderLayerParent<T, M> parent, EntityModelSet models) {
        super(parent);
        ModelPart root = models.bakeLayer(MODEL);
        this.rightBootWings = root.getChild("right_boot");
        this.leftBootWings = root.getChild("left_boot");
    }

    public static LayerDefinition createModel() {
        MeshDefinition mesh = new MeshDefinition();
        // A asa de dentro abre menos, para não atravessar a outra perna.
        addWingPair(mesh.getRoot().addOrReplaceChild("right_boot", CubeListBuilder.create(), PartPose.ZERO), -1.0F);
        addWingPair(mesh.getRoot().addOrReplaceChild("left_boot", CubeListBuilder.create(), PartPose.ZERO), 1.0F);
        return LayerDefinition.create(mesh, 16, 16);
    }

    /** @param outward sentido do eixo X que aponta para fora do corpo */
    private static void addWingPair(PartDefinition boot, float outward) {
        CubeListBuilder wing = CubeListBuilder.create().texOffs(0, 0).addBox(0.0F, -6.0F, 0.0F, 0.0F, 8.0F, 8.0F);
        boot.addOrReplaceChild("outer_wing", wing,
                PartPose.offsetAndRotation(1.5F * outward, 10.0F, 2.8F, 0.0F, 0.9F * outward, 0.0F));
        boot.addOrReplaceChild("inner_wing", wing,
                PartPose.offsetAndRotation(-0.5F * outward, 10.0F, 2.8F, 0.0F, -0.15F * outward, 0.0F));
    }

    @Override
    public void render(PoseStack poseStack, MultiBufferSource buffers, int packedLight, T entity,
                       float limbSwing, float limbSwingAmount, float partialTick, float ageInTicks,
                       float netHeadYaw, float headPitch) {
        if (!DoubleJumpMod.isWearingBoots(entity)) {
            return;
        }
        boolean enchanted = entity.getItemBySlot(EquipmentSlot.FEET).hasFoil();
        VertexConsumer buffer = ItemRenderer.getArmorFoilBuffer(
                buffers, RenderType.entityCutout(TEXTURE), false, enchanted);

        M model = this.getParentModel();
        poseStack.pushPose();
        if (model.young) {
            // Mesmo ajuste que o jogo aplica ao corpo dos modelos pequenos.
            poseStack.scale(0.5F, 0.5F, 0.5F);
            poseStack.translate(0.0F, 1.5F, 0.0F);
        }
        renderOnLeg(poseStack, buffer, packedLight, model.rightLeg, this.rightBootWings);
        renderOnLeg(poseStack, buffer, packedLight, model.leftLeg, this.leftBootWings);
        poseStack.popPose();
    }

    private static void renderOnLeg(PoseStack poseStack, VertexConsumer buffer, int packedLight,
                                    ModelPart leg, ModelPart wings) {
        poseStack.pushPose();
        leg.translateAndRotate(poseStack);
        wings.render(poseStack, buffer, packedLight, OverlayTexture.NO_OVERLAY);
        poseStack.popPose();
    }
}
