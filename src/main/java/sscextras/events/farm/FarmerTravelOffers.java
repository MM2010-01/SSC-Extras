package sscextras.events.farm;

import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.item.FilledMapItem;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.item.map.MapIcon;
import net.minecraft.item.map.MapState;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.village.TradeOffer;
import net.minecraft.village.VillagerProfession;
import sscextras.items.farm.DrakeFarmTicket;
import sscextras.structures.farm.FarmDestination;

/** Add guaranteed offers before vanilla applies customer discounts and sends the trade list. */
public final class FarmerTravelOffers {
    private static final Text MAP_NAME = Text.translatable("filled_map.ssc-extras.drake_farm");

    private FarmerTravelOffers() { }

    public static void prepare(VillagerEntity farmer) {
        var data = farmer.getVillagerData();
        if (data.getProfession() != VillagerProfession.FARMER || data.getLevel() < 4
                || !(farmer.getWorld() instanceof ServerWorld world) || FarmStorage.isFarmer(farmer)) return;
        var offers = farmer.getOffers();
        var resident = FarmStorage.data(farmer);
        if (world.getTime() >= resident.retryTravelMapAt && offers.stream().noneMatch(offer -> isFarmMap(offer.getSellItem()))) {
            var destination = FarmDestination.nearest(world, farmer.getBlockPos());
            if (destination != null) {
                var gate = destination.gate();
                var map = FilledMapItem.createMap(destination.world(), gate.getX(), gate.getZ(), (byte)2, true, true);
                FilledMapItem.fillExplorationMap(destination.world(), map);
                MapState.addDecorationsNbt(map, gate, "+", MapIcon.Type.RED_X);
                map.setCustomName(MAP_NAME);
                offers.add(new TradeOffer(new ItemStack(Items.EMERALD, 16), map, 12, 15, .2f));
            } else {
                resident.retryTravelMapAt = world.getTime() + 1200;
            }
        }
        if (data.getLevel() >= 5 && offers.stream().noneMatch(offer -> offer.getSellItem().isOf(DrakeFarmTicket.ITEM)))
            offers.add(new TradeOffer(new ItemStack(Items.EMERALD, 32), new ItemStack(DrakeFarmTicket.ITEM), 12, 30, .05f));
    }

    private static boolean isFarmMap(ItemStack stack) {
        return stack.isOf(Items.FILLED_MAP) && stack.hasCustomName() && MAP_NAME.equals(stack.getName());
    }
}
