package sscextras.rituals;

import java.util.*;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Identifier;
import sscextras.events.NpcEvent;

/** Opt-in presentation for non-Guardian rituals; actor/control/checkpoint ownership stays with the event. */
public final class RitualView {
    public static final Identifier CHANNEL = new Identifier("ssc-extras", "ritual_view");
    private static final Map<ServerPlayerEntity, NpcEvent> OWNERS = new WeakHashMap<>();
    private RitualView() { }
    public static boolean active(ServerPlayerEntity player) { return OWNERS.containsKey(player); }
    public static void begin(ServerPlayerEntity player, NpcEvent event) {
        if (OWNERS.get(player) == event) return;
        if (OWNERS.containsKey(player)) throw new IllegalStateException("Ritual view already owned");
        OWNERS.put(player, event); send(player, true);
    }
    public static void end(ServerPlayerEntity player, NpcEvent event) {
        if (!OWNERS.remove(player, event)) return;
        send(player, false);
    }
    private static void send(ServerPlayerEntity player, boolean active) {
        if (player.networkHandler == null || player.isDisconnected()) return;
        var buffer = PacketByteBufs.create(); buffer.writeBoolean(active);
        ServerPlayNetworking.send(player, CHANNEL, buffer);
    }
}
