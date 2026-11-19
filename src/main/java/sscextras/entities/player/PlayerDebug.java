package sscextras.entities.player;

import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Identifier;
import sscextras.entities.player.bodymorph.BodyMorphs;
import sscextras.entities.player.bodymorph.BodyMorphState;
import sscextras.entities.player.bodymorph.BodyParts;
import sscextras.items.morph.Stretchers;
import sscextras.items.trainer.QuadrupedalTrainer;

/** Hidden developer shortcuts; the existing player owners perform every mutation. */
public final class PlayerDebug {
    public static final Identifier ADJUST = new Identifier("ssc-extras", "debug_player_adjust");
    private PlayerDebug() { }
    public static void register() {
        ServerPlayNetworking.registerGlobalReceiver(ADJUST, (server, player, handler, buffer, sender) -> {
            if (buffer.readableBytes() != 1) return;
            int action = buffer.readUnsignedByte();
            server.execute(() -> adjust(player, action));
        });
    }
    public static boolean allowed(ServerPlayerEntity player) {
        return player.hasPermissionLevel(2) || player.getServer().isSingleplayer()
                && player.getServer().isHost(player.getGameProfile());
    }
    public static boolean adjust(ServerPlayerEntity player, int action) {
        if (!allowed(player) || !player.isAlive() || action < 0 || action > 7) return false;
        if (action < 2) PlayerMind.setPoints(player, PlayerMind.points(player) + (action == 0 ? 10 : -10));
        else if (action < 4) QuadrupedalTrainer.adjustTraining(player, (action == 2 ? -1 : 1) * (QuadrupedalTrainer.MAX_PROGRESS / 20));
        else {
            var part = action < 6 ? BodyParts.FACE : BodyParts.TAIL;
            var shape = action < 6 ? Stretchers.SNOUT_SHAPE : Stretchers.TAIL_SHAPE;
            var state = BodyMorphState.get(player);
            int amount = state.progress(part, shape) + (action % 2 == 0 ? -1 : 1) * (BodyMorphState.MAX_PROGRESS / 20);
            if (!BodyMorphs.advance(player, part, shape, amount)) return false;
            state.sync(player);
        }
        return true;
    }
}
