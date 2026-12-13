package io.github.puloduplo.client.mp3;

import io.github.puloduplo.DoubleJumpMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.sound.PlaySoundEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Liga o tocador ao jogo: pausa no clique esquerdo e parada quando o MP3 sai do inventário. */
@Mod.EventBusSubscriber(modid = DoubleJumpMod.MOD_ID, value = Dist.CLIENT)
public final class Mp3Events {
    /** Ao trocar de dimensão, o inventário do cliente fica vazio até o servidor reenviar os itens. */
    private static final int NEW_PLAYER_GRACE_TICKS = 100;

    private static boolean attackWasDown;
    private static LocalPlayer lastPlayer;
    private static int graceTicks;

    private Mp3Events() {
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        attackWasDown = minecraft.options.keyAttack.isDown();
        Mp3Player.tick();

        LocalPlayer player = minecraft.player;
        if (player == null || Mp3Player.current() == null) {
            lastPlayer = player;
            return;
        }
        if (player != lastPlayer) {
            lastPlayer = player;
            graceTicks = NEW_PLAYER_GRACE_TICKS;
        }
        if (!player.isAlive()) {
            Mp3Player.stop();
        } else if (hasMp3(player)) {
            graceTicks = 0;
        } else if (graceTicks > 0) {
            graceTicks--;
        } else {
            Mp3Player.stop();
        }
    }

    static boolean hasMp3(LocalPlayer player) {
        // O item preso ao cursor conta, para poder mudá-lo de lugar no inventário sem cortar a música.
        if (isMp3(player.containerMenu.getCarried())) {
            return true;
        }
        Inventory inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            if (isMp3(inventory.getItem(slot))) {
                return true;
            }
        }
        return false;
    }

    private static boolean isMp3(ItemStack stack) {
        return stack.is(DoubleJumpMod.MP3_PLAYER.get());
    }

    /** O jogo repete este evento enquanto o botão fica apertado; só o primeiro deve pausar. */
    @SubscribeEvent
    public static void onAttack(InputEvent.InteractionKeyMappingTriggered event) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (!event.isAttack() || player == null || !isMp3(player.getMainHandItem())) {
            return;
        }
        event.setCanceled(true);
        event.setSwingHand(false);
        if (!attackWasDown) {
            attackWasDown = true;
            Mp3Player.togglePause();
        }
    }

    /** Silencia a música de fundo do jogo enquanto o MP3 toca. */
    @SubscribeEvent
    public static void onPlaySound(PlaySoundEvent event) {
        if (Mp3Player.isPlaying() && event.getSound() != null
                && event.getSound().getSource() == SoundSource.MUSIC) {
            event.setSound(null);
        }
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        Mp3Player.stop();
    }
}
