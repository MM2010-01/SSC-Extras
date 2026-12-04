package sscextras.entities.guardian;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.entity.ItemEntity;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.ItemStack;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.server.network.ServerPlayNetworkHandler;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Identifier;
import sscextras.events.guardian.GuardianWorldState;
import sscextras.items.collar.AccessoryEquipment;
import sscextras.items.inventory.TrackedItemLocations;

/** Creative sends slot replacements and drops, but keeps the carried cursor entirely client-side. */
public final class CreativeCoreRemoval {
    public static final Identifier CURSOR = RuneboundGuardian.id("core_cursor");
    private static final Map<ServerPlayNetworkHandler, Set<UUID>> pending = new HashMap<>();
    private CreativeCoreRemoval() { }

    static void register() {
        ServerPlayNetworking.registerGlobalReceiver(CURSOR, (server, player, handler, buf, sender) -> {
            var id = buf.readUuid();
            server.execute(() -> {
                var checks = pending.get(handler);
                if (checks == null || !checks.remove(id)) return;
                if (checks.isEmpty()) pending.remove(handler);
                finish(handler.player, id);
            });
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            // The local Creative cursor ceases to exist. Saved inventory and transfers still count.
            var checks = pending.remove(handler);
            if (checks != null) checks.forEach(id -> finish(handler.player, id));
        });
    }

    public static void replaced(ServerPlayerEntity carrier, ItemStack before, ItemStack after) {
        GuardianCores.forEachCore(before, core -> {
            var id = GuardianCores.id(core);
            if (!TrackedItemLocations.containsCore(after, id)) request(carrier, id);
        }, 0);
    }

    /** Establish custody before the next inventory tick, including a full Creative inventory
     * where vanilla consumes the pickup without keeping the stack. */
    public static void pickedUp(ServerPlayerEntity carrier, ItemEntity item) {
        if (!carrier.isCreative() || !item.isRemoved()) return;
        GuardianCores.forEachCore(item.getStack(), core -> {
            var id = GuardianCores.id(core);
            var record = GuardianWorldState.get(carrier.getServer()).cores.get(id);
            if (record == null || !item.getUuid().equals(record.holder)) return;
            GuardianCores.observeIdentity(id, carrier, "entity");
            if (!contains(carrier.getInventory(), id)) request(carrier, id);
        }, 0);
    }

    /** Explicit /kill can recheck a player-carried core lost before this fix.
     * A missing entity, offline carrier or unloaded container is no evidence of deletion. */
    static void checkFormerCarrier(ServerPlayerEntity owner, GuardianWorldState.Core record) {
        if (record == null || record.holder == null || !"entity".equals(record.location)) return;
        var carrier = owner.getServer().getPlayerManager().getPlayer(record.holder);
        if (carrier != null && !holds(carrier, record.id)) request(carrier, record.id);
    }

    private static boolean tracked(ServerPlayerEntity carrier, UUID id) {
        var record = GuardianWorldState.get(carrier.getServer()).cores.get(id);
        return record != null && !record.destroyed && "entity".equals(record.location)
                && carrier.getUuid().equals(record.holder);
    }

    private static void request(ServerPlayerEntity carrier, UUID id) {
        if (!tracked(carrier, id) || !ServerPlayNetworking.canSend(carrier, CURSOR)) return;
        if (!pending.computeIfAbsent(carrier.networkHandler, ignored -> new HashSet<>()).add(id)) return;
        var buf = PacketByteBufs.create();
        buf.writeUuid(id);
        ServerPlayNetworking.send(carrier, CURSOR, buf);
    }

    private static void finish(ServerPlayerEntity carrier, UUID id) {
        if (!tracked(carrier, id) || holds(carrier, id)) return;
        // Another player may have received the same core before their first inventory tick.
        var server = carrier.getServer();
        for (var other : server.getPlayerManager().getPlayerList())
            if (other != carrier && holds(other, id)) return;
        GuardianCores.destroyCore(server, id);
    }

    private static boolean holds(ServerPlayerEntity player, UUID id) {
        if (contains(player.getInventory(), id) || contains(player.getEnderChestInventory(), id)
                || contains(player.playerScreenHandler, id)
                || player.currentScreenHandler != player.playerScreenHandler && contains(player.currentScreenHandler, id)) return true;
        var io = AccessoryEquipment.slots();
        if (io == null) return false;
        var slots = AccessoryEquipment.backend() == null ? io.getEntitySlots(player) : AccessoryEquipment.backend().allSlots(player);
        for (var stacks : slots.values()) for (var stack : stacks)
            if (TrackedItemLocations.containsCore(stack, id)) return true;
        return false;
    }

    private static boolean contains(Inventory inventory, UUID id) {
        for (int i = 0; i < inventory.size(); i++)
            if (TrackedItemLocations.containsCore(inventory.getStack(i), id)) return true;
        return false;
    }

    private static boolean contains(ScreenHandler screen, UUID id) {
        if (TrackedItemLocations.containsCore(screen.getCursorStack(), id)) return true;
        for (var slot : screen.slots) if (TrackedItemLocations.containsCore(slot.getStack(), id)) return true;
        return false;
    }
}
