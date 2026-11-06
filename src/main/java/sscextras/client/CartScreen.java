package sscextras.client;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.text.Text;
import sscextras.cart.CartScreenHandler;

public final class CartScreen extends HandledScreen<CartScreenHandler> {
    private ButtonWidget previous,next;
    public CartScreen(CartScreenHandler handler,PlayerInventory inventory,Text title) {
        super(handler,inventory,title);backgroundWidth=176;backgroundHeight=227;playerInventoryTitleY=133;
    }
    @Override protected void init() {
        super.init();
        previous=addDrawableChild(ButtonWidget.builder(Text.literal("<"),button->page(0)).dimensions(x+8,y+15,18,14).build());
        next=addDrawableChild(ButtonWidget.builder(Text.literal(">"),button->page(1)).dimensions(x+150,y+15,18,14).build());
    }
    private void page(int direction) { if(client!=null && client.interactionManager!=null)client.interactionManager.clickButton(handler.syncId,direction); }
    @Override protected void drawBackground(DrawContext context,float delta,int mouseX,int mouseY) {
        context.fill(x,y,x+backgroundWidth,y+backgroundHeight,0xff373737);
        context.fill(x+1,y+1,x+backgroundWidth-1,y+backgroundHeight-1,0xffeeeeee);
        context.fill(x+3,y+3,x+backgroundWidth-3,y+backgroundHeight-3,0xffc6c6c6);
        for(var slot:handler.slots)if(slot.isEnabled()) {
            int sx=x+slot.x,sy=y+slot.y;
            context.fill(sx-1,sy-1,sx+17,sy+17,0xff373737);
            context.fill(sx,sy,sx+17,sy+17,0xffffffff);
            context.fill(sx,sy,sx+16,sy+16,0xff8b8b8b);
        }
    }
    @Override protected void drawForeground(DrawContext context,int mouseX,int mouseY) {
        super.drawForeground(context,mouseX,mouseY);
        context.drawCenteredTextWithShadow(textRenderer,Text.translatable("screen.ssc-extras.cart.page",handler.page()+1,handler.pages()),88,18,0x404040);
    }
    @Override public void render(DrawContext context,int mouseX,int mouseY,float delta) {
        previous.active=handler.page()>0;next.active=handler.page()+1<handler.pages();
        previous.visible=next.visible=handler.pages()>1;
        renderBackground(context);super.render(context,mouseX,mouseY,delta);drawMouseoverTooltip(context,mouseX,mouseY);
    }
}
