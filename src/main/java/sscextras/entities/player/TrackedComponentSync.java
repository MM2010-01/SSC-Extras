package sscextras.entities.player;

import dev.onyxstudios.cca.api.v3.component.ComponentKey;
import dev.onyxstudios.cca.api.v3.component.ComponentProvider;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.entity.LivingEntity;
import net.minecraft.util.Identifier;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/** Reuses native CCA packets once a tracked entity actually exists on the client. */
public final class TrackedComponentSync {
    public static final Identifier REQUEST = new Identifier("ssc-extras", "entity_components_ready");
    private record Entry(ComponentKey<?> key, Predicate<LivingEntity> relevant) { }
    private static final List<Entry> ENTRIES = new ArrayList<>();
    private TrackedComponentSync() { }
    /** Common initialization only; the component remains the sole state and serialization owner. */
    public static void include(ComponentKey<?> key, Predicate<LivingEntity> relevant) {
        ENTRIES.add(new Entry(key, relevant));
    }
    public static void register() {
        ServerPlayNetworking.registerGlobalReceiver(REQUEST, (server, player, handler, buffer, response) -> {
            if (buffer.readableBytes() < 1 || buffer.readableBytes() > 5) return;
            int id = buffer.readVarInt();
            server.execute(() -> {
                if (!(player.getWorld().getEntityById(id) instanceof LivingEntity living)) return;
                if (living != player && !PlayerLookup.tracking(living).contains(player)) return;
                for (var entry : ENTRIES) if (entry.relevant.test(living))
                    entry.key.syncWith(player, (ComponentProvider)living);
            });
        });
    }
}
