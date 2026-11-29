package sscextras.events.farm;

import java.util.*;
import com.mojang.brigadier.Command;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.inventory.Inventory;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.*;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.*;
import net.minecraft.util.*;
import sscextras.config.FarmPlotConfig;
import sscextras.config.FarmWorkConfig;
import sscextras.entities.cart.CartEntity;
import sscextras.entities.cart.CartTowing;
import sscextras.entities.drakes.DrakeMounts;
import sscextras.entities.golem.DrakeGolem;
import sscextras.items.inventory.InventoryStorage;
import sscextras.entities.golem.DrakeWorkerEntity;
import sscextras.structures.farm.FarmSite;
import sscextras.screen.FarmMerchantScreenHandler;
import sscextras.structures.farm.FarmFields;

/** Farmer-facing purchases; physical inventories and the existing wage account own all money. */
public final class FarmMarket {
    public static final int BUNDLE = 16;
    public static final int EMERALDS_PER_REDEMPTION = 1;
    public static final net.minecraft.screen.ScreenHandlerType<FarmMerchantScreenHandler> SCREEN = net.minecraft.registry.Registry.register(
            net.minecraft.registry.Registries.SCREEN_HANDLER, new Identifier("ssc-extras", "farm_merchant"),
            new net.minecraft.screen.ScreenHandlerType<>(FarmMerchantScreenHandler::new, net.minecraft.resource.featuretoggle.FeatureFlags.VANILLA_FEATURES));
    private static final Map<String, Item> SEEDS = Map.of("wheat", Items.WHEAT_SEEDS, "carrot", Items.CARROT, "potato", Items.POTATO);
    private FarmMarket() { }
    private static void hint(ServerPlayerEntity player, String key, Object... args) { FarmLabor.hint(player, "market_" + key, args); }
    public static VillagerEntity nearby(ServerPlayerEntity player) {
        return nearby(player, 6, farmer -> canServe(player, farmer));
    }
    static VillagerEntity nearby(ServerPlayerEntity player, int range, java.util.function.Predicate<VillagerEntity> available) {
        return player.getServerWorld().getEntitiesByClass(VillagerEntity.class, player.getBoundingBox().expand(range),
                farmer -> visibleFarmer(player, farmer, range) && available.test(farmer))
                .stream().min(Comparator.comparingDouble(player::squaredDistanceTo)).orElse(null);
    }
    public static boolean valid(ServerPlayerEntity player, VillagerEntity farmer) {
        return inSight(player, farmer, 6);
    }
    static boolean inSight(ServerPlayerEntity player, VillagerEntity farmer, int range) {
        return visibleFarmer(player, farmer, range) && canServe(player, farmer);
    }
    private static boolean visibleFarmer(ServerPlayerEntity player, VillagerEntity farmer, int range) {
        return availableFarmer(player, farmer) && farmer.squaredDistanceTo(player) <= range * range && farmer.canSee(player);
    }
    private static boolean canServe(ServerPlayerEntity player, VillagerEntity farmer) {
        return availableFarmer(player, farmer) && !FarmDiscipline.escaped(player)
                && !FarmDiscipline.belongsElsewhere(player, FarmStorage.data(farmer).farm);
    }
    private static boolean availableFarmer(ServerPlayerEntity player, VillagerEntity farmer) {
        return player.isAlive() && !player.isSpectator() && farmer != null && farmer.isAlive() && !farmer.isBaby()
                && farmer.getWorld() == player.getWorld() && FarmStorage.isFarmer(farmer)
                && (farmer.getCustomer() == null || farmer.getCustomer() == player);
    }
    public static int open(ServerPlayerEntity player, VillagerEntity farmer) {
        if (!visibleFarmer(player, farmer, 6)) return 0;
        FarmDiscipline.checkDeparture(player, null);
        var farm = FarmStorage.data(farmer).farm;
        if (FarmDiscipline.escaped(player)) {
            if (FarmProtection.reclaim(player, farmer) && FarmDiscipline.escaped(player)) FarmConversions.hint(player, "escapee_spotted");
            return 0;
        }
        if (FarmDiscipline.belongsElsewhere(player, farm)) {
            FarmLabor.hint(player, "market_nearby");
            return 0;
        }
        FarmLabor.meetFarmer(player, farmer);
        if (FarmVolunteers.needsHandler(player)) {
            FarmVolunteers.takeIn(player, farmer);
            starterSeeds(player, farmer);
            return 0;
        }
        FarmLabor.handInAtBay(player, farmer);
        var opened = player.openHandledScreen(sscextras.screen.DialogueScreenFactory.of(FarmText.text(player, "shop_title"),
                (syncId, inventory, customer) -> new FarmMerchantScreenHandler(syncId, inventory, farmer)));
        if (opened.isEmpty() || !(player.currentScreenHandler instanceof FarmMerchantScreenHandler)) return 0;
        farmer.setCustomer(player); farmer.getNavigation().stop(); starterSeeds(player, farmer);
        for (var cart : tradeCarts(player, FarmLabor.accountEligible(player) ? FarmLabor.account(player) : null))
            FarmStores.collectWaste(farmer, cart);
        return 1;
    }
    /** The farmer loads one plot's worth of seed into the assigned implement once per enrollment. */
    public static int starterSeeds(ServerPlayerEntity player, VillagerEntity farmer) {
        var data = FarmLabor.account(player);
        if (data == null || data.starterSeedsGiven || !FarmLabor.accountEligible(player)) return 0;
        int count = FarmFields.field(player.getServerWorld(), data.binding.farm(), 0).plantingSpaces();
        if (data.cart == null || !canServe(player, farmer)
                || !(player.getServerWorld().getEntity(data.cart) instanceof CartEntity cart)
                || !cart.kind().plants() || !cart.isAlive() || farmer.squaredDistanceTo(cart) > 36) return 0;
        var seeds = new ItemStack(Items.WHEAT_SEEDS, count);
        if (!InventoryStorage.space(cart, seeds, count)) return 0;
        InventoryStorage.insert(cart, seeds);
        data.starterSeedsGiven = true;
        FarmLabor.dirty(player); hint(player, "starter", count); sound(farmer); return count;
    }
    public static int payUpkeep(ServerPlayerEntity player, VillagerEntity farmer) {
        if (!FarmLabor.accountEligible(player) || !valid(player, farmer)
                || !FarmLabor.payUpkeep(player, FarmLabor.account(player))) return 0;
        player.playerScreenHandler.syncState(); sound(farmer); return 1;
    }
    public static int claimWages(ServerPlayerEntity player, VillagerEntity farmer) {
        if (!FarmLabor.accountEligible(player) || !valid(player, farmer)) return 0;
        int earned = FarmLabor.claimWages(player, FarmLabor.account(player), EMERALDS_PER_REDEMPTION);
        if (earned > 0) sound(farmer);
        return earned;
    }
    /** Physical carts this customer can trade from, in assigned then hitched order. */
    private static List<CartEntity> tradeCarts(ServerPlayerEntity player, FarmLaborData account) {
        var carts = new ArrayList<CartEntity>(2);
        var world = player.getServerWorld();
        var assigned = account != null && account.cart != null ? world.getEntity(account.cart) : null;
        if (assigned instanceof CartEntity cart && cart.isAlive() && (!cart.hitched() || cart.hauler() == player))
            carts.add(cart);
        var attached = ((CartTowing.State)player).sscExtras$towedCart();
        if (attached != null && attached != assigned && attached.isAlive() && attached.getWorld() == world
                && attached.hauler() == player && (DrakeGolem.is(player) || DrakeMounts.drake(player))
                && FarmLabor.otherCartAssignments(player).noneMatch(attached.getUuid()::equals))
            carts.add(attached);
        return carts;
    }
    /** A server-side quote over the worker's live cargo, rebuilt for every purchase. */
    public static final class ProduceOffer {
        private final FarmLaborData account;
        private final List<Inventory> inventories = new ArrayList<>(3);
        private final FarmProduce crops;

        private ProduceOffer(ServerPlayerEntity player, FarmLaborData account) {
            this.account = account;
            inventories.add(player.getInventory());
            inventories.addAll(tradeCarts(player, account));
            crops = FarmProduce.sale(inventories);
        }
        public int count() { return crops.count(); }
        public int credits() { return count() == 0 ? 0 : EMERALDS_PER_REDEMPTION; }
    }
    public static ProduceOffer produceOffer(ServerPlayerEntity player) {
        return new ProduceOffer(player, FarmLabor.accountEligible(player) ? FarmLabor.account(player) : null);
    }
    public static int redeemProduce(ServerPlayerEntity player, VillagerEntity farmer) {
        if (!valid(player, farmer)) return 0;
        var offer = produceOffer(player);
        int earned = offer.credits();
        if (earned == 0) return 0;
        var resident = FarmStorage.data(farmer);
        var work = FarmLabor.account(player);
        offer.crops.transfer(offer.inventories, (source, moved) -> {
            resident.harvest.add(moved);
            if (work != null && source instanceof CartEntity cart && cart.getUuid().equals(work.cart)
                    && work.takeHarvest(moved) > 0) FarmLabor.dirty(player);
        });
        for (var source : offer.inventories)
            if (source instanceof CartEntity cart) FarmStores.collectWaste(farmer, cart);
        FarmStores.depositHarvest(farmer, resident.farm);
        if (offer.account != null) FarmLabor.recordDelivery(player, offer.account, offer.count());
        FarmLabor.credit(player, offer.account, earned);
        FarmLabor.hint(player, "wages", offer.count(), earned);
        player.playerScreenHandler.syncState(); sound(farmer); return earned;
    }
    public static int buyPlot(ServerPlayerEntity player, VillagerEntity farmer, int expected) {
        if (!valid(player, farmer)) return 0;
        var farm = FarmStorage.data(farmer).farm;
        var result = FarmPlots.buy(player, farm, expected, 0);
        hint(player, result.name().toLowerCase(Locale.ROOT));
        if (result == FarmPlots.Purchase.BOUGHT) sound(farmer);
        return result == FarmPlots.Purchase.BOUGHT ? 1 : 0;
    }
    /** Complete bundle or no payment. InventoryStorage performs the actual stack merge. */
    public static int buySeeds(ServerPlayerEntity player, VillagerEntity farmer, String crop) {
        if (!valid(player, farmer)) return 0;
        var seed = SEEDS.get(crop);
        if (seed == null) return 0;
        var stack = new ItemStack(seed, BUNDLE);
        var account = FarmLabor.accountEligible(player) ? FarmLabor.account(player) : null;
        CartEntity cart = null;
        if (DrakeGolem.is(player) || DrakeMounts.drake(player)) {
            var carts = tradeCarts(player, account);
            for (int i = carts.size() - 1; i >= 0; i--) {
                if (InventoryStorage.space(carts.get(i), stack, BUNDLE)) { cart = carts.get(i); break; }
            }
            if (cart == null) { hint(player, "seed_cart_needed", BUNDLE); return 0; }
        } else {
            var main = new SimpleInventory(player.getInventory().main.toArray(ItemStack[]::new));
            if (!InventoryStorage.space(main, stack, BUNDLE)) { hint(player, "full"); return 0; }
        }
        if (!FarmLabor.pay(player, account, FarmPlotConfig.seeds())) { hint(player, "cannot_afford"); return 0; }
        if (cart != null) InventoryStorage.insert(cart, stack);
        else player.getInventory().insertStack(stack);
        player.playerScreenHandler.syncState();
        hint(player, cart != null ? "seeds_loaded" : "seeds_bought", BUNDLE, seed.getName()); sound(farmer); return 1;
    }
    private static boolean controlled(LivingEntity worker) {
        if (worker instanceof ServerPlayerEntity player) return FarmCommands.automatic(player);
        var account = FarmLabor.account(worker); return worker instanceof DrakeWorkerEntity && account != null && account.nativeCommand;
    }
    /** Count only loaded empty farmland once per preparation, keeping the ordinary planting reserve. */
    public static int seedTarget(ServerWorld world, FarmSite farm, int index) {
        return Math.max(FarmStores.SEED_RESERVE, FarmFields.field(world, farm, index).workload(world, farm).empty());
    }
    private static int affordableSeedBundles(LivingEntity worker, FarmLaborData work) {
        int price = FarmPlotConfig.seeds();
        return price == 0 ? Integer.MAX_VALUE : Math.max(0, FarmLabor.balance(worker, work) - FarmWorkConfig.electricity()) / price;
    }
    /** Whether the existing supervised preparation can put this plot's seed in the cart. */
    static boolean canStock(ServerPlayerEntity worker, VillagerEntity farmer, FarmLaborData work, CartEntity cart, Item seed) {
        if (cart.count(seed) > 0) return true;
        if (!FarmStores.roomAfterSorting(cart, seed, seed, work.starterSeedsGiven)) return false;
        var world = worker.getServerWorld(); var farm = work.binding.farm();
        return FarmStorage.data(farmer).seeds.stream().anyMatch(stack -> stack.isOf(seed))
                || seed == Items.WHEAT_SEEDS && !work.starterSeedsGiven
                    && InventoryStorage.space(cart, seed.getDefaultStack(), FarmFields.field(world, farm, 0).plantingSpaces())
                || affordableSeedBundles(worker, work) > 0
                || FarmStores.hasPlantingStock(farmer, farm, cart, seed);
    }
    /** Called by the reserved supervisor beside the cart, using the same purchases as a player. */
    public static void prepare(LivingEntity worker, VillagerEntity farmer, FarmLaborData work, CartEntity cart, int target) {
        if (!controlled(worker) || farmer.squaredDistanceTo(cart) > 36) return;
        int reserve = FarmWorkConfig.electricity();
        var world = (ServerWorld)worker.getWorld(); var progress = FarmPlots.initialize(world, work.binding.farm());
        var field = FarmFields.field(world, work.binding.farm(), work.field);
        int capacity = field.plantingSpaces();
        // One automatic expansion per farm day, with cash for electricity and one field's seed stock retained.
        int seedBudget = (int)Math.min(Integer.MAX_VALUE, ((capacity + BUNDLE - 1L) / BUNDLE) * FarmPlotConfig.seeds());
        if (progress.autoPurchaseDay < FarmLabor.day(world) && progress.unlocked < FarmPlots.TOTAL
                && (long)FarmLabor.balance(worker, work) >= (long)FarmPlots.price(progress) + reserve + seedBudget
                && FarmPlots.buy(worker, work.binding.farm(), progress.unlocked, (int)Math.min(Integer.MAX_VALUE, (long)reserve + seedBudget)) == FarmPlots.Purchase.BOUGHT) {
            progress.autoPurchaseDay = FarmLabor.day(world); FarmLabor.dirty(worker);
            sound(farmer);
        }
        var seed = field.seed();
        int carried = cart.count(seed) + FarmStorage.data(farmer).seeds.stream().filter(s -> s.isOf(seed)).mapToInt(ItemStack::getCount).sum();
        // Mature crops replant from their own output. Buy only the missing initial stock.
        int bundles = Math.max(0, (Math.min(capacity, target) - carried + BUNDLE - 1) / BUNDLE);
        bundles = Math.min(bundles, affordableSeedBundles(worker, work));
        while (bundles > 0 && !InventoryStorage.space(cart, seed.getDefaultStack(), bundles * BUNDLE)) bundles--;
        if (bundles == 0 || !FarmLabor.pay(worker, work, bundles * FarmPlotConfig.seeds())) return;
        InventoryStorage.insert(cart, new ItemStack(seed, bundles * BUNDLE));
        sound(farmer); FarmLabor.dirty(worker);
    }
    private static void sound(VillagerEntity farmer) {
        farmer.getWorld().playSound(null, farmer.getBlockPos(), SoundEvents.ENTITY_VILLAGER_YES, SoundCategory.NEUTRAL, .7f, 1);
    }
    public static void register() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registry, environment) -> {
            Command<ServerCommandSource> enter = context -> {
                var player = context.getSource().getPlayerOrThrow();
                return open(player, nearby(player, 6, farmer -> true));
            };
            dispatcher.register(CommandManager.literal("drake_farm").executes(enter)
                    .then(CommandManager.literal("status").executes(enter))
                    .then(CommandManager.literal("market").executes(enter)));
        });
        UseEntityCallback.EVENT.register((actor, world, hand, target, hit) -> {
            if (hand != Hand.MAIN_HAND || !(target instanceof VillagerEntity farmer)
                    || !FarmStorage.isFarmer(farmer)) return ActionResult.PASS;
            if (actor instanceof ServerPlayerEntity player) open(player, farmer);
            return ActionResult.SUCCESS;
        });
    }
}
