package sscextras.items.trainer;

import java.util.List;
import net.minecraft.client.item.TooltipContext;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.world.World;
import net.onixary.shapeShifterCurseFabric.items.accessory.AccessoryItem;
import sscextras.items.collar.CollarSlots;
import sscextras.entities.player.bodymorph.*;
import sscextras.items.morph.AbstractMoldItem;
import sscextras.entities.player.training.TrainerMorphs;

public final class TrainerItem extends AbstractMoldItem {
    private final boolean collar;
    public TrainerItem(boolean collar) {
        super(new Settings().maxCount(1), collar ? new Location[]{TrainerMorphs.NECK}
                : new Location[]{TrainerMorphs.HANDS, TrainerMorphs.FEET}); this.collar = collar;
    }
    @Override public java.util.Map<net.minecraft.util.Identifier, net.minecraft.util.Identifier> targets(Location location) {
        return collar ? java.util.Map.of() : BodyMorphs.targets(location.equals(TrainerMorphs.HANDS) ? BodyParts.ARMS : BodyParts.LEGS, TrainerMorphs.SHAPE);
    }
    @Override public boolean usesDefaultProgression() { return false; }
    @Override public MorphRate rate(PlayerEntity player, Location location) { return rate(player, 0); }
    public MorphRate rate(PlayerEntity player, int activity) {
        int units = activity == 2 ? 240 : 48;
        return new MorphRate(sscextras.entities.player.PlayerStance.quadrupedal(player) ? units * 2 : units, activity == 0 ? 100 : 20);
    }
    @Override public boolean canEquip(ItemStack stack, LivingEntity entity, SlotData slot) {
        if (!(entity instanceof PlayerEntity player) || !CollarSlots.isActive(slot)) return false;
        String name = slot.slot().getPath();
        boolean matches = sscextras.items.collar.AccessoryEquipment.isFlatSlot(slot)
                ? collar ? name.equals("necklace") : name.equals("hands") || name.equals("feet")
                : collar ? name.equals("chest/necklace") : name.equals("hand/glove") || name.equals("feet/shoes");
        if (!matches) return false;
        int location=collar?QuadrupedalTrainer.NECK:name.equals("feet")||name.equals("feet/shoes")?QuadrupedalTrainer.FEET:QuadrupedalTrainer.HANDS;
        var fit = QuadrupedalTrainer.fit(player,location);
        if (fit == QuadrupedalTrainer.Fit.SUITABLE) return BodyMorphs.accepts(player,
                targets(location == QuadrupedalTrainer.HANDS ? TrainerMorphs.HANDS : location == QuadrupedalTrainer.FEET ? TrainerMorphs.FEET : TrainerMorphs.NECK));
        QuadrupedalTrainer.reject(player, fit);
        return false;
    }
    @Override public boolean canUnequip(ItemStack stack, LivingEntity entity, SlotData slot) {
        int location=collar?QuadrupedalTrainer.NECK:slot.slot().getPath().equals("feet")
                ||slot.slot().getPath().equals("feet/shoes")?QuadrupedalTrainer.FEET:QuadrupedalTrainer.HANDS;
        return entity instanceof PlayerEntity player && (player.isCreative()
                || sscextras.items.collar.CleansedEquipment.isCleansed(stack) || !QuadrupedalTrainer.bound(player,location));
    }
    @Override public ItemStack getDefaultStack() {
        var stack = super.getDefaultStack(); QuadrupedalTrainer.binding(stack, true); return stack;
    }
    @Override public net.minecraft.util.TypedActionResult<ItemStack> use(World world, PlayerEntity player, net.minecraft.util.Hand hand) {
        var stack = player.getStackInHand(hand);
        if (world.isClient) return net.minecraft.util.TypedActionResult.success(stack);
        return player instanceof ServerPlayerEntity serverPlayer && TrainerLoot.equipHeld(serverPlayer, stack)
                ? net.minecraft.util.TypedActionResult.consume(stack) : net.minecraft.util.TypedActionResult.fail(stack);
    }
    @Override public void onEquip(ItemStack stack, LivingEntity entity, SlotData slot) {
        if (entity instanceof ServerPlayerEntity player && CollarSlots.isActive(slot)) QuadrupedalTrainer.refresh(player);
    }
    @Override public void inventoryTick(ItemStack stack, World world, net.minecraft.entity.Entity entity, int slot, boolean selected) {
        if (world.isClient || !(entity instanceof ServerPlayerEntity player) || slot < 0
                || slot >= player.getInventory().size() || player.getInventory().getStack(slot) != stack) return;
        // The first carried trainer piece owns the scan, including a lone removed
        // mold while the necklace and other mold remain equipped.
        for (int i = 0; i < slot; i++) {
            var earlier = player.getInventory().getStack(i);
            if (earlier.isOf(QuadrupedalTrainer.MOLD) || earlier.isOf(QuadrupedalTrainer.COLLAR)) return;
        }
        TrainerLoot.equipCarried(player);
    }
    @Override public void appendTooltip(ItemStack stack, World world, List<Text> lines, TooltipContext context) {
        lines.add(Text.translatable(collar ? "tooltip.ssc-extras.trainer.neck" : "tooltip.ssc-extras.trainer.mold").formatted(Formatting.GRAY));
        if (!collar) {
            lines.add(Text.translatable("tooltip.ssc-extras.trainer.set").formatted(Formatting.DARK_PURPLE));
            lines.add(Text.translatable("tooltip.ssc-extras.trainer.cure").formatted(Formatting.GRAY));
        }
        if (sscextras.items.collar.CleansedEquipment.isCleansed(stack))
            lines.add(Text.translatable("tooltip.ssc-extras.cleansed").formatted(Formatting.AQUA));
    }
}
