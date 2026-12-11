package com.xine.wompwomp;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.Optional;
import java.util.function.Supplier;

public final class WormNetwork {
    private static final String PROTOCOL_VERSION = "1";
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(WormWompWomp.MOD_ID, "main"),
            () -> PROTOCOL_VERSION,
            PROTOCOL_VERSION::equals,
            PROTOCOL_VERSION::equals
    );
    private static boolean registered;

    private WormNetwork() {
    }

    public static void register() {
        if (registered) {
            return;
        }
        CHANNEL.registerMessage(
                0,
                PartHitMessage.class,
                PartHitMessage::encode,
                PartHitMessage::decode,
                PartHitMessage::handle
        );
        registered = true;
    }

    public static void sendPartHit(int entityId) {
        CHANNEL.sendToServer(new PartHitMessage(entityId));
    }

    private static void processPartHit(PartHitMessage message, ServerPlayer player) {
        if (player == null || !player.isAlive() || player.isSpectator()) {
            return;
        }
        Entity target = player.level().getEntity(message.entityId());
        if (!(target instanceof BobbitWormEntity worm) || !worm.isAlive() || worm.isRemoved()) {
            return;
        }

        Vec3 origin = player.getEyePosition();
        Vec3 direction = player.getViewVector(1.0F);
        if (direction.lengthSqr() < 1.0E-10) {
            return;
        }
        double reach = player.isCreative() ? 6.0 : 3.0;
        Optional<WormHitboxRig.RayHit> selected = WormHitboxRig.raycastInteraction(
                worm,
                origin,
                direction,
                reach,
                1.0F
        );
        if (selected.isEmpty() || isBlockedByTerrain(player, origin, direction, reach, selected.get())) {
            return;
        }
        if (!worm.tryAcceptModelHit()) {
            return;
        }

        WormHitboxRig.RayHit hit = selected.get();
        double damage = WormHitboxRig.damageForPart(hit.segment(), hit.part(), hit.attachment());
        if (damage <= 0.0) {
            player.level().playSound(
                    null,
                    worm.getX(),
                    worm.getY(),
                    worm.getZ(),
                    SoundEvents.ANVIL_LAND,
                    SoundSource.BLOCKS,
                    0.45F,
                    1.35F
            );
            return;
        }
        worm.hurt(player.damageSources().playerAttack(player), (float) damage);
    }

    private static boolean isBlockedByTerrain(
            ServerPlayer player,
            Vec3 origin,
            Vec3 direction,
            double reach,
            WormHitboxRig.RayHit target
    ) {
        Vec3 end = origin.add(direction.normalize().scale(reach));
        BlockHitResult blockHit = player.level().clip(new ClipContext(
                origin,
                end,
                ClipContext.Block.OUTLINE,
                ClipContext.Fluid.NONE,
                player
        ));
        return blockHit.getType() != HitResult.Type.MISS
                && origin.distanceTo(blockHit.getLocation()) + 1.0E-4 < target.distance();
    }

    private record PartHitMessage(int entityId) {
        private static void encode(PartHitMessage message, FriendlyByteBuf buffer) {
            buffer.writeVarInt(message.entityId());
        }

        private static PartHitMessage decode(FriendlyByteBuf buffer) {
            return new PartHitMessage(buffer.readVarInt());
        }

        private static void handle(
                PartHitMessage message,
                Supplier<NetworkEvent.Context> contextSupplier
        ) {
            NetworkEvent.Context context = contextSupplier.get();
            context.enqueueWork(() -> processPartHit(message, context.getSender()));
            context.setPacketHandled(true);
        }
    }
}
