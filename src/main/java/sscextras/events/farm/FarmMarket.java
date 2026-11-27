package sscextras.events.farm;

import java.util.*;
import com.mojang.brigadier.Command;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.passive.VillagerEntity;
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
import sscextras.items.inventory.InventoryStorage;
import sscextras.entities.golem.DrakeWorkerEntity;
import sscextras.structures.farm.FarmSite;
import sscextras.screen.FarmMerchantScreenHandler;
import sscextras.structures.farm.FarmFields;

/** Farmer-facing purchases; physical inventories and the existing wage account own all money. */
public final class FarmMarket {
    public static final int BUNDLE = 32;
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
        if (FarmVolunteers.needsHandler(player)) {
            FarmVolunteers.takeIn(player, farmer);
            starterSeeds(player, farmer);
            return 0;
        }
        var opened = player.openHandledScreen(sscextras.screen.DialogueScreenFactory.of(FarmText.text(player, "shop_title"),
                (syncId, inventory, customer) -> new FarmMerchantScreenHandler(syncId, inventory, farmer)));
        if (opened.isEmpty() || !(player.currentScreenHandler instanceof FarmMerchantScreenHandler)) return 0;
        farmer.setCustomer(player); farmer.getNavigation().stop(); starterSeeds(player, farmer); return 1;
    }
    /** One plot per enrollment. Automatic workers receive the whole gift in their assigned cart. */
    public static int starterSeeds(ServerPlayerEntity player, VillagerEntity farmer) {
        var data = FarmLabor.account(player);
        if (data == null || data.starterSeedsGiven || !FarmLabor.accountEligible(player)) return 0;
        int count = FarmFields.field(player.getServerWorld(), data.binding.farm(), 0).plantingSpaces();
        if (FarmCommands.automatic(player)) {
            if (data.cart == null || !canServe(player, farmer)
                    || !(player.getServerWorld().getEntity(data.cart) instanceof CartEntity cart)
                    || !cart.isAlive() || farmer.squaredDistanceTo(cart) > 36) return 0;
            var seeds = new ItemStack(Items.WHEAT_SEEDS, count);
            if (!InventoryStorage.space(cart, seeds, count)) return 0;
            InventoryStorage.insert(cart, seeds);
        } else {
            if (!valid(player, farmer)) return 0;
            int limit = Items.WHEAT_SEEDS.getMaxCount();
            for (int left = count; left > 0; left -= limit)
                player.getInventory().offerOrDrop(new ItemStack(Items.WHEAT_SEEDS, Math.min(limit, left)));
            player.playerScreenHandler.syncState();
        }
        data.starterSeedsGiven = true;
        FarmLabor.dirty(player); hint(player, "starter", count); sound(farmer); return count;
    }
    public static int payUpkeep(ServerPlayerEntity player, VillagerEntity farmer) {
        if (!FarmLabor.accountEligible(player) || !valid(player, farmer)
                || !FarmLabor.payUpkeep(player, FarmLabor.account(player))) return 0;
        player.playerScreenHandler.syncState(); sound(farmer); return 1;
    }
    public static int redeemProduce(ServerPlayerEntity player, VillagerEntity farmer) {
        if (!valid(player, farmer)) return 0;
        var inventory = player.getInventory();
        var sale = FarmProduce.sale(inventory);
        int earned = sale.credits();
        if (earned == 0) return 0;
        sale.transfer(inventory, FarmStorage.data(farmer).harvest);
        FarmStores.depositHarvest(farmer, FarmStorage.data(farmer).farm);
        var data = FarmLabor.account(player);
        if (FarmLabor.accountEligible(player)) FarmLabor.wages(player, data, sale);
        else { FarmLabor.credit(player, data, earned); FarmLabor.hint(player, "wages", sale.count(), earned); }
        inventory.markDirty(); player.playerScreenHandler.syncState(); sound(farmer); return earned;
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
        var inventory = player.getInventory(); var next = new SimpleInventory(inventory.main.size());
        for (int slot = 0; slot < next.size(); slot++) next.setStack(slot, inventory.getStack(slot).copy());
        var stack = new ItemStack(seed, BUNDLE); InventoryStorage.insert(next, stack);
        if (!stack.isEmpty()) { hint(player, "full"); return 0; }
        if (!FarmLabor.pay(player, FarmLabor.account(player), FarmPlotConfig.seeds())) { hint(player, "cannot_afford"); return 0; }
        // Reinsert into the real inventory after payment rather than restoring the pre-payment copy.
        stack = new ItemStack(seed, BUNDLE);
        for (int slot = 0; slot < next.size(); slot++) next.setStack(slot, inventory.getStack(slot).copy());
        InventoryStorage.insert(next, stack);
        for (int slot = 0; slot < next.size(); slot++) inventory.setStack(slot, next.getStack(slot));
        inventory.markDirty(); player.currentScreenHandler.sendContentUpdates();
        hint(player, "seeds_bought", BUNDLE, seed.getName()); sound(farmer); return 1;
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
        if (bundles <= 0 || !FarmLabor.pay(worker, work, bundles * FarmPlotConfig.seeds())) return;
        for (int left = bundles * BUNDLE; left > 0; left -= 64) FarmStorage.data(farmer).seeds.add(new ItemStack(seed, Math.min(64, left)));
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
