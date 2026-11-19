package sscextras.client;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.text.Text;
import sscextras.blocks.trashcan.TrashcanScreenHandler;

public final class TrashcanScreen extends HandledScreen<TrashcanScreenHandler> {
    public TrashcanScreen(TrashcanScreenHandler handler, PlayerInventory inventory, Text title) {
        super(handler, inventory, title); backgroundWidth = 176; backgroundHeight = 187; playerInventoryTitleY = 93;
    }
    @Override protected void drawBackground(DrawContext context, float delta, int mouseX, int mouseY) {
        context.fill(x, y, x + backgroundWidth, y + backgroundHeight, 0xff373737);
        context.fill(x + 1, y + 1, x + backgroundWidth - 1, y + backgroundHeight - 1, 0xffeeeeee);
        context.fill(x + 3, y + 3, x + backgroundWidth - 3, y + backgroundHeight - 3, 0xffc6c6c6);
        for (var slot : handler.slots) {
            int sx = x + slot.x, sy = y + slot.y;
            context.fill(sx - 1, sy - 1, sx + 17, sy + 17, 0xff373737);
            context.fill(sx, sy, sx + 17, sy + 17, 0xffffffff);
            context.fill(sx, sy, sx + 16, sy + 16, 0xff8b8b8b);
        }
        context.fill(x + 76, y + 49, x + 94, y + 54, 0xff555b36);
        for (int i = 0; i < 5; i++) context.fill(x + 93 + i, y + 46 + i, x + 94 + i, y + 57 - i, 0xff555b36);
    }
    @Override protected void drawForeground(DrawContext context, int mouseX, int mouseY) {
        super.drawForeground(context, mouseX, mouseY);
        context.drawText(textRenderer, Text.translatable("screen.ssc-extras.trashcan.input"), 16, 18, 0x404040, false);
        context.drawText(textRenderer, Text.translatable("screen.ssc-extras.trashcan.output"), 106, 18, 0x404040, false);
    }
    @Override public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        renderBackground(context); super.render(context, mouseX, mouseY, delta); drawMouseoverTooltip(context, mouseX, mouseY);
    }
}
