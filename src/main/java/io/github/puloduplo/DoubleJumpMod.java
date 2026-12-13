package io.github.puloduplo;

import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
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

    public DoubleJumpMod() {
        IEventBus modBus = FMLJavaModLoadingContext.get().getModEventBus();
        ITEMS.register(modBus);
        modBus.addListener(this::addToCreativeTab);
        ModNetwork.register();
    }

    private void addToCreativeTab(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.COMBAT) {
            event.accept(DOUBLE_JUMP_BOOTS);
        }
    }

    public static boolean isWearingBoots(LivingEntity entity) {
        return entity.getItemBySlot(EquipmentSlot.FEET).is(DOUBLE_JUMP_BOOTS.get());
    }
}
