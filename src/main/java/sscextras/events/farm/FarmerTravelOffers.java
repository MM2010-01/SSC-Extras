package sscextras.events.farm;

import java.util.concurrent.CompletionException;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.stat.Stats;
import net.minecraft.text.Text;
import net.minecraft.village.Merchant;
import net.minecraft.village.TradeOffer;
import net.minecraft.village.TradeOfferList;
import net.minecraft.village.VillagerProfession;
import sscextras.entities.player.Announce;
import sscextras.items.farm.DrakeFarmTicket;
import sscextras.structures.farm.FarmDestination;
import sscextras.structures.farm.FarmSite;

public final class FarmerTravelOffers {
    private FarmerTravelOffers() { }

    public static void recordVisit(ServerPlayerEntity player) {
        var world = player.getServerWorld();
        var state = FarmConversionState.get(world.getServer());
        var id = player.getUuid();
        if (state.visitors.contains(id)) return;
        if (state.labor.containsKey(id) || player.getStatHandler().getStat(Stats.USED.getOrCreateStat(DrakeFarmTicket.ITEM)) > 0
                || world.isChunkLoaded(player.getBlockPos()) && FarmSite.containing(world, player.getBlockPos()) != null) {
            state.visitors.add(id);
            state.markDirty();
        }
    }

    public static void prepare(VillagerEntity farmer, PlayerEntity customer) {
        if (farmer.getCustomer() == customer) return; // Native price preparation for a newly completed map.
        var data = farmer.getVillagerData();
        if (data.getProfession() != VillagerProfession.FARMER || data.getLevel() < 4
                || !(farmer.getWorld() instanceof ServerWorld world) || FarmStorage.isFarmer(farmer)) return;
        var resident = FarmStorage.data(farmer);
        // A villager's native UUID is saved. Every shopper sees the same 60% selection after discovery.
        resident.hideTravelOffers = Math.floorMod(farmer.getUuid().hashCode(), 5) >= 3
                && FarmConversionState.get(world.getServer()).visitors.contains(customer.getUuid());
        if (resident.hideTravelOffers) return;
        var offers = farmer.getOffers();
        if (data.getLevel() >= 5 && offers.stream().noneMatch(offer -> offer.getSellItem().isOf(DrakeFarmTicket.ITEM)))
            offers.add(new TradeOffer(new ItemStack(Items.EMERALD, 32), new ItemStack(DrakeFarmTicket.ITEM), 12, 30, .05f));
        if (world.getTime() < resident.retryTravelMapAt || offers.stream().anyMatch(offer -> isFarmMap(offer.getSellItem()))) return;
        if (resident.mapSearch == null && resident.chart == null)
            resident.mapSearch = new FarmDestination.MapSearch(world, farmer.getBlockPos());
        Announce.status(customer, Text.translatable("message.ssc-extras.farm.charting_map"));
    }

    /** Called only with pending work. Return true when the open vanilla menu needs its refreshed stock. */
    public static boolean advance(VillagerEntity farmer, FarmResidentData resident) {
        if (farmer.getVillagerData().getProfession() != VillagerProfession.FARMER
                || farmer.getVillagerData().getLevel() < 4 || FarmStorage.isFarmer(farmer)) {
            resident.mapSearch = null;
            resident.chart = null;
            return false;
        }
        if (resident.mapSearch != null) {
            FarmDestination destination = null;
            try {
                if (!resident.mapSearch.step()) return false;
                destination = resident.mapSearch.result();
            } catch (CompletionException error) {
                org.slf4j.LoggerFactory.getLogger("ssc-extras").warn("Could not read a Drake Farm map candidate", error);
            }
            resident.mapSearch = null;
            if (destination == null) {
                resident.retryTravelMapAt = farmer.getWorld().getTime() + 1200;
                if (farmer.hasCustomer() && !resident.hideTravelOffers)
                    Announce.status(farmer.getCustomer(), Text.translatable("message.ssc-extras.drake_farm_ticket.no_farm"));
                return false;
            }
            resident.chart = new FarmExplorerChart(destination);
        }
        var map = resident.chart.step();
        if (map.isEmpty()) return false;
        resident.chart = null;
        farmer.getOffers().add(new TradeOffer(new ItemStack(Items.EMERALD, 16), map, 12, 15, .2f));
        return farmer.hasCustomer() && !resident.hideTravelOffers;
    }

    /** A shop view shares the actual stock objects. Saving, restocking and demand always use the complete list. */
    public static TradeOfferList visible(Merchant merchant, TradeOfferList stock) {
        if (!(merchant instanceof VillagerEntity farmer) || !FarmStorage.data(farmer).hideTravelOffers) return stock;
        var visible = new TradeOfferList();
        for (var offer : stock) {
            var item = offer.getSellItem();
            if (!isFarmMap(item) && !item.isOf(DrakeFarmTicket.ITEM)) visible.add(offer);
        }
        return visible;
    }

    private static boolean isFarmMap(ItemStack stack) {
        return stack.isOf(Items.FILLED_MAP) && stack.hasCustomName() && FarmExplorerChart.NAME.equals(stack.getName());
    }
}
