package sscextras.events.farm;

import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Hand;
import sscextras.entities.drakes.EarthenDrake;
import sscextras.entities.golem.DrakeGolemBody;
import sscextras.entities.player.PlayerConsumption;
import sscextras.entities.player.SscTransforms;
import sscextras.entities.player.bodymorph.Claws;
import sscextras.events.VillagerWork;
import sscextras.items.morph.Clawthorn;
import sscextras.items.potions.SizePotion;

/** An uncommitted serving belongs to the present farmer. The physical remainder goes into farm custody. */
final class FarmMeal {
    private ItemStack stack = ItemStack.EMPTY;
    private VillagerEntity feeder;
    private int ticks;

    boolean idle() { return stack.isEmpty(); }
    void cancel() {
        if (feeder != null) VillagerWork.clearProp(feeder);
        feeder = null;
        stack = ItemStack.EMPTY;
        ticks = 0;
    }
    boolean offerClawthorn(ServerPlayerEntity player, VillagerEntity farmer, FarmConversionState.Admission data) {
        if (EarthenDrake.stage(player) >= 0 || player.hasStatusEffect(Claws.GROWING) || !Claws.GROWING.canGrow(player)) {
            if (stack.isOf(Clawthorn.ITEM)) cancel();
            return false;
        }
        offer(player, farmer, data, Clawthorn.ITEM.getDefaultStack(), "feed_clawthorn");
        return true;
    }

    void offer(ServerPlayerEntity player, VillagerEntity farmer, FarmConversionState.Admission data, ItemStack serving, String dialogue) {
        if (SscTransforms.transforming(player) || player.isUsingItem() || !data.farm.approachTrainee(farmer, player, .8)) {
            cancel();
            return;
        }
        if (feeder != farmer || !ItemStack.canCombine(stack, serving)) {
            cancel();
            feeder = farmer;
            stack = serving;
            VillagerWork.prop(farmer, stack);
        }
        PlayerConsumption.chew(player, stack, ++ticks);
        if (ticks < 60) return;
        serve(player, farmer, stack, data, dialogue);
        farmer.swingHand(Hand.MAIN_HAND);
        cancel();
        FarmConversionState.get(player.getServer()).markDirty();
    }

    static void serve(ServerPlayerEntity player, VillagerEntity farmer, ItemStack meal, FarmConversionState.Admission data, String dialogue) {
        if (meal.isOf(Clawthorn.ITEM)) {
            if (!Clawthorn.ITEM.feedGrowth(farmer, player, meal)) return;
        } else {
            var remainder = meal.copyWithCount(1).finishUsing(player.getWorld(), player);
            FarmStorage.data(farmer).take(remainder);
            if (meal.isOf(net.onixary.shapeShifterCurseFabric.items.RegCustomItem.CATALYST)
                    || meal.isOf(net.onixary.shapeShifterCurseFabric.items.RegCustomItem.POWERFUL_CATALYST))
                data.nextCatalyst = player.getWorld().getTime() + 60;
        }
        if (dialogue != null) FarmText.feedingDialogue(player, dialogue);
    }

    /** Recheck the settled body before committing each bottle, including after a resumed escort. */
    boolean sizeForGolem(ServerPlayerEntity player, VillagerEntity farmer, FarmConversionState.Admission data) {
        if (SizePotion.changing(player) || SscTransforms.transforming(player) || player.isUsingItem()) {
            cancel();
            return false;
        }
        var required = SizePotion.towardHeight(player, DrakeGolemBody.HEIGHT);
        if (required == null) {
            cancel();
            return true;
        }
        offer(player, farmer, data, required.bottle(), required == SizePotion.ENLARGING ? "feed_growth" : "feed_shrinking");
        return false;
    }
}
