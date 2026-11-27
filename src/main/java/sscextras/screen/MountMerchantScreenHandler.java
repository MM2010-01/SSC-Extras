package sscextras.screen;

import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.screen.ArrayPropertyDelegate;
import net.minecraft.screen.PropertyDelegate;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.UUID;
import sscextras.entities.drakes.MountMerchantEntity;
import sscextras.entities.drakes.MountMerchants;
import sscextras.entities.drakes.MountMerchantForms;

public final class MountMerchantScreenHandler extends ScreenHandler {
    public static final int OFFER = 1, YES = 2, NO = 3, PRETEND = 4, CONTINUE = 5, BUY = 10;
    private static final int MERCHANDISE_DIALOGUE = 5;
    private final MountMerchantEntity merchant;
    private final PlayerEntity customer;
    private final PropertyDelegate state;
    private final List<MountMerchantEntity.Listing> listings;
    public MountMerchantScreenHandler(int syncId, PlayerInventory inventory, PacketByteBuf buf) {
        this(syncId, inventory, null, readListings(buf));
    }
    public MountMerchantScreenHandler(int syncId, PlayerInventory inventory, MountMerchantEntity merchant) {
        this(syncId, inventory, merchant, merchant.listings());
    }
    public MountMerchantScreenHandler(int syncId, PlayerInventory inventory, MountMerchantEntity merchant, List<MountMerchantEntity.Listing> listings) {
        super(MountMerchants.SCREEN, syncId); this.merchant = merchant; customer = inventory.player; this.listings = List.copyOf(listings);
        state = new ArrayPropertyDelegate(4 + listings.size() * 2); addProperties(state); refresh();
    }
    public static void writeListings(PacketByteBuf buf, List<MountMerchantEntity.Listing> listings) {
        buf.writeVarInt(listings.size());
        for (var row : listings) { buf.writeUuid(row.id()); buf.writeVarInt(row.entityId()); buf.writeText(row.name()); buf.writeVarInt(row.price()); buf.writeBoolean(row.player()); }
    }
    private static List<MountMerchantEntity.Listing> readListings(PacketByteBuf buf) {
        int count = buf.readVarInt(); if (count < 0 || count > 128) throw new IllegalArgumentException("Invalid market size");
        var result = new ArrayList<MountMerchantEntity.Listing>();
        for (int i = 0; i < count; i++) result.add(new MountMerchantEntity.Listing(buf.readUuid(), buf.readVarInt(), buf.readText(), buf.readVarInt(), buf.readBoolean()));
        return result;
    }
    public List<MountMerchantEntity.Listing> listings() { return listings; }
    public int emeralds() { return state.get(0); }
    public boolean canOffer() { return state.get(1) != 0; }
    public int phase() { return state.get(2); }
    public boolean confirming() { return phase() == 2; }
    public int dialogue() { return state.get(3); }
    public boolean merchandise() { return dialogue() == MERCHANDISE_DIALOGUE; }
    public boolean morph() { return dialogue() == MountMerchantForms.MORPH_DIALOGUE || dialogue() == MountMerchantForms.MATURE_MORPH_DIALOGUE; }
    public boolean villageFaction() { return dialogue() == MountMerchantForms.VILLAGE_DIALOGUE; }
    public Text greeting() {
        return merchandise() ? Text.translatable("message.ssc-extras.merchant.greeting.waiting", MountMerchantForms.name(customer))
                : villageFaction() ? Text.translatable("message.ssc-extras.merchant.greeting.village")
                : morph() ? Text.translatable("message.ssc-extras.merchant.greeting."
                        + (dialogue() == MountMerchantForms.MORPH_DIALOGUE ? "morph" : "morph_permanent"))
                : Text.translatable("message.ssc-extras.merchant.greeting." + new String[]{"human", "other", "drake", "drake", "feral"}[dialogue()]);
    }
    public boolean present(int row) { return state.get(4 + row) != 0; }
    public int price(int row) { return state.get(4 + listings.size() + row); }
    public boolean canBuy(int row) { return state.get(4 + row) == 2 && emeralds() >= price(row); }
    private void refresh() {
        if (merchant == null) return;
        state.set(0, MountMerchantEntity.emeralds(customer)); state.set(1, merchant.canOffer(customer) ? 1 : 0);
        state.set(3, merchant.isMerchandise(customer) ? MERCHANDISE_DIALOGUE : MountMerchantForms.dialogue(customer));
        if (merchandise() || villageFaction()) state.set(2, 0);
        if (listings.isEmpty()) return;
        var available = new HashMap<UUID, MountMerchantEntity.Listing>();
        for (var row : merchant.listings()) available.put(row.id(), row);
        for (int i = 0; i < listings.size(); i++) {
            var original = listings.get(i);
            var current = available.get(original.id());
            state.set(4 + i, current == null ? 0 : merchant.purchasable(original.id(), customer) ? 2 : 1);
            int basePrice = current == null ? original.price() : current.price();
            state.set(4 + listings.size() + i, MountMerchantForms.customerPrice(basePrice, customer));
        }
    }
    @Override public void sendContentUpdates() { refresh(); super.sendContentUpdates(); }
    @Override public boolean onButtonClick(PlayerEntity player, int id) {
        if (player != customer || !(player instanceof ServerPlayerEntity serverPlayer) || !canUse(player) || merchant == null) return false;
        if (merchant.isMerchandise(player)) { refresh(); return false; }
        if (id >= BUY && id < BUY + listings.size() && phase() == 0) {
            boolean bought = merchant.buy(serverPlayer, listings.get(id - BUY).id()); refresh(); return bought;
        }
        if (id == OFFER && merchant.canOffer(player)) {
            state.set(2, !MountMerchantForms.convertible(player) ? 3 : merchant.hasDemand(player) ? 1 : 4);
            return true;
        }
        if (id == CONTINUE && phase() == 1) { state.set(2, 2); return true; }
        if (id == NO && phase() != 0) { state.set(2, 0); return true; }
        if ((id == YES || id == PRETEND) && confirming()) {
            if (!merchant.hasDemand(player)) { state.set(2, 4); return true; }
            if (!merchant.offer(serverPlayer, id == PRETEND)) { MountMerchantEntity.say(player, "unavailable"); state.set(2, 0); refresh(); return false; }
            serverPlayer.closeHandledScreen(); return true;
        }
        return false;
    }
    @Override public boolean canUse(PlayerEntity player) {
        return merchant == null || merchant.isAlive() && player.isAlive() && !player.isSpectator() && MountMerchantForms.dialogue(player) != 4
                && player.getWorld() == merchant.getWorld() && merchant.squaredDistanceTo(player) <= 64 && merchant.getTarget() == null;
    }
    @Override public ItemStack quickMove(PlayerEntity player, int slot) { return ItemStack.EMPTY; }
}
