package sscextras.client;

import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import sscextras.cart.CartEntity;
import sscextras.farm.*;
import sscextras.player.PlayerControl;

public final class FarmClient {
    private FarmClient() { }
    public static void register() { EntityOutlines.register(FarmClient::outline); }
    public static int outline(Entity entity) {
        var player = MinecraftClient.getInstance().player;
        return player != null && player.isAlive() && !player.isSpectator() && !player.isCreative()
                && entity instanceof CartEntity && entity.getWorld() == player.getWorld()
                && entity.getUuid().equals(((FarmPresentation)player).sscExtras$workCart())
                && FarmLabor.workTime(player.getWorld()) && !PlayerControl.active(player) && !FarmCommands.automatic(player)
                && !sscextras.statue.StatueBodies.locked(player) ? 0xffd940 : -1;
    }
}
