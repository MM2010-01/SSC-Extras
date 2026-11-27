package sscextras.entities.golem;

import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.util.Identifier;

public final class GolemStatues {
    public static final Identifier TOGGLE = DrakeGolem.id("golem_statue_toggle");
    public static final Identifier NEXT_DAY = DrakeGolem.id("pedestal_next_day");
    private GolemStatues() { }
    public static void register() {
        ServerPlayNetworking.registerGlobalReceiver(NEXT_DAY, (server, player, handler, buffer, sender) -> {
            if (buffer.readableBytes() != Long.BYTES) return;
            long day = buffer.readLong();
            server.execute(() -> sscextras.entities.guardian.GuardianSleep.nextDay(player, day));
        });
        ServerPlayNetworking.registerGlobalReceiver(TOGGLE, (server, player, handler, buffer, sender) -> {
            if (buffer.readableBytes() != 0) return;
            server.execute(() -> {
                var form = AbstractGolemForm.get(player);
                if (form != null && form.supportsStatueControl() && !sscextras.items.statue.StatueCrates.packed(player)) form.toggleStatue(player);
            });
        });
    }
}
