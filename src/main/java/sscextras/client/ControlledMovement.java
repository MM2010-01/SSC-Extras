package sscextras.client;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import sscextras.entities.player.PlayerControl;

/** Owner-client adapter for the shared server movement stream. State lives on that player. */
public final class ControlledMovement {
    public interface State {
        void sscExtras$controlTarget(double x, double y, double z, float yaw, float pitch, boolean onGround, boolean freeLook);
        void sscExtras$clearControlTarget();
    }
    private ControlledMovement() { }
    public static void register() {
        ClientPlayNetworking.registerGlobalReceiver(PlayerControl.MOVEMENT, (client, handler, buffer, sender) -> {
            int id = buffer.readVarInt();
            double x = buffer.readDouble(), y = buffer.readDouble(), z = buffer.readDouble();
            float yaw = buffer.readFloat(), pitch = buffer.readFloat();
            boolean onGround = buffer.readBoolean(), freeLook = buffer.readBoolean();
            client.execute(() -> {
                var player = client.player;
                if (client.getNetworkHandler() != handler || player == null || player.getId() != id) return;
                ((State)player).sscExtras$controlTarget(x, y, z, yaw, pitch, onGround, freeLook);
            });
        });
    }
}
