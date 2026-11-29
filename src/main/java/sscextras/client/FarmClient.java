package sscextras.client;

import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import sscextras.entities.cart.CartEntity;
import sscextras.events.farm.*;
import sscextras.entities.player.PlayerControl;

public final class FarmClient {
    private FarmClient() { }
    public static void register() {
        EntityOutlines.register(FarmClient::outline);
        FarmSight.register();
    }
    public static int outline(Entity entity) {
        var player = MinecraftClient.getInstance().player;
        if (player == null || entity.getWorld() != player.getWorld() || !player.isAlive() || player.isSpectator()) return -1;
        if (FarmStorage.isFarmer(entity)) return FarmSight.active(player) ? FarmSight.FARMER : -1;
        if (!(entity instanceof CartEntity cart)) return -1;
        boolean assigned = entity.getUuid().equals(((FarmPresentation)player).sscExtras$workCart());
        if (FarmSight.active(player)) return assigned || cart.hauler() == player ? FarmSight.CART : -1;
        return assigned && !player.isCreative()
                && FarmLabor.workTime(player.getWorld()) && !PlayerControl.active(player) && !FarmCommands.automatic(player)
                && !sscextras.entities.petrification.StatueBodies.locked(player) ? 0xffd940 : -1;
    }
}
