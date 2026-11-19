package sscextras.client;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.text.Text;
import sscextras.entities.cart.CartScreenHandler;
import sscextras.mixin.CartSlotPositionAccessor;

public final class CartScreen extends HandledScreen<CartScreenHandler> {
    private ButtonWidget previous,next;
    private Layout layout;
    /** Use the whole cargo grid whenever it fits, including spare horizontal space. */
    public record Layout(int columns,int rows,int capacity,boolean paged) {
        public int cargoY() { return paged?34:18; }
        public int playerY() { return cargoY()+rows*18+14; }
        public int width() { return columns*18+14; }
        public int height() { return playerY()+82; }
        public static Layout fit(int size,int width,int height) {
            int maxColumns=Math.max(9,Math.min(size,(width-30)/18));
            int fullRows=Math.max(1,(height-130)/18);
            int columns=Math.max(9,(size+fullRows-1)/fullRows);
            if(columns<=maxColumns) {
                // Prefer a complete rectangle when one fits in the available space.
                for(int candidate=columns;candidate<=maxColumns;candidate++)
                    if(size%candidate==0){columns=candidate;break;}
                return new Layout(columns,(size+columns-1)/columns,size,false);
            }
            int rows=Math.max(1,(height-146)/18);
            return new Layout(maxColumns,rows,Math.min(size,maxColumns*rows),true);
        }
    }
    public CartScreen(CartScreenHandler handler,PlayerInventory inventory,Text title) {
        super(handler,inventory,title);
    }
    @Override protected void init() {
        layout=Layout.fit(handler.size(),width,height);
        backgroundWidth=layout.width();backgroundHeight=layout.height();
        playerInventoryTitleX=(backgroundWidth-162)/2;playerInventoryTitleY=layout.playerY()-12;
        super.init();
        cursorDragSlots.clear();cursorDragging=false;focusedSlot=null;
        for(int i=0;i<handler.slots.size();i++) {
            int index=i<handler.size()?i%layout.capacity():i-handler.size();
            int sx=i<handler.size()?8+index%layout.columns()*18:playerInventoryTitleX+index%9*18;
            int sy=i<handler.size()?layout.cargoY()+index/layout.columns()*18:layout.playerY()+(index<27?index/9*18:58);
            var slot=(CartSlotPositionAccessor)handler.slots.get(i);
            slot.sscExtras$cartX(sx);slot.sscExtras$cartY(sy);
        }
        previous=addDrawableChild(ButtonWidget.builder(Text.literal("<"),button->page(0)).dimensions(x+8,y+17,18,14).build());
        next=addDrawableChild(ButtonWidget.builder(Text.literal(">"),button->page(1)).dimensions(x+backgroundWidth-26,y+17,18,14).build());
        if(handler.pageSize()!=layout.capacity())page(CartScreenHandler.layoutButton(layout.capacity()));
    }
    private boolean ready() { return handler.pageSize()==layout.capacity(); }
    private void page(int direction) {
        cursorDragSlots.clear();cursorDragging=false;focusedSlot=null;
        if(client!=null && client.interactionManager!=null)client.interactionManager.clickButton(handler.syncId,direction);
    }
    @Override protected void drawBackground(DrawContext context,float delta,int mouseX,int mouseY) {
        context.fill(x,y,x+backgroundWidth,y+backgroundHeight,0xff373737);
        context.fill(x+1,y+1,x+backgroundWidth-1,y+backgroundHeight-1,0xffeeeeee);
        context.fill(x+3,y+3,x+backgroundWidth-3,y+backgroundHeight-3,0xffc6c6c6);
        for(var slot:handler.slots)if(ready() && slot.isEnabled()) {
            int sx=x+slot.x,sy=y+slot.y;
            context.fill(sx-1,sy-1,sx+17,sy+17,0xff373737);
            context.fill(sx,sy,sx+17,sy+17,0xffffffff);
            context.fill(sx,sy,sx+16,sy+16,0xff8b8b8b);
        }
    }
    @Override protected void drawForeground(DrawContext context,int mouseX,int mouseY) {
        super.drawForeground(context,mouseX,mouseY);
        if(layout.paged())context.drawCenteredTextWithShadow(textRenderer,Text.translatable("screen.ssc-extras.cart.page",handler.page()+1,handler.pages()),backgroundWidth/2,20,0x404040);
    }
    @Override public boolean mouseClicked(double mouseX,double mouseY,int button) { return ready() && super.mouseClicked(mouseX,mouseY,button); }
    @Override public void render(DrawContext context,int mouseX,int mouseY,float delta) {
        previous.active=ready() && handler.page()>0;next.active=ready() && handler.page()+1<handler.pages();
        previous.visible=next.visible=layout.paged();
        if(!ready()){focusedSlot=null;renderBackground(context);drawBackground(context,delta,mouseX,mouseY);return;}
        renderBackground(context);super.render(context,mouseX,mouseY,delta);drawMouseoverTooltip(context,mouseX,mouseY);
    }
}
