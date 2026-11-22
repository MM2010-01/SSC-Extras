package sscextras.client;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.MultilineTextWidget;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.text.Text;
import sscextras.entities.kobold.KoboldConversation;

public final class KoboldConversationScreen extends HandledScreen<KoboldConversation> {
    private static final String CHOICES = "dialogue.ssc-extras.warren.ask.";
    private String topic = "greeting";
    private MultilineTextWidget speech;

    public KoboldConversationScreen(KoboldConversation handler, PlayerInventory inventory, Text speaker) {
        super(handler, inventory, speaker);
    }

    @Override protected void init() {
        backgroundWidth = Math.min(336, width - 12);
        backgroundHeight = Math.min(196, height - 8);
        super.init();
        speech = addDrawableChild(new MultilineTextWidget(x + 16, y + 47, handler.role.line(topic), textRenderer)
                .setMaxWidth(backgroundWidth - 32).setTextColor(0xFFEEE0C6));
        int choicesY = y + backgroundHeight - 77;
        addChoice("work", choicesY);
        addChoice("news", choicesY + 23);
        addDrawableChild(ButtonWidget.builder(Text.translatable(CHOICES + "leave"), button -> close())
                .dimensions(x + 16, choicesY + 46, backgroundWidth - 32, 20).build());
    }

    private void addChoice(String key, int top) {
        addDrawableChild(ButtonWidget.builder(Text.translatable(CHOICES + key), button -> {
            topic = key;
            var reply = handler.role.line(key);
            speech.setMessage(reply);
            client.getNarratorManager().narrate(reply);
        }).dimensions(x + 16, top, backgroundWidth - 32, 20).build());
    }

    @Override protected void drawBackground(DrawContext draw, float delta, int mouseX, int mouseY) {
        draw.fill(x, y, x + backgroundWidth, y + backgroundHeight, 0xFF8E7052);
        draw.fill(x + 1, y + 1, x + backgroundWidth - 1, y + backgroundHeight - 1, 0xF82A2422);
        draw.fill(x + 16, y + 38, x + backgroundWidth - 16, y + 39, 0xFF6A5343);
    }

    @Override protected void drawForeground(DrawContext draw, int mouseX, int mouseY) {
        draw.drawTextWithShadow(textRenderer, textRenderer.trimToWidth(title.getString(), backgroundWidth - 32), 16, 11, 0xFFFFD593);
        draw.drawTextWithShadow(textRenderer, handler.role.line("name"), 16, 24, 0xFFCDBCAA);
    }

    @Override public void render(DrawContext draw, int mouseX, int mouseY, float delta) {
        renderBackground(draw);
        super.render(draw, mouseX, mouseY, delta);
    }
}
