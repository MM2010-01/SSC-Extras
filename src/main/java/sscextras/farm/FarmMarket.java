package sscextras.farm;

import java.util.*;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.command.argument.UuidArgumentType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.*;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.*;
import net.minecraft.text.*;
import net.minecraft.util.*;
import sscextras.FarmPlotConfig;
import sscextras.FarmWorkConfig;
import sscextras.cart.CartEntity;
import sscextras.events.InventoryStorage;
import sscextras.golem.DrakeWorkerEntity;

/** Farmer-facing purchases; physical inventories and the existing wage account own all money. */
public final class FarmMarket {
    public static final int BUNDLE = 32;
    private static final Map<String, Item> SEEDS = Map.of("wheat", Items.WHEAT_SEEDS, "carrot", Items.CARROT, "potato", Items.POTATO);
    private FarmMarket() { }
    private static void hint(ServerPlayerEntity player, String key, Object... args) { FarmLabor.hint(player, "market_" + key, args); }
    public static VillagerEntity nearby(ServerPlayerEntity player) {
        var binding = FarmEquipment.collar(player);
        return player.getServerWorld().getEntitiesByClass(VillagerEntity.class, player.getBoundingBox().expand(6),
                farmer -> valid(player, farmer) && (binding == null || binding.farm().equals(FarmStorage.data(farmer).farm)))
                .stream().min(Comparator.comparingDouble(player::squaredDistanceTo)).orElse(null);
    }
    private static boolean valid(ServerPlayerEntity player, VillagerEntity farmer) {
        return player.isAlive() && !player.isSpectator() && farmer != null && farmer.isAlive() && !farmer.isBaby()
                && farmer.getWorld() == player.getWorld() && farmer.getCommandTags().contains("ssc_extras_farm_farmer")
                && FarmStorage.data(farmer).farm != null && farmer.squaredDistanceTo(player) <= 36 && farmer.canSee(player);
    }
    private static VillagerEntity farmer(ServerPlayerEntity player, UUID id) {
        return player.getServerWorld().getEntity(id) instanceof VillagerEntity found && valid(player, found) ? found : null;
    }
    private static void link(ServerPlayerEntity player, String key, String command, Object... args) {
        player.sendMessage(Text.translatable("message.ssc-extras.farm.market_" + key, args).formatted(Formatting.GREEN)
                .styled(style -> style.withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command))), false);
    }
    public static int status(ServerPlayerEntity player, VillagerEntity farmer) {
        if (!valid(player, farmer)) { hint(player, "nearby"); return 0; }
        var farm = FarmStorage.data(farmer).farm; var progress = FarmPlots.progress(player.getServerWorld(), farm);
        if (progress == null) return 0;
        hint(player, "status", progress.unlocked, FarmPlots.TOTAL);
        if (progress.unlocked < FarmPlots.TOTAL)
            link(player, "plot", "/drake_farm plot " + farmer.getUuid() + " " + progress.unlocked, progress.unlocked + 1, FarmPlots.price(progress));
        else hint(player, "complete");
        for (var crop : List.of("wheat", "carrot", "potato"))
            link(player, "seed", "/drake_farm seeds " + farmer.getUuid() + " " + crop,
                    BUNDLE, SEEDS.get(crop).getName(), FarmPlotConfig.seeds());
        return 1;
    }
    public static int buyPlot(ServerPlayerEntity player, VillagerEntity farmer, int expected) {
        if (!valid(player, farmer)) { hint(player, "nearby"); return 0; }
        var farm = FarmStorage.data(farmer).farm;
        var binding = FarmEquipment.collar(player);
        if (binding != null && !binding.farm().equals(farm)) { hint(player, "nearby"); return 0; }
        var result = FarmPlots.buy(player, farm, expected, 0);
        hint(player, result.name().toLowerCase(Locale.ROOT));
        if (result == FarmPlots.Purchase.BOUGHT) sound(farmer);
        if (result == FarmPlots.Purchase.BOUGHT || result == FarmPlots.Purchase.STALE) status(player, farmer);
        return result == FarmPlots.Purchase.BOUGHT ? 1 : 0;
    }
    /** Complete bundle or no payment. InventoryStorage performs the actual stack merge. */
    public static int buySeeds(ServerPlayerEntity player, VillagerEntity farmer, String crop) {
        if (!valid(player, farmer)) { hint(player, "nearby"); return 0; }
        var seed = SEEDS.get(crop);
        if (seed == null || !FarmPlots.modern(player.getServerWorld(), FarmStorage.data(farmer).farm)) return 0;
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
        if (worker instanceof ServerPlayerEntity player) return FarmEquipment.command(player) && !FarmCommands.clarity(player);
        var account = FarmLabor.account(worker); return worker instanceof DrakeWorkerEntity && account != null && account.nativeCommand;
    }
    /** Count only loaded empty farmland once per preparation, keeping the ordinary planting reserve. */
    public static int seedTarget(ServerWorld world, FarmSite farm, int index) {
        if (!FarmPlots.modern(world, farm)) return FarmStores.SEED_RESERVE;
        var field = FarmFields.field(world, farm, index); int empty = 0;
        for (int x = field.x0(); x <= field.x1(); x++) for (int z = field.z0(); z <= field.z1(); z++) {
            var soil = farm.at(new net.minecraft.util.math.BlockPos(x, 2, z));
            if (world.isChunkLoaded(soil) && world.getBlockState(soil).isOf(net.minecraft.block.Blocks.FARMLAND) && world.isAir(soil.up())) empty++;
        }
        return Math.max(FarmStores.SEED_RESERVE, empty);
    }
    /** Called by the reserved supervisor beside the cart, using the same purchases as a player. */
    public static void prepare(LivingEntity worker, VillagerEntity farmer, FarmLaborData work, CartEntity cart, int target) {
        if (!controlled(worker) || farmer.squaredDistanceTo(cart) > 36 || !FarmPlots.modern((ServerWorld)worker.getWorld(), work.binding.farm())) return;
        int reserve = FarmWorkConfig.electricity();
        var world = (ServerWorld)worker.getWorld(); var progress = FarmPlots.progress(world, work.binding.farm());
        var field = FarmFields.field(world, work.binding.farm(), work.field);
        int capacity = field.plantingSpaces();
        // One automatic expansion per farm day, with cash for electricity and one field's seed stock retained.
        int seedBudget = (int)Math.min(Integer.MAX_VALUE, ((capacity + BUNDLE - 1L) / BUNDLE) * FarmPlotConfig.seeds());
        if (progress.autoPurchaseDay < FarmLabor.day(world) && progress.unlocked < FarmPlots.TOTAL
                && (long)FarmLabor.balance(worker, work) >= (long)FarmPlots.price(progress) + reserve + seedBudget
                && FarmPlots.buy(worker, work.binding.farm(), progress.unlocked, (int)Math.min(Integer.MAX_VALUE, (long)reserve + seedBudget)) == FarmPlots.Purchase.BOUGHT) {
            progress.autoPurchaseDay = FarmLabor.day(world); FarmLabor.dirty(worker);
            FarmLabor.hint(worker, "market_auto_plot", progress.unlocked); sound(farmer);
        }
        var seed = field.seed();
        int carried = cart.count(seed) + FarmStorage.data(farmer).seeds.stream().filter(s -> s.isOf(seed)).mapToInt(ItemStack::getCount).sum();
        // Mature crops replant from their own output. Buy only the missing initial stock.
        int bundles = Math.max(0, (Math.min(capacity, target) - carried + BUNDLE - 1) / BUNDLE);
        int affordable = FarmPlotConfig.seeds() == 0 ? bundles : Math.max(0, (FarmLabor.balance(worker, work) - reserve) / FarmPlotConfig.seeds());
        bundles = Math.min(bundles, affordable);
        if (bundles <= 0 || !FarmLabor.pay(worker, work, bundles * FarmPlotConfig.seeds())) return;
        for (int left = bundles * BUNDLE; left > 0; left -= 64) FarmStorage.data(farmer).seeds.add(new ItemStack(seed, Math.min(64, left)));
        FarmLabor.hint(worker, "market_auto_seeds", bundles * BUNDLE, seed.getName()); sound(farmer); FarmLabor.dirty(worker);
    }
    private static void sound(VillagerEntity farmer) {
        farmer.getWorld().playSound(null, farmer.getBlockPos(), SoundEvents.ENTITY_VILLAGER_YES, SoundCategory.NEUTRAL, .7f, 1);
    }
    public static void register() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registry, environment) -> {
            var root = CommandManager.literal("drake_farm");
            root.then(CommandManager.literal("market").executes(c -> { var player = c.getSource().getPlayerOrThrow(); return status(player, nearby(player)); }));
            root.then(CommandManager.literal("plot").then(CommandManager.argument("farmer", UuidArgumentType.uuid())
                    .then(CommandManager.argument("expected", IntegerArgumentType.integer(FarmPlots.INITIAL, FarmPlots.TOTAL))
                            .executes(c -> { var player = c.getSource().getPlayerOrThrow(); return buyPlot(player, farmer(player, UuidArgumentType.getUuid(c, "farmer")), IntegerArgumentType.getInteger(c, "expected")); }))));
            var seeds = CommandManager.argument("farmer", UuidArgumentType.uuid());
            for (var crop : SEEDS.keySet()) seeds.then(CommandManager.literal(crop).executes(c -> {
                var player = c.getSource().getPlayerOrThrow(); return buySeeds(player, farmer(player, UuidArgumentType.getUuid(c, "farmer")), crop);
            }));
            root.then(CommandManager.literal("seeds").then(seeds)); dispatcher.register(root);
        });
        UseEntityCallback.EVENT.register((actor, world, hand, target, hit) -> {
            if (hand != Hand.MAIN_HAND || !actor.isSneaking() || FarmEquipment.collar(actor) != null || !(target instanceof VillagerEntity farmer)
                    || !farmer.getCommandTags().contains("ssc_extras_farm_farmer")) return ActionResult.PASS;
            return actor instanceof ServerPlayerEntity player && status(player, farmer) > 0
                    ? ActionResult.SUCCESS : ActionResult.PASS;
        });
    }
}
