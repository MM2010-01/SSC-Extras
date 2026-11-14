package sscextras.client;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.text.Text;

/** Shared trade/dialogue presentation. Domain handlers own stock, dialogue state and transactions. */
public abstract class MerchantScreen<H extends ScreenHandler> extends HandledScreen<H> {
    private final List<ButtonWidget> buy = new ArrayList<>();
    private int scroll;
    protected int rowTop, rowHeight, visibleRows;
    protected MerchantScreen(H handler, PlayerInventory inventory, Text title) {
        super(handler, inventory, title); backgroundWidth = 370; backgroundHeight = 296;
    }
    protected abstract int listingCount();
    protected abstract boolean present(int row);
    protected abstract boolean canBuy(int row);
    protected abstract Text greeting();
    protected abstract Text rowName(int row);
    protected abstract int rowPrice(int row);
    protected abstract int balance();
    protected abstract Text buyLabel();
    protected abstract Text emptyLabel();
    protected abstract void buy(int row);
    protected abstract void drawPreview(DrawContext context, int row, int top);
    protected Text heading() { return title; }
    protected Text buyLabel(int row) { return buyLabel(); }
    protected String pricePrefix(int row) { return ""; }
    protected int priority(int row) { return canBuy(row) ? 0 : 1; }
    protected boolean browsing() { return true; }
    protected void click(int id) { client.interactionManager.clickButton(handler.syncId, id); }
    protected ButtonWidget wideButton(Text label, int id, int offset) {
        return addDrawableChild(ButtonWidget.builder(label, ignored -> click(id)).dimensions(x + 18, y + offset, backgroundWidth - 36, 22).build());
    }
    @Override protected void init() {
        backgroundWidth = Math.min(370, width - 12); backgroundHeight = Math.min(296, height - 12);
        super.init(); buy.clear();
        for (int i = 0; i < listingCount(); i++) {
            int index = i;
            buy.add(addDrawableChild(ButtonWidget.builder(buyLabel(), ignored -> buy(index))
                    .dimensions(x + backgroundWidth - 86, y + rowTop, 68, 20).build()));
        }
        updateRows();
    }
    private List<Integer> rows() {
        var result = new ArrayList<Integer>();
        for (int i = 0; i < listingCount(); i++) if (present(i)) result.add(i);
        result.sort(java.util.Comparator.comparingInt(this::priority));
        return result;
    }
    private void updateRows() {
        rowTop = greeting().getString().isEmpty() ? 42 : 43 + textRenderer.getWrappedLinesHeight(greeting(), backgroundWidth - 36) + 9;
        visibleRows = Math.max(1, Math.min(3, (backgroundHeight - rowTop - 54) / 45));
        rowHeight = Math.max(36, (backgroundHeight - rowTop - 54) / visibleRows);
        var rows = rows(); scroll = Math.min(scroll, Math.max(0, rows.size() - visibleRows));
        buy.forEach(button -> button.visible = false);
        for (int i = scroll; i < Math.min(rows.size(), scroll + visibleRows); i++) {
            int index = rows.get(i); var button = buy.get(index);
            button.visible = browsing(); button.active = canBuy(index); button.setMessage(buyLabel(index));
            button.setY(y + rowTop + (i - scroll) * rowHeight + (rowHeight - 38) / 2 + 18);
        }
    }
    /** Wrapped paragraphs for information, confirmation or feature-specific dialogue phases. */
    protected void dialogue(DrawContext context, Text... paragraphs) {
        int top = 44;
        for (var paragraph : paragraphs) {
            context.drawTextWrapped(textRenderer, paragraph, 18, top, backgroundWidth - 36, 0xFF423522);
            top += textRenderer.getWrappedLinesHeight(paragraph, backgroundWidth - 36) + 10;
        }
    }
    /** Currency stays recognizable at every INT tier; amounts use the native item icon and digits. */
    protected void money(DrawContext context, String amount, int left, int top) {
        context.drawItem(net.minecraft.item.Items.EMERALD.getDefaultStack(), left, top);
        context.drawText(textRenderer, Text.literal(amount).styled(style -> style.withInsertion("ssc-extras:mental_hint")),
                left + 19, top + 4, 0xFF423522, false);
    }
    @Override protected void handledScreenTick() { super.handledScreenTick(); updateRows(); }
    @Override public boolean mouseScrolled(double mouseX, double mouseY, double amount) {
        if (browsing()) { scroll = Math.max(0, scroll - (int)Math.signum(amount)); updateRows(); return true; }
        return super.mouseScrolled(mouseX, mouseY, amount);
    }
    @Override protected void drawBackground(DrawContext context, float delta, int mouseX, int mouseY) {
        context.fill(x, y, x + backgroundWidth, y + backgroundHeight, 0xFF332C24);
        context.fill(x + 2, y + 2, x + backgroundWidth - 2, y + backgroundHeight - 2, 0xFFE0D4BC);
        context.fill(x + 7, y + 7, x + backgroundWidth - 7, y + 32, 0xFF514431);
        if (!browsing()) return;
        var rows = rows();
        for (int i = scroll; i < Math.min(rows.size(), scroll + visibleRows); i++) {
            int top = y + rowTop + (i - scroll) * rowHeight;
            context.fill(x + 14, top, x + backgroundWidth - 14, top + rowHeight - 3, 0xFFCEBEA0);
            context.enableScissor(x + 16, top, x + 89, top + rowHeight - 3);
            drawPreview(context, rows.get(i), top); context.disableScissor();
        }
        if (rows.size() > visibleRows) {
            int track = rowHeight * visibleRows - 3, thumb = Math.max(8, track * visibleRows / rows.size());
            int top = y + rowTop + (track - thumb) * scroll / (rows.size() - visibleRows);
            context.fill(x + backgroundWidth - 11, y + rowTop, x + backgroundWidth - 8, y + rowTop + track, 0xFFB1A080);
            context.fill(x + backgroundWidth - 11, top, x + backgroundWidth - 8, top + thumb, 0xFF67553A);
        }
    }
    @Override protected void drawForeground(DrawContext context, int mouseX, int mouseY) {
        context.drawCenteredTextWithShadow(textRenderer, heading(), backgroundWidth / 2, 15, 0xFFF4DEAD);
        if (!browsing()) return;
        context.drawTextWrapped(textRenderer, greeting(), 18, 43, backgroundWidth - 36, 0xFF423522);
        var rows = rows();
        if (rows.isEmpty()) context.drawCenteredTextWithShadow(textRenderer, emptyLabel(), backgroundWidth / 2, rowTop + 20, 0xFF423522);
        for (int i = scroll; i < Math.min(rows.size(), scroll + visibleRows); i++) {
            int index = rows.get(i), top = rowTop + (i - scroll) * rowHeight;
            var name = rowName(index);
            var clipped = Text.literal(textRenderer.trimToWidth(name.getString(), Math.max(1, backgroundWidth - 184))).setStyle(name.getStyle());
            context.drawText(textRenderer, clipped, 90, top + (rowHeight - 9) / 2, 0xFF423522, false);
            String amount = pricePrefix(index) + rowPrice(index);
            money(context, amount, backgroundWidth - 52 - (19 + textRenderer.getWidth(amount)) / 2, top + (rowHeight - 38) / 2);
        }
        money(context, Integer.toString(balance()), 18, backgroundHeight - 48);
    }
    @Override public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        renderBackground(context); super.render(context, mouseX, mouseY, delta);
    }
}
