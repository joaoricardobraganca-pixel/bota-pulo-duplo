package io.github.puloduplo;

import java.util.function.Supplier;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

/** Enviado pelo cliente quando o jogador pula no ar. Não carrega dados. */
public class DoubleJumpPacket {
    public static void encode(DoubleJumpPacket packet, FriendlyByteBuf buffer) {
    }

    public static DoubleJumpPacket decode(FriendlyByteBuf buffer) {
        return new DoubleJumpPacket();
    }

    public static void handle(DoubleJumpPacket packet, Supplier<NetworkEvent.Context> contextSupplier) {
        NetworkEvent.Context context = contextSupplier.get();
        context.enqueueWork(() -> {
            ServerPlayer player = context.getSender();
            if (player != null && player.isAlive() && !player.isSpectator() && !player.onGround()
                    && DoubleJumpMod.isWearingBoots(player)) {
                // O dano de queda passa a contar a partir do segundo pulo.
                player.resetFallDistance();
                // Criada no servidor para que todos os jogadores por perto vejam a fumaça.
                player.serverLevel().sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE,
                        player.getX(), player.getY() - 0.1D, player.getZ(),
                        8, 0.25D, 0.05D, 0.25D, 0.01D);
            }
        });
        context.setPacketHandled(true);
    }
}
