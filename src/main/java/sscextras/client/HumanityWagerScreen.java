package sscextras.client;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ConfirmScreen;
import net.minecraft.client.gui.screen.ingame.ScreenHandlerProvider;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.text.Text;
import sscextras.blocks.warren.HumanityWager;

/** Vanilla two-choice prompt. The server supplies and revalidates the exact offered stake. */
public final class HumanityWagerScreen extends ConfirmScreen implements ScreenHandlerProvider<HumanityWager> {
    private final HumanityWager handler;
    public HumanityWagerScreen(HumanityWager handler, PlayerInventory inventory, Text terms) {
        super(accepted -> {
            var client = MinecraftClient.getInstance();
            if (client.player == null || client.player.currentScreenHandler != handler) return;
            if (accepted) client.interactionManager.clickButton(handler.syncId, 0);
            else client.player.closeHandledScreen();
        }, Text.translatable("block.ssc-extras.humanity_table"), terms,
                Text.translatable("wager.ssc-extras.roll"), Text.translatable("wager.ssc-extras.leave"));
        this.handler = handler;
    }
    @Override public HumanityWager getScreenHandler() { return handler; }
    @Override public boolean shouldPause() { return false; }
}
