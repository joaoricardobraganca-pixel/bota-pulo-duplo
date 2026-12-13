package io.github.puloduplo.client;

import io.github.puloduplo.DoubleJumpMod;
import io.github.puloduplo.client.mp3.MusicLibrary;
import net.minecraft.client.renderer.entity.ArmorStandRenderer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.world.entity.EntityType;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

@Mod.EventBusSubscriber(modid = DoubleJumpMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class ClientSetup {
    private ClientSetup() {
    }

    @SubscribeEvent
    public static void registerLayerDefinitions(EntityRenderersEvent.RegisterLayerDefinitions event) {
        event.registerLayerDefinition(BootWingsLayer.MODEL, BootWingsLayer::createModel);
    }

    @SubscribeEvent
    public static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(DoubleJumpMod.GOLDEN_ARROW_ENTITY.get(), GoldenArrowRenderer::new);
    }

    /** Cria a pasta Music já na primeira vez que o jogo abre com o mod. */
    @SubscribeEvent
    public static void onClientSetup(FMLClientSetupEvent event) {
        MusicLibrary.rescan();
    }

    @SubscribeEvent
    public static void addLayers(EntityRenderersEvent.AddLayers event) {
        for (String skin : event.getSkins()) {
            PlayerRenderer playerRenderer = event.getSkin(skin);
            if (playerRenderer != null) {
                playerRenderer.addLayer(new BootWingsLayer<>(playerRenderer, event.getEntityModels()));
            }
        }
        ArmorStandRenderer armorStandRenderer = event.getRenderer(EntityType.ARMOR_STAND);
        if (armorStandRenderer != null) {
            armorStandRenderer.addLayer(new BootWingsLayer<>(armorStandRenderer, event.getEntityModels()));
        }
    }
}
