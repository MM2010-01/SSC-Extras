package sscextras.client;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientEntityEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.entity.LivingEntity;
import sscextras.entities.player.TrackedComponentSync;

/** Connector can deliver initial CCA tracking data before the client entity exists. */
public final class TrackedComponentSyncClient {
    private TrackedComponentSyncClient() { }
    public static void register() {
        ClientEntityEvents.ENTITY_LOAD.register((entity, world) -> {
            if (!(entity instanceof LivingEntity) || !ClientPlayNetworking.canSend(TrackedComponentSync.REQUEST)) return;
            var buffer = PacketByteBufs.create(); buffer.writeVarInt(entity.getId());
            ClientPlayNetworking.send(TrackedComponentSync.REQUEST, buffer);
        });
    }
}
