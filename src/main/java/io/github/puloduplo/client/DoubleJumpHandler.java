package io.github.puloduplo.client;

import io.github.puloduplo.DoubleJumpMod;
import io.github.puloduplo.DoubleJumpPacket;
import io.github.puloduplo.ModNetwork;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = DoubleJumpMod.MOD_ID, value = Dist.CLIENT)
public final class DoubleJumpHandler {
    private static final double JUMP_SPEED = 0.42D; // a mesma força do pulo normal

    private static boolean jumpWasDown;
    private static boolean wasAirborne;
    private static boolean alreadyUsed;

    private DoubleJumpHandler() {
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            jumpWasDown = false;
            wasAirborne = false;
            alreadyUsed = false;
            return;
        }

        boolean jumpIsDown = player.input.jumping;
        boolean airborne = !player.onGround() && !player.isInWater() && !player.isInLava()
                && !player.onClimbable() && !player.isPassenger();
        if (!airborne) {
            alreadyUsed = false;
        }

        // wasAirborne evita que o primeiro pulo, que sai do chão neste mesmo tick, conte como o segundo.
        boolean pressedInAir = jumpIsDown && !jumpWasDown && airborne && wasAirborne;
        if (pressedInAir && !alreadyUsed && !player.isSpectator() && !player.getAbilities().flying
                && !player.isFallFlying() && DoubleJumpMod.isWearingBoots(player)) {
            alreadyUsed = true;
            jump(player);
        }

        jumpWasDown = jumpIsDown;
        wasAirborne = airborne;
    }

    private static void jump(LocalPlayer player) {
        double speed = JUMP_SPEED;
        MobEffectInstance jumpBoost = player.getEffect(MobEffects.JUMP);
        if (jumpBoost != null) {
            speed += 0.1D * (jumpBoost.getAmplifier() + 1);
        }
        Vec3 movement = player.getDeltaMovement();
        player.setDeltaMovement(movement.x, speed, movement.z);
        player.resetFallDistance();
        ModNetwork.CHANNEL.sendToServer(new DoubleJumpPacket());
    }
}
