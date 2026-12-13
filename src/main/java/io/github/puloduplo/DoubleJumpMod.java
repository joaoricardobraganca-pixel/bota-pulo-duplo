package io.github.puloduplo;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArmorMaterials;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

@Mod(DoubleJumpMod.MOD_ID)
public class DoubleJumpMod {
    public static final String MOD_ID = "pulo_duplo";

    private static final DeferredRegister<Item> ITEMS =
            DeferredRegister.create(ForgeRegistries.ITEMS, MOD_ID);

    // Usar o material IRON dá a mesma proteção, durabilidade e textura equipada da bota de ferro.
    public static final RegistryObject<Item> DOUBLE_JUMP_BOOTS = ITEMS.register("double_jump_boots",
            () -> new ArmorItem(ArmorMaterials.IRON, ArmorItem.Type.BOOTS, new Item.Properties()));

    public static final RegistryObject<Item> GOLDEN_ARROW = ITEMS.register("golden_arrow",
            () -> new GoldenArrowItem(new Item.Properties()));

    public static final RegistryObject<Item> MP3_PLAYER = ITEMS.register("mp3_player",
            () -> new Mp3Item(new Item.Properties().stacksTo(1)));

    private static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, MOD_ID);

    public static final RegistryObject<EntityType<GoldenArrowEntity>> GOLDEN_ARROW_ENTITY =
            ENTITIES.register("golden_arrow", () -> EntityType.Builder
                    .<GoldenArrowEntity>of(GoldenArrowEntity::new, MobCategory.MISC)
                    .sized(0.5F, 0.5F)
                    .clientTrackingRange(4)
                    .updateInterval(20)
                    .build("golden_arrow"));

    public DoubleJumpMod() {
        IEventBus modBus = FMLJavaModLoadingContext.get().getModEventBus();
        ITEMS.register(modBus);
        ENTITIES.register(modBus);
        modBus.addListener(this::addToCreativeTab);
        ModNetwork.register();
    }

    private void addToCreativeTab(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.COMBAT) {
            event.accept(DOUBLE_JUMP_BOOTS);
            event.accept(GOLDEN_ARROW);
        } else if (event.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) {
            event.accept(MP3_PLAYER);
        }
    }

    public static boolean isWearingBoots(LivingEntity entity) {
        return entity.getItemBySlot(EquipmentSlot.FEET).is(DOUBLE_JUMP_BOOTS.get());
    }
}
