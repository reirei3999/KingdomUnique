package com.kingdomunique.mixin;

import com.kingdomunique.item.unique.GleipnirItem;
import net.minecraft.network.packet.c2s.play.PlayerMoveC2SPacket;
import net.minecraft.server.network.ServerPlayNetworkHandler;
import net.minecraft.server.network.ServerPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(ServerPlayNetworkHandler.class)
public abstract class GleipnirPlayerMoveMixin {
    @Shadow public ServerPlayerEntity player;

    @ModifyVariable(method = "onPlayerMove", at = @At("HEAD"), argsOnly = true)
    private PlayerMoveC2SPacket kingdomUnique$boundPlayerMovement(PlayerMoveC2SPacket packet) {
        if (!player.getServerWorld().getServer().isOnThread() || !packet.changesPosition()
                || !player.hasStatusEffect(GleipnirItem.BOUND)) {
            return packet;
        }
        double y = packet.getY(player.getY());
        if (!Double.isFinite(packet.getX(player.getX())) || !Double.isFinite(y)
                || !Double.isFinite(packet.getZ(player.getZ()))) {
            return packet;
        }
        return new PlayerMoveC2SPacket.Full(player.getX(), Math.min(y, player.getY()), player.getZ(),
                packet.getYaw(player.getYaw()), packet.getPitch(player.getPitch()), packet.isOnGround());
    }
}
