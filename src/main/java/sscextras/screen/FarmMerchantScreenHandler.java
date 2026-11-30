package sscextras.screen;

import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.*;
import net.minecraft.screen.ArrayPropertyDelegate;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import sscextras.config.FarmPlotConfig;
import sscextras.config.FarmWorkConfig;
import sscextras.events.farm.FarmLabor;
import sscextras.events.farm.FarmMarket;
import sscextras.events.farm.FarmPlots;
import sscextras.events.farm.FarmStorage;
import sscextras.events.farm.FarmText;
import sscextras.events.farm.FarmVolunteers;
import java.util.Locale;

/** Native screen session over existing farm transactions; row IDs bind each plot to its expected count. */
public final class FarmMerchantScreenHandler extends ScreenHandler {
    public static final int FREEDOM = FarmPlots.TOTAL + 3, BLINDING = FREEDOM + 2, UPKEEP = BLINDING + 1, PRODUCE = UPKEEP + 1,
            WAGES = PRODUCE + 1, ROWS = WAGES + 1;
    public static final int BUY = 10, CONFIRM = 1, BACK = 2;
    public static final int ASK_WORK = 3, VOLUNTEER = 4, EXPERIMENT = 5;
    public enum Page { SHOP, WORK, CONFIRM_WORK, CONFIRM_TRIAL, UNAVAILABLE }
    private static final String[] CROPS = {"wheat", "carrot", "potato"}, SERVICES = {"freedom", "command", "blinding"};
    private static final int UNAVAILABLE = 3;
    private final VillagerEntity farmer;
    private final PlayerEntity customer;
    private final ArrayPropertyDelegate state = new ArrayPropertyDelegate((8 + ROWS * 2) * 2);
    private final ArrayPropertyDelegate dialogue = new ArrayPropertyDelegate(3);
    private int confirmedPrice;
    public FarmMerchantScreenHandler(int id, PlayerInventory inventory) { this(id, inventory, null); }
    public FarmMerchantScreenHandler(int id, PlayerInventory inventory, VillagerEntity farmer) {
        super(FarmMarket.SCREEN, id); this.farmer = farmer; customer = inventory.player; addProperties(state); addProperties(dialogue); refresh();
    }
    // Native property packets carry signed shorts; split configured prices/counters without truncation.
    private int value(int index) { return state.get(index * 2) & 0xffff | (state.get(index * 2 + 1) & 0xffff) << 16; }
    private void value(int index, int value) { state.set(index * 2, value & 0xffff); state.set(index * 2 + 1, value >>> 16); }
    public Text text(String key, Object... args) { return FarmText.text(customer, "shop_" + key, args); }
    public int emeralds() { return value(0); }
    public int selected() { return value(6) - 1; }
    public boolean present(int row) { return value(8 + row) != 0; }
    private int pendingWages() { return value(8 + ROWS + WAGES); }
    public int price(int row) {
        return row == WAGES ? Math.min(pendingWages(), FarmMarket.EMERALDS_PER_REDEMPTION) : value(8 + ROWS + row);
    }
    public boolean sold(int row) { return value(8 + row) == 1; }
    public boolean canBuy(int row) { return value(8 + row) == 2 && (row == PRODUCE || row == WAGES || emeralds() >= price(row)); }
    public int priority(int row) {
        if (row == UPKEEP) return -1;
        if (row == WAGES) return 0;
        if (row == PRODUCE && canBuy(row)) return 1;
        if (service(row) && canBuy(row)) return 2;
        return canBuy(row) ? 3 : 4;
    }
    public Text buyLabel(int row) { return text(sold(row) ? "sold" : row == PRODUCE || row == WAGES ? "redeem" : "buy"); }
    public Page page() { return Page.values()[dialogue.get(0)]; }
    private void page(Page next) { dialogue.set(0, next.ordinal()); }
    public FarmVolunteers.Visitor visitor() { return FarmVolunteers.Visitor.values()[dialogue.get(1)]; }
    public Text greeting() {
        var faction = FarmVolunteers.Faction.values()[dialogue.get(2)];
        return visitor() == FarmVolunteers.Visitor.ENROLLED && page() == Page.SHOP ? Text.empty()
                : text("greeting_" + faction.name().toLowerCase(Locale.ROOT));
    }
    public Text workOffer() { return text("work_" + visitor().name().toLowerCase(Locale.ROOT)); }
    public Text volunteerLabel() { return text(visitor() == FarmVolunteers.Visitor.GUARDIAN ? "switch_model" : "volunteer"); }
    public Text workConsequence() { return text(visitor() == FarmVolunteers.Visitor.GUARDIAN ? "switch_consequence" : "work_consequence"); }
    public Text name(int row) {
        if (row == UPKEEP) return text("upkeep");
        if (row == PRODUCE) return text("produce", value(7));
        if (row == WAGES) return text("wages", pendingWages());
        return row < FarmPlots.TOTAL ? text("plot", value(1), FarmPlots.TOTAL)
                : row < FREEDOM ? text("seeds", FarmMarket.BUNDLE, Text.translatable(icon(row).getItem().getTranslationKey()))
                : text(SERVICES[row - FREEDOM]);
    }
    public ItemStack icon(int row) {
        if (row == UPKEEP) return sscextras.items.golem.RuneBatteryItem.LARGE.getDefaultStack();
        if (row == PRODUCE) return Items.WHEAT.getDefaultStack();
        if (row == WAGES) return Items.EMERALD.getDefaultStack();
        return (row < FarmPlots.TOTAL ? Items.FARMLAND : switch (row - FarmPlots.TOTAL) {
            case 0 -> Items.WHEAT_SEEDS; case 1 -> Items.CARROT; case 2 -> Items.POTATO;
            case 4 -> sscextras.items.guardian.GuardianEquipment.COLLAR;
            default -> Items.AIR; // Freedom and eye sealing use native status-effect sprites.
        }).getDefaultStack();
    }
    private static boolean service(int row) { return row >= FREEDOM && row < UPKEEP; }
    public Text confirmation() {
        if (!service(selected())) return Text.empty();
        int index = selected() - FREEDOM;
        var line = text("confirm_" + SERVICES[index]);
        return index == 0 && present(WAGES) ? line.copy().append(" ").append(text("final_wages", pendingWages())) : line;
    }
    private void refresh() {
        if (!(customer instanceof ServerPlayerEntity player) || farmer == null) return;
        var visitor = FarmVolunteers.visitor(player);
        if (visitor != visitor() && (page() == Page.CONFIRM_WORK || page() == Page.CONFIRM_TRIAL)) page(Page.WORK);
        dialogue.set(1, visitor.ordinal());
        if (visitor == FarmVolunteers.Visitor.ENROLLED) page(Page.SHOP);
        dialogue.set(2, FarmVolunteers.faction(player).ordinal());
        var farm = FarmStorage.data(farmer).farm;
        var progress = FarmPlots.initialize(player.getServerWorld(), farm);
        boolean canBuyLand = FarmPlots.registeredBuyer(player, farm);
        var data = FarmLabor.account(player); boolean account = FarmLabor.accountEligible(player);
        value(0, player.getInventory().count(Items.EMERALD)); value(1, progress.unlocked);
        value(2, account ? data.goodDays : 0); value(3, FarmWorkConfig.workDays()); value(4, FarmWorkConfig.electricity()); value(5, account ? 1 : 0);
        var sale = FarmMarket.produceOffer(player);
        value(7, FarmWorkConfig.producePerEmerald());
        for (int row = 0; row < ROWS; row++) {
            int available, price;
            if (row < FarmPlots.TOTAL) {
                available = !canBuyLand || row != Math.min(FarmPlots.TOTAL - 1, progress.unlocked) ? 0
                        : progress.unlocked < FarmPlots.TOTAL ? 2 : 1;
                price = FarmPlots.price(progress);
            } else if (row < FREEDOM) { available = 2; price = FarmPlotConfig.seeds(); }
            else if (row == UPKEEP) {
                available = !account || !data.upkeepStarted(FarmLabor.day(player.getServerWorld())) ? 0
                        : FarmLabor.upkeepDue(player, data) ? 2 : 1;
                price = FarmWorkConfig.electricity();
            }
            else if (row == PRODUCE) { available = sale.count() > 0 ? 2 : UNAVAILABLE; price = FarmMarket.EMERALDS_PER_REDEMPTION; }
            else if (row == WAGES) { price = account ? data.unclaimedWages : 0; available = price > 0 ? 2 : 0; }
            else {
                String choice = SERVICES[row - FREEDOM];
                available = !account ? 0 : FarmLabor.canRedeem(player, farmer, choice) ? 2 : 1;
                price = Math.max(0, FarmLabor.redemptionCost(player, choice));
            }
            value(8 + row, available); value(8 + ROWS + row, price);
        }
    }
    @Override public void sendContentUpdates() { refresh(); super.sendContentUpdates(); }
    @Override public boolean onButtonClick(PlayerEntity actor, int id) {
        if (actor != customer || !(actor instanceof ServerPlayerEntity player) || actor.currentScreenHandler != this
                || farmer == null || farmer.getCustomer() != actor || !canUse(actor)) return false;
        refresh();
        if (id == ASK_WORK && visitor() != FarmVolunteers.Visitor.ENROLLED && page() == Page.SHOP && selected() < 0) { page(Page.WORK); return true; }
        if (page() != Page.SHOP) {
            if (id == BACK) { page(page() == Page.WORK ? Page.SHOP : Page.WORK); return true; }
            boolean golemOffer = page() == Page.WORK && visitor() == FarmVolunteers.Visitor.GOLEM;
            if (page() == Page.WORK && visitor().canVolunteer() && !golemOffer) {
                if (id == VOLUNTEER) { page(Page.CONFIRM_WORK); return true; }
                if (id == EXPERIMENT && visitor() == FarmVolunteers.Visitor.ORIGINAL) { page(Page.CONFIRM_TRIAL); return true; }
            }
            if (id != CONFIRM || !golemOffer && page() != Page.CONFIRM_WORK && page() != Page.CONFIRM_TRIAL) return false;
            if (FarmVolunteers.accept(player, farmer, visitor(), page() == Page.CONFIRM_TRIAL)) return true;
            page(Page.UNAVAILABLE); return false;
        }
        if (id == BACK) { value(6, 0); return true; }
        if (id == CONFIRM) {
            int row = selected(); value(6, 0);
            if (!service(row) || !canBuy(row) || price(row) != confirmedPrice) return false;
            boolean bought = FarmLabor.redeem(player, SERVICES[row - FREEDOM], farmer) > 0;
            refresh(); if (bought) { player.playerScreenHandler.syncState(); player.closeHandledScreen(); } return bought;
        }
        int row = id - BUY;
        if (selected() >= 0 || row < 0 || row >= ROWS || !canBuy(row)) return false;
        if (service(row)) { value(6, row + 1); confirmedPrice = price(row); return true; }
        boolean bought = row == UPKEEP ? FarmMarket.payUpkeep(player, farmer) > 0
                : row == PRODUCE ? FarmMarket.redeemProduce(player, farmer) > 0
                : row == WAGES ? FarmMarket.claimWages(player, farmer) > 0
                : row < FarmPlots.TOTAL ? FarmMarket.buyPlot(player, farmer, row) > 0
                : FarmMarket.buySeeds(player, farmer, CROPS[row - FarmPlots.TOTAL]) > 0;
        refresh(); if (bought) player.playerScreenHandler.syncState(); return bought;
    }
    @Override public boolean canUse(PlayerEntity player) { return farmer == null || player == customer && player instanceof ServerPlayerEntity server
            && !FarmVolunteers.needsHandler(server) && FarmMarket.valid(server, farmer); }
    @Override public void onClosed(PlayerEntity player) { super.onClosed(player); if (farmer != null && farmer.getCustomer() == customer) farmer.setCustomer(null); }
    @Override public ItemStack quickMove(PlayerEntity player, int slot) { return ItemStack.EMPTY; }
}
