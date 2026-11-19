package sscextras.client;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ingame.InventoryScreen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.text.Text;
import org.joml.Quaternionf;
import sscextras.screen.MountMerchantScreenHandler;
import java.util.ArrayList;
import java.util.List;

public final class MountMerchantScreen extends MerchantScreen<MountMerchantScreenHandler> {
    private final List<ButtonWidget> confirm = new ArrayList<>();
    private ButtonWidget offer, next, back;
    public MountMerchantScreen(MountMerchantScreenHandler handler, PlayerInventory inventory, Text title) {
        super(handler, inventory, title); backgroundWidth = 370; backgroundHeight = 296;
    }
    private static Text text(String key, Object... args) { return Text.translatable("screen.ssc-extras.merchant." + key, args); }
    @Override protected void init() {
        super.init(); confirm.clear();
        offer = button("offer", MountMerchantScreenHandler.OFFER, backgroundHeight - 29);
        next = button("continue", MountMerchantScreenHandler.CONTINUE, backgroundHeight - 62);
        back = button("back", MountMerchantScreenHandler.NO, backgroundHeight - 32);
        confirm.add(button("yes", MountMerchantScreenHandler.YES, backgroundHeight - 94));
        confirm.add(button("no", MountMerchantScreenHandler.NO, backgroundHeight - 64));
        confirm.add(button("pretend", MountMerchantScreenHandler.PRETEND, backgroundHeight - 34));
        updateButtons();
    }
    private ButtonWidget button(String label, int id, int offset) { return wideButton(text(label), id, offset); }
    @Override protected int listingCount() { return handler.listings().size(); }
    @Override protected boolean present(int row) { return handler.present(row); }
    @Override protected boolean canBuy(int row) { return handler.canBuy(row); }
    @Override protected Text greeting() { return handler.greeting(); }
    @Override protected Text rowName(int row) { return handler.listings().get(row).name(); }
    @Override protected int rowPrice(int row) { return handler.price(row); }
    @Override protected int balance() { return handler.emeralds(); }
    @Override protected Text buyLabel() { return text("buy_selected"); }
    @Override protected Text emptyLabel() { return text("sold_out"); }
    @Override protected void buy(int row) { click(MountMerchantScreenHandler.BUY + row); }
    @Override protected boolean browsing() { return handler.phase() == 0; }
    private void updateButtons() {
        offer.visible = handler.phase() == 0 && !handler.merchandise() && !handler.villageFaction(); offer.active = handler.canOffer();
        next.visible = handler.phase() == 1; back.visible = handler.phase() == 1 || handler.phase() == 3 || handler.phase() == 4;
        confirm.forEach(button -> button.visible = handler.confirming());
    }
    @Override protected void handledScreenTick() { super.handledScreenTick(); updateButtons(); }
    @Override protected void drawPreview(DrawContext context, int index, int top) {
        var row = handler.listings().get(index);
        var entity = client.world.getEntityById(row.entityId());
        if (entity instanceof LivingEntity living && entity.getUuid().equals(row.id()))
            drawMount(context, x + 51, top + rowHeight - 10, Math.min(29, rowHeight / 2), living);
    }
    private static void drawMount(DrawContext context, int x, int y, int scale, LivingEntity entity) {
        float yaw = entity.getYaw(), previousYaw = entity.prevYaw, pitch = entity.getPitch(), previousPitch = entity.prevPitch;
        float body = entity.bodyYaw, previousBody = entity.prevBodyYaw, head = entity.headYaw, previousHead = entity.prevHeadYaw;
        try {
            entity.setYaw(180); entity.prevYaw = entity.bodyYaw = entity.prevBodyYaw = entity.headYaw = entity.prevHeadYaw = 180;
            entity.setPitch(0); entity.prevPitch = 0;
            InventoryScreen.drawEntity(context, x, y, scale, new Quaternionf().rotationZ((float)Math.PI).rotateY(-(float)Math.PI / 3), null, entity);
        } finally {
            entity.setYaw(yaw); entity.prevYaw = previousYaw; entity.setPitch(pitch); entity.prevPitch = previousPitch;
            entity.bodyYaw = body; entity.prevBodyYaw = previousBody; entity.headYaw = head; entity.prevHeadYaw = previousHead;
        }
    }
    @Override protected void drawForeground(DrawContext context, int mouseX, int mouseY) {
        super.drawForeground(context, mouseX, mouseY);
        if (handler.confirming()) {
            dialogue(context, text("sure"), text("consequence"));
        } else if (handler.phase() != 0) {
            String line = handler.phase() == 4 ? "no_demand" : handler.phase() == 3 ? "other"
                    : handler.morph() ? "morph" : new String[]{"human", "other", "drake", "ready", "other"}[handler.dialogue()];
            var dialogue = Text.translatable("message.ssc-extras.merchant.offer." + line);
            dialogue(context, dialogue);
        }
    }
}
