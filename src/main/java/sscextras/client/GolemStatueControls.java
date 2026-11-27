package sscextras.client;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import sscextras.entities.golem.GolemStatues;

public final class GolemStatueControls {
    private GolemStatueControls() { }
    public static void register() {
        net.fabricmc.fabric.api.client.screen.v1.ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            if (!(screen instanceof net.minecraft.client.gui.screen.GameMenuScreen
                    || screen instanceof net.minecraft.client.gui.screen.SleepingChatScreen)
                    || client.player == null || !sscextras.entities.guardian.GuardianSleep.canSkipDay(client.player)
                    || client.getNetworkHandler() == null || client.getNetworkHandler().getPlayerList().size() != 1
                    || !ClientPlayNetworking.canSend(GolemStatues.NEXT_DAY)) return;
            long day = Math.floorDiv(client.world.getTimeOfDay(), 24000);
            var label = sscextras.entities.player.Announce.readable(net.minecraft.text.Text.translatable("gui.ssc-extras.pedestal.next_day"));
            var button = net.minecraft.client.gui.widget.ButtonWidget.builder(label, pressed -> {
                var packet = PacketByteBufs.create();
                packet.writeLong(day);
                ClientPlayNetworking.send(GolemStatues.NEXT_DAY, packet);
                client.setScreen(null);
            }).dimensions(5, 5, client.textRenderer.getWidth(label) + 20, 20).build();
            net.fabricmc.fabric.api.client.screen.v1.Screens.getButtons(screen).add(button);
        });
        var key = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.ssc-extras.statue_mode", InputUtil.Type.KEYSYM,
                org.lwjgl.glfw.GLFW.GLFW_KEY_P, "category.ssc-extras"));
        ClientTickEvents.START_CLIENT_TICK.register(client -> {
            while (key.wasPressed()) {
                if (client.player == null || client.currentScreen != null) continue;
                var form = sscextras.entities.golem.AbstractGolemForm.get(client.player);
                boolean sharedSocialKey = KeyBindingHelper.getBoundKeyOf(key).equals(KeyBindingHelper.getBoundKeyOf(client.options.socialInteractionsKey));
                if (client.player.isSpectator() || form == null || !form.supportsStatueControl() || !ClientPlayNetworking.canSend(GolemStatues.TOGGLE)) {
                    if (sharedSocialKey) {
                        var social = (sscextras.mixin.GolemStatueKeyAccessor)client.options.socialInteractionsKey;
                        if (social.sscExtras$queuedPresses() == 0) social.sscExtras$queuedPresses(1);
                    }
                    continue;
                }
                // Vanilla also defaults Social Interactions to P. Consume that matching press only for a golem toggle.
                if (sharedSocialKey)
                    while (client.options.socialInteractionsKey.wasPressed()) { }
                ClientPlayNetworking.send(GolemStatues.TOGGLE, PacketByteBufs.create());
            }
        });
    }
}
