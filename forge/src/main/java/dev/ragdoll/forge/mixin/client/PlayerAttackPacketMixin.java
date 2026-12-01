package dev.ragdoll.forge.mixin.client;

import dev.ragdoll.forge.client.MeleePicking;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MultiPlayerGameMode.class)
abstract class PlayerAttackPacketMixin {
    @Shadow @Final private ClientPacketListener connection;

    @Inject(method = "attack", at = @At("HEAD"))
    private void activeragdoll$sendLookForBodyAttack(Player player, Entity target, CallbackInfo ci) {
        // An attack can be sent before the client tick that would normally send its new look angle.
        if (MeleePicking.hasPose(target)) {
            connection.send(new ServerboundMovePlayerPacket.Rot(player.getYRot(), player.getXRot(), player.onGround()));
        }
    }
}
