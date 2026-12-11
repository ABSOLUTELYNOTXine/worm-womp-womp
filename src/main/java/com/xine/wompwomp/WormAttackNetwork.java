package com.xine.wompwomp;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.function.Supplier;

public final class WormAttackNetwork {
    private static final String PROTOCOL = "1";
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(WormWompWomp.MOD_ID, "main"),
            () -> PROTOCOL,
            PROTOCOL::equals,
            PROTOCOL::equals
    );
    private static boolean registered;

    private WormAttackNetwork() {
    }

    public static void register() {
        if (registered) {
            return;
        }
        registered = true;
        CHANNEL.registerMessage(
                0,
                AttackMessage.class,
                AttackMessage::encode,
                AttackMessage::decode,
                AttackMessage::handle
        );
    }

    public static void sendAttack(int entityId) {
        CHANNEL.sendToServer(new AttackMessage(entityId));
    }

    private record AttackMessage(int entityId) {
        private static void encode(AttackMessage message, FriendlyByteBuf buffer) {
            buffer.writeVarInt(message.entityId());
        }

        private static AttackMessage decode(FriendlyByteBuf buffer) {
            return new AttackMessage(buffer.readVarInt());
        }

        private static void handle(
                AttackMessage message,
                Supplier<NetworkEvent.Context> contextSupplier
        ) {
            NetworkEvent.Context context = contextSupplier.get();
            context.enqueueWork(() -> {
                ServerPlayer sender = context.getSender();
                if (sender != null) {
                    WormAttackHandler.tryAttack(sender, message.entityId());
                }
            });
            context.setPacketHandled(true);
        }
    }
}
