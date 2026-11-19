package sscextras.client;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.text.Text;
import sscextras.screen.FarmMerchantScreenHandler;

public final class FarmMerchantScreen extends MerchantScreen<FarmMerchantScreenHandler> {
    private ButtonWidget confirm, back, close;
    public FarmMerchantScreen(FarmMerchantScreenHandler handler, PlayerInventory inventory, Text title) { super(handler, inventory, title); }
    @Override protected int listingCount() { return FarmMerchantScreenHandler.ROWS; }
    @Override protected boolean present(int row) { return handler.present(row); }
    @Override protected boolean canBuy(int row) { return handler.canBuy(row); }
    @Override protected Text greeting() { return handler.greeting(); }
    @Override protected Text rowName(int row) { return handler.name(row); }
    @Override protected int rowPrice(int row) { return handler.price(row); }
    @Override protected int balance() { return handler.emeralds(); }
    @Override protected Text buyLabel(int row) { return handler.buyLabel(row); }
    @Override protected String pricePrefix(int row) { return row == FarmMerchantScreenHandler.PRODUCE ? "+" : ""; }
    @Override protected int priority(int row) { return handler.priority(row); }
    @Override protected Text buyLabel() { return handler.text("buy"); }
    @Override protected Text emptyLabel() { return handler.text("empty"); }
    @Override protected void buy(int row) { click(FarmMerchantScreenHandler.BUY + row); }
    @Override protected boolean browsing() { return handler.selected() < 0; }
    @Override protected Text heading() { return handler.text("title"); }
    @Override protected void init() {
        super.init();
        confirm = wideButton(handler.text("confirm"), FarmMerchantScreenHandler.CONFIRM, backgroundHeight - 62);
        back = wideButton(handler.text("back"), FarmMerchantScreenHandler.BACK, backgroundHeight - 32);
        close = addDrawableChild(ButtonWidget.builder(handler.text("close"), ignored -> close()).dimensions(x + 18, y + backgroundHeight - 29, backgroundWidth - 36, 22).build());
        updateButtons();
    }
    private void updateButtons() {
        confirm.setMessage(handler.text("confirm")); back.setMessage(handler.text("back")); close.setMessage(handler.text("close"));
        confirm.visible = back.visible = !browsing(); close.visible = browsing();
        confirm.active = handler.selected() >= 0 && handler.canBuy(handler.selected());
    }
    @Override protected void handledScreenTick() { super.handledScreenTick(); updateButtons(); }
    @Override protected void drawPreview(DrawContext context, int row, int top) {
        var matrices = context.getMatrices(); matrices.push(); matrices.translate(x + 36, top + (rowHeight - 32) / 2f, 0); matrices.scale(2, 2, 1);
        context.drawItem(handler.icon(row), 0, 0); matrices.pop();
    }
    @Override protected void drawForeground(DrawContext context, int mouseX, int mouseY) {
        super.drawForeground(context, mouseX, mouseY);
        if (!browsing()) {
            dialogue(context, handler.name(handler.selected()), handler.confirmation());
            money(context, Integer.toString(handler.price(handler.selected())), 18, backgroundHeight - 86);
        }
    }
}
