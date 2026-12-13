package io.github.puloduplo;

import io.github.puloduplo.client.mp3.Mp3Screen;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;

public class Mp3Item extends Item {
    public Mp3Item(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        if (level.isClientSide) {
            // O DistExecutor evita que um servidor dedicado carregue a classe da tela.
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> Mp3Screen.open());
        }
        return InteractionResultHolder.consume(player.getItemInHand(hand));
    }
}
