package sscextras.items.cart;

import java.util.List;
import net.minecraft.client.item.TooltipContext;
import net.minecraft.item.*;
import net.minecraft.text.Text;
import net.minecraft.util.*;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import sscextras.entities.cart.CartEntity;
import sscextras.entities.cart.CartKind;
import sscextras.entities.cart.Carts;

public final class CartItem extends Item {
    private final CartKind kind;
    public CartItem(CartKind kind) { super(new Settings().maxCount(1)); this.kind=kind; }
    @Override public ActionResult useOnBlock(ItemUsageContext context) {
        var player=context.getPlayer();if (player==null || !player.canModifyBlocks()) return ActionResult.FAIL;
        var world=context.getWorld();var pos=context.getBlockPos().offset(context.getSide());
        var cart=new CartEntity(Carts.TYPES.get(kind),world,kind);
        var at=Vec3d.ofBottomCenter(pos);cart.refreshPositionAndAngles(at.x,at.y,at.z,player.getYaw()+180,0);
        if (!world.isSpaceEmpty(cart) || !world.getWorldBorder().contains(cart.getBoundingBox())) return ActionResult.FAIL;
        if (!world.isClient) {
            if (context.getStack().hasCustomName()) cart.setCustomName(context.getStack().getName());
            if (!world.spawnEntity(cart)) return ActionResult.FAIL;
            if (!player.isCreative()) context.getStack().decrement(1);
        }
        return ActionResult.success(world.isClient);
    }
    @Override public void appendTooltip(ItemStack stack,World world,List<Text> lines,TooltipContext context) {
        lines.add(Text.translatable("tooltip.ssc-extras.cart."+kind.id).formatted(Formatting.GRAY));
        lines.add(Text.translatable("tooltip.ssc-extras.cart.hitch").formatted(Formatting.DARK_GRAY));
        if (kind==CartKind.PASSENGER) lines.add(Text.translatable("tooltip.ssc-extras.cart.passengers").formatted(Formatting.DARK_GRAY));
    }
}
