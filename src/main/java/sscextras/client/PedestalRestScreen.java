package sscextras.client;

import static net.minecraft.SharedConstants.TICKS_PER_IN_GAME_DAY;
import java.util.HashSet;
import java.util.Set;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.SleepingChatScreen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.text.Text;
import net.minecraft.text.TranslatableTextContent;
import sscextras.entities.golem.DrakeGolemBody;
import sscextras.entities.golem.GolemStatues;
import sscextras.entities.guardian.GuardianSleep;
import sscextras.entities.player.Announce;

/** Daytime pedestal rest has no vanilla sleep screen. At night Minecraft owns the screen and waking. */
final class PedestalRestScreen extends Screen {
    private static final Text LEAVE = Announce.readable(Text.translatable("gui.ssc-extras.pedestal.leave"));
    private static ClientPlayerEntity shownFor;
    private final KeyBinding statueKey;
    private final Set<InputUtil.Key> heldOnEntry = new HashSet<>();

    private PedestalRestScreen(KeyBinding statueKey) {
        super(LEAVE);
        this.statueKey = statueKey;
    }

    static void register(KeyBinding statueKey) {
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            if (!(screen instanceof SleepingChatScreen)) return;
            var buttons = Screens.getButtons(screen);
            var leave = buttons.stream().filter(widget -> widget.getMessage().getContent() instanceof TranslatableTextContent label
                            && label.getKey().equals("multiplayer.stopSleeping"))
                    .findFirst().orElse(null);
            if (leave == null) return;
            var skip = nextDayButton(client, leave);
            buttons.add(skip);
            updateSleepButton(client, skip);
            ScreenEvents.afterTick(screen).register(ignored -> updateSleepButton(client, skip));
            // With chat hidden, vanilla renders only its Leave Bed button.
            ScreenEvents.afterRender(screen).register((ignored, context, x, y, delta) -> {
                if (!client.getChatRestriction().allowsChat(client.isInSingleplayer())) skip.render(context, x, y, delta);
            });
        });
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (!available(client)) {
                shownFor = null;
                if (client.currentScreen instanceof PedestalRestScreen) client.setScreen(null);
            } else if (client.player.isSleeping()) {
                shownFor = client.player;
                if (client.currentScreen instanceof PedestalRestScreen) client.setScreen(new SleepingChatScreen());
            } else if (client.currentScreen == null && shownFor != client.player) {
                shownFor = client.player;
                client.setScreen(new PedestalRestScreen(statueKey));
            }
        });
    }

    private static boolean available(MinecraftClient client) {
        return client.player != null && GuardianSleep.canSkipDay(client.player) && client.getNetworkHandler() != null
                && (GuardianSleep.postRaidRest(client.player) || client.getNetworkHandler().getPlayerList().size() == 1)
                && ClientPlayNetworking.canSend(GolemStatues.NEXT_DAY);
    }

    private static void updateSleepButton(MinecraftClient client, ButtonWidget skip) {
        skip.visible = available(client);
        if (skip.visible && GuardianSleep.postRaidRest(client.player)) skip.active = !GuardianSleep.confirmedNightVote(client.player);
    }

    private static ButtonWidget nextDayButton(MinecraftClient client, ClickableWidget leave) {
        var label = Announce.readable(Text.translatable("gui.ssc-extras.pedestal.next_day"));
        return ButtonWidget.builder(label, button -> {
            if (!available(client)) return;
            var packet = PacketByteBufs.create();
            packet.writeLong(Math.floorDiv(client.world.getTimeOfDay(), TICKS_PER_IN_GAME_DAY));
            ClientPlayNetworking.send(GolemStatues.NEXT_DAY, packet);
            button.active = false;
            if (client.currentScreen instanceof PedestalRestScreen) client.setScreen(null);
        }).dimensions(leave.getX(), leave.getY() - leave.getHeight() - 4, leave.getWidth(), leave.getHeight()).build();
    }

    @Override protected void init() {
        for (var binding : new KeyBinding[]{statueKey, client.options.sneakKey}) {
            var key = KeyBindingHelper.getBoundKeyOf(binding);
            if (key.getCategory() == InputUtil.Type.KEYSYM && key.getCode() >= 0 && InputUtil.isKeyPressed(client.getWindow().getHandle(), key.getCode()))
                heldOnEntry.add(key);
        }
        var leave = ButtonWidget.builder(LEAVE, button -> leavePedestal()).dimensions(width / 2 - 100, height - 40, 200, 20).build();
        addDrawableChild(nextDayButton(client, leave));
        addDrawableChild(leave);
    }

    private void leavePedestal() {
        var body = client.player == null ? null : DrakeGolemBody.get(client.player);
        if (body != null && body.resting() && ClientPlayNetworking.canSend(GolemStatues.TOGGLE))
            ClientPlayNetworking.send(GolemStatues.TOGGLE, PacketByteBufs.create());
        close();
    }

    @Override public boolean shouldPause() { return false; }

    @Override public boolean keyPressed(int key, int scan, int modifiers) {
        if (statueKey.matchesKey(key, scan) || client.options.sneakKey.matchesKey(key, scan)) {
            if (!heldOnEntry.contains(InputUtil.fromKeyCode(key, scan))) leavePedestal();
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }

    @Override public boolean keyReleased(int key, int scan, int modifiers) {
        heldOnEntry.remove(InputUtil.fromKeyCode(key, scan));
        return super.keyReleased(key, scan, modifiers);
    }

    @Override public boolean mouseClicked(double x, double y, int button) {
        if (super.mouseClicked(x, y, button)) return true;
        if (!statueKey.matchesMouse(button) && !client.options.sneakKey.matchesMouse(button)) return false;
        leavePedestal();
        return true;
    }

    @Override public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (button != 0 || isDragging() || client.player == null) return super.mouseDragged(x, y, button, dx, dy);
        client.player.changeLookDirection(dx, dy);
        return true;
    }
}
