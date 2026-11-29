package sscextras.client;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.text.Text;
import sscextras.screen.FarmMerchantScreenHandler;
import sscextras.screen.FarmMerchantScreenHandler.Page;
import sscextras.events.farm.FarmVolunteers;

public final class FarmMerchantScreen extends MerchantScreen<FarmMerchantScreenHandler> {
    private ButtonWidget confirm, back, close, askWork, volunteer, trial;
    public FarmMerchantScreen(FarmMerchantScreenHandler handler, PlayerInventory inventory, Text title) { super(handler, inventory, title); }
    @Override protected int listingCount() { return FarmMerchantScreenHandler.ROWS; }
    @Override protected boolean present(int row) { return handler.present(row); }
    @Override protected boolean canBuy(int row) { return handler.canBuy(row); }
    @Override protected Text greeting() { return handler.greeting(); }
    @Override protected Text rowName(int row) { return handler.name(row); }
    @Override protected int rowPrice(int row) { return handler.price(row); }
    @Override protected int balance() { return handler.emeralds(); }
    @Override protected Text buyLabel(int row) { return handler.buyLabel(row); }
    @Override protected String pricePrefix(int row) { return row == FarmMerchantScreenHandler.PRODUCE || row == FarmMerchantScreenHandler.WAGES ? "+" : ""; }
    @Override protected int priority(int row) { return handler.priority(row); }
    @Override protected Text buyLabel() { return handler.text("buy"); }
    @Override protected Text emptyLabel() { return handler.text("empty"); }
    @Override protected void buy(int row) { click(FarmMerchantScreenHandler.BUY + row); }
    @Override protected boolean browsing() { return handler.selected() < 0 && handler.page() == Page.SHOP; }
    @Override protected Text heading() { return handler.text("title"); }
    @Override protected void init() {
        super.init();
        confirm = wideButton(handler.text("confirm"), FarmMerchantScreenHandler.CONFIRM, backgroundHeight - 62);
        back = wideButton(handler.text("back"), FarmMerchantScreenHandler.BACK, backgroundHeight - 32);
        int half = (backgroundWidth - 40) / 2;
        askWork = addDrawableChild(ButtonWidget.builder(handler.text("ask_work"), ignored -> click(FarmMerchantScreenHandler.ASK_WORK))
                .dimensions(x + 18, y + backgroundHeight - 29, half, 22).build());
        close = addDrawableChild(ButtonWidget.builder(handler.text("close"), ignored -> close())
                .dimensions(x + 22 + half, y + backgroundHeight - 29, half, 22).build());
        volunteer = wideButton(handler.volunteerLabel(), FarmMerchantScreenHandler.VOLUNTEER, backgroundHeight - 92);
        int trialWidth = backgroundWidth - 36;
        int trialHeight = Math.max(24, textRenderer.getWrappedLinesHeight(handler.text("experiment"), trialWidth - 12) + 8);
        trial = addDrawableChild(new ButtonWidget(x + 18, y + backgroundHeight - 36 - trialHeight, trialWidth, trialHeight,
                handler.text("experiment"), ignored -> click(FarmMerchantScreenHandler.EXPERIMENT), supplier -> supplier.get()) {
            @Override public void drawMessage(DrawContext context, net.minecraft.client.font.TextRenderer font, int color) {
                var lines = font.wrapLines(getMessage(), getWidth() - 12);
                int top = getY() + (getHeight() - font.fontHeight * lines.size()) / 2;
                for (var line : lines) {
                    context.drawCenteredTextWithShadow(font, line, getX() + getWidth() / 2, top, color);
                    top += font.fontHeight;
                }
            }
        });
        updateButtons();
    }
    private void updateButtons() {
        var page = handler.page();
        boolean service = handler.selected() >= 0;
        confirm.setMessage(handler.text(service ? "confirm" : "accept_work"));
        back.setMessage(handler.text("back")); close.setMessage(handler.text("close"));
        askWork.setMessage(handler.text("ask_work")); volunteer.setMessage(handler.volunteerLabel()); trial.setMessage(handler.text("experiment"));
        boolean golemOffer = page == Page.WORK && handler.visitor() == FarmVolunteers.Visitor.GOLEM;
        confirm.visible = service || page == Page.CONFIRM_WORK || page == Page.CONFIRM_TRIAL || golemOffer;
        confirm.active = !service || handler.canBuy(handler.selected());
        back.visible = !browsing();
        close.visible = browsing();
        askWork.visible = close.visible && handler.visitor() != FarmVolunteers.Visitor.ENROLLED;
        close.setX(askWork.visible ? askWork.getX() + askWork.getWidth() + 4 : askWork.getX());
        close.setWidth(askWork.visible ? askWork.getWidth() : backgroundWidth - 36);
        volunteer.visible = page == Page.WORK && handler.visitor().canVolunteer() && !golemOffer;
        trial.visible = page == Page.WORK && handler.visitor() == FarmVolunteers.Visitor.ORIGINAL;
        volunteer.setY(trial.visible ? trial.getY() - 25 : back.getY() - 28);
    }
    @Override protected void handledScreenTick() { super.handledScreenTick(); updateButtons(); }
    @Override protected void drawPreview(DrawContext context, int row, int top) {
        var matrices = context.getMatrices(); matrices.push(); matrices.translate(x + 36, top + (rowHeight - 32) / 2f, 0); matrices.scale(2, 2, 1);
        var effect = switch (row) {
            case FarmMerchantScreenHandler.FREEDOM -> StatusEffects.SPEED;
            case FarmMerchantScreenHandler.BLINDING -> StatusEffects.BLINDNESS;
            default -> null;
        };
        if (effect != null)
            context.drawSprite(0, 0, 0, 16, 16, client.getStatusEffectSpriteManager().getSprite(effect));
        else context.drawItem(handler.icon(row), 0, 0);
        matrices.pop();
    }
    @Override protected void drawForeground(DrawContext context, int mouseX, int mouseY) {
        super.drawForeground(context, mouseX, mouseY);
        if (handler.page() == Page.WORK) dialogue(context, handler.workOffer());
        else if (handler.page() == Page.CONFIRM_WORK) dialogue(context, handler.workConsequence());
        else if (handler.page() == Page.CONFIRM_TRIAL) dialogue(context, handler.text("trial_consequence"));
        else if (handler.page() == Page.UNAVAILABLE) dialogue(context, handler.text(
                handler.visitor() == FarmVolunteers.Visitor.GUARDIAN ? "switch_unavailable" : "work_unavailable"));
        else if (handler.selected() >= 0) {
            dialogue(context, handler.name(handler.selected()), handler.confirmation());
            money(context, Integer.toString(handler.price(handler.selected())), 18, backgroundHeight - 86);
        }
    }
}
