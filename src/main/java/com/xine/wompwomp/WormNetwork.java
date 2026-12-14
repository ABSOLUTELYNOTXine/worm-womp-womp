package com.xine.wompwomp;

import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.network.NetworkDirection;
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
                PlayerAttackRequest.class,
                (message, buffer) -> {
                },
                buffer -> new PlayerAttackRequest(),
                PlayerAttackRequest::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER)
        );
        registered = true;
    }

    public static void sendAttackRequest() {
        CHANNEL.sendToServer(new PlayerAttackRequest());
    }

    public record PlayerAttackRequest() {
        private static void handle(
                PlayerAttackRequest message,
                Supplier<NetworkEvent.Context> contextSupplier
        ) {
            NetworkEvent.Context context = contextSupplier.get();
            context.enqueueWork(() -> {
                if (context.getSender() != null) {
                    WormMeleeHandler.handleServerAttack(context.getSender());
                }
            });
            context.setPacketHandled(true);
        }
    }
}
