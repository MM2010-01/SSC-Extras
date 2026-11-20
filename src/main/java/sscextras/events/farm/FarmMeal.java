package sscextras.events.farm;

import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Hand;
import sscextras.entities.golem.DrakeGolemBody;
import sscextras.entities.player.PlayerConsumption;
import sscextras.entities.player.SscTransforms;
import sscextras.events.VillagerWork;
import sscextras.items.morph.Clawthorn;
import sscextras.items.potions.SizePotion;

/** An uncommitted serving belongs to the present farmer. The physical remainder goes into farm custody. */
final class FarmMeal {
    private ItemStack stack = ItemStack.EMPTY;
    private SizePotion sizing;
    private VillagerEntity feeder;
    private int ticks;

    boolean idle() { return stack.isEmpty(); }
    boolean sizing() { return sizing != null; }
    void start(VillagerEntity farmer, ItemStack serving) {
        feeder = farmer;
        stack = serving;
        sizing = null;
        ticks = 0;
        VillagerWork.prop(farmer, stack);
    }
    void cancel() {
        if (feeder != null) VillagerWork.clearProp(feeder);
        feeder = null;
        stack = ItemStack.EMPTY;
        sizing = null;
        ticks = 0;
    }
    void tick(ServerPlayerEntity player, VillagerEntity farmer, FarmConversionState.Admission data) {
        PlayerConsumption.chew(player, stack, ++ticks);
        if (ticks < 60) return;
        serve(player, farmer, stack, data);
        farmer.swingHand(Hand.MAIN_HAND);
        cancel();
        FarmConversionState.get(player.getServer()).markDirty();
    }

    static void serve(ServerPlayerEntity player, VillagerEntity farmer, ItemStack meal, FarmConversionState.Admission data) {
        if (meal.isOf(Clawthorn.ITEM)) Clawthorn.ITEM.feedGrowth(farmer, player, meal);
        else {
            var remainder = meal.copyWithCount(1).finishUsing(player.getWorld(), player);
            FarmStorage.data(farmer).take(remainder);
            if (meal.isOf(net.onixary.shapeShifterCurseFabric.items.RegCustomItem.CATALYST)
                    || meal.isOf(net.onixary.shapeShifterCurseFabric.items.RegCustomItem.POWERFUL_CATALYST))
                data.nextCatalyst = player.getWorld().getTime() + 60;
        }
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
        if (!data.farm.approachTrainee(farmer, player, .8)) {
            cancel();
            return false;
        }
        if (sizing != required || feeder != farmer) {
            cancel();
            start(farmer, required.bottle());
            sizing = required;
        }
        tick(player, farmer, data);
        return false;
    }
}
