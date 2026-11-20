package sscextras.events.farm;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.minecraft.block.*;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.*;
import net.minecraft.world.GameRules;
import sscextras.config.FarmPlotConfig;
import sscextras.entities.golem.DrakeWorkerEntity;
import sscextras.structures.farm.DrakeFarmLayout;
import sscextras.structures.farm.FarmSite;
import sscextras.structures.farm.FarmFields;
import sscextras.structures.farm.FarmMaintenance;

/** Shared land belongs to a farm, not one player. Existing farms retain their six planted fields. */
public final class FarmPlots {
    public static final String LAYOUT_TAG = "ssc_extras_farm_incremental";
    public static final String LARGE_PLOTS_TAG = "ssc_extras_farm_large_plots";
    public static final String CART_STALLS_TAG = "ssc_extras_farm_cart_stalls";
    public static final String SIX_BLOCK_STALLS_TAG = "ssc_extras_farm_six_block_stalls";
    private static final String CORELESS_STALL_TAG = "ssc_extras_farm_coreless_stall";
    public static final int INITIAL = 3, TOTAL = 24;
    public static final class Progress {
        public int layoutVersion = DrakeFarmLayout.VERSION;
        public int unlocked = INITIAL;
        public long autoPurchaseDay = Long.MIN_VALUE;
        public NbtCompound write() {
            var tag = new NbtCompound(); tag.putInt("LayoutVersion", layoutVersion);
            tag.putInt("Unlocked", unlocked); tag.putLong("AutoPurchaseDay", autoPurchaseDay); return tag;
        }
        public static Progress read(NbtCompound tag) {
            var result = new Progress(); result.unlocked = MathHelper.clamp(tag.getInt("Unlocked"), INITIAL, TOTAL);
            result.layoutVersion = tag.contains("LayoutVersion") ? MathHelper.clamp(tag.getInt("LayoutVersion"), 2, DrakeFarmLayout.VERSION) : 2;
            result.autoPurchaseDay = tag.contains("AutoPurchaseDay") ? tag.getLong("AutoPurchaseDay") : Long.MIN_VALUE;
            return result;
        }
    }
    public enum Purchase { BOUGHT, LEGACY, COMPLETE, STALE, BLOCKED, CANNOT_AFFORD }
    private FarmPlots() { }
    public static Progress progress(ServerWorld world, FarmSite farm) {
        return FarmConversionState.get(world.getServer()).plots.get(GlobalPos.create(world.getRegistryKey(), farm.origin()));
    }
    public static boolean modern(ServerWorld world, FarmSite farm) { return progress(world, farm) != null; }
    public static int layoutVersion(ServerWorld world, FarmSite farm) {
        var progress = progress(world, farm); return progress == null ? 1 : progress.layoutVersion;
    }
    /** Native entity tags preserve the piece's layout until ENTITY_LOAD registers its site. */
    public static void tagResident(net.minecraft.entity.Entity entity, int version) {
        if (version >= 2) entity.addCommandTag(LAYOUT_TAG);
        if (version >= 3) entity.addCommandTag(LARGE_PLOTS_TAG);
        if (version >= 4) entity.addCommandTag(CART_STALLS_TAG);
        if (version >= 5) entity.addCommandTag(SIX_BLOCK_STALLS_TAG);
        if (version >= DrakeFarmLayout.CORELESS_STALL) entity.addCommandTag(CORELESS_STALL_TAG);
    }
    /** Explicit new-layout registration only; loading an old site never clears or converts its land. */
    public static void initialize(ServerWorld world, FarmSite farm) {
        initialize(world, farm, DrakeFarmLayout.VERSION);
    }
    public static void initialize(ServerWorld world, FarmSite farm, int version) {
        if (version < 2) return;
        var state = FarmConversionState.get(world.getServer());
        var progress = new Progress(); progress.layoutVersion = Math.min(version, DrakeFarmLayout.VERSION);
        if (state.plots.putIfAbsent(GlobalPos.create(world.getRegistryKey(), farm.origin()), progress) == null) state.markDirty();
    }
    public static int unlocked(ServerWorld world, FarmSite farm) {
        var progress = progress(world, farm); return progress == null ? FarmFields.FIELDS.size() : progress.unlocked;
    }
    public static int price(Progress progress) { return FarmPlotConfig.plot(progress.unlocked - INITIAL); }
    public static boolean locked(ServerWorld world, BlockPos pos) {
        for (var entry : FarmConversionState.get(world.getServer()).plots.entrySet()) {
            if (!entry.getKey().getDimension().equals(world.getRegistryKey())) continue;
            var local = pos.subtract(entry.getKey().getPos());
            if (local.getY() == 2) local = local.up();
            for (int index = entry.getValue().unlocked; index < TOTAL; index++)
                if (FarmFields.plots(entry.getValue().layoutVersion).get(index).contains(local)) return true;
        }
        return false;
    }
    private static boolean soil(BlockState block) { return block.isIn(BlockTags.DIRT) || block.isOf(Blocks.DIRT_PATH); }
    /** Bounded server transaction. Refuse unloaded/occupied/altered land and charge only a complete change. */
    public static Purchase buy(LivingEntity payer, FarmSite farm, int expected, int reserve) {
        if (!(payer.getWorld() instanceof ServerWorld world)) return Purchase.BLOCKED;
        var progress = progress(world, farm);
        if (progress == null) return Purchase.LEGACY;
        if (expected != progress.unlocked) return Purchase.STALE;
        if (progress.unlocked >= TOTAL) return Purchase.COMPLETE;
        var field = FarmFields.plots(progress.layoutVersion).get(progress.unlocked);
        var account = FarmLabor.account(payer);
        if (!(payer instanceof ServerPlayerEntity) && account == null) return Purchase.CANNOT_AFFORD;
        int cost = price(progress);
        if ((long)FarmLabor.balance(payer, account) < (long)cost + reserve) return Purchase.CANNOT_AFFORD;
        var min = farm.at(new BlockPos(field.x0(), 2, field.z0()));
        var max = farm.at(new BlockPos(field.x1(), 2, field.z1()));
        if (!world.getOtherEntities(null, new Box(min.up(), max.add(1, 4, 1)), e -> e.isAlive() && !e.isSpectator()).isEmpty()) return Purchase.BLOCKED;
        var old = new java.util.LinkedHashMap<BlockPos, BlockState>();
        var lanterns = new java.util.LinkedHashMap<BlockPos, BlockState>();
        for (var p : BlockPos.iterate(min, max)) {
            if (!world.isChunkLoaded(p) || !world.getWorldBorder().contains(p) || !soil(world.getBlockState(p))
                    || world.getBlockEntity(p) != null || !world.isAir(p.up(2)) || !world.isAir(p.up(3))
                    || (payer instanceof ServerPlayerEntity player ? !player.canModifyBlocks() || !world.canPlayerModifyAt(player, p)
                        : !world.getGameRules().getBoolean(GameRules.DO_MOB_GRIEFING))) return Purchase.BLOCKED;
            var above = p.up();
            var light = world.getBlockState(above);
            if (!light.isAir()) {
                if (!light.isOf(Blocks.LANTERN) || !light.equals(FarmMaintenance.expected(world, farm, above))) return Purchase.BLOCKED;
                lanterns.put(above, light);
            }
            old.put(p.toImmutable(), world.getBlockState(p));
        }
        // Remove the lamps before converting their supports so neighbor updates cannot drop lantern items.
        for (var pos : lanterns.keySet()) {
            if (!world.setBlockState(pos, Blocks.AIR.getDefaultState(), Block.NOTIFY_ALL)) {
                lanterns.forEach((at, before) -> world.setBlockState(at, before, Block.NOTIFY_ALL));
                return Purchase.BLOCKED;
            }
        }
        for (var p : old.keySet()) {
            var state = field.irrigation(p.getX() - farm.origin().getX()) ? Blocks.WATER.getDefaultState()
                    : Blocks.FARMLAND.getDefaultState().with(FarmlandBlock.MOISTURE, 7);
            if (!world.setBlockState(p, state, Block.NOTIFY_ALL)) {
                old.forEach((pos, before) -> world.setBlockState(pos, before, Block.NOTIFY_ALL));
                lanterns.forEach((pos, before) -> world.setBlockState(pos, before, Block.NOTIFY_ALL));
                return Purchase.BLOCKED;
            }
        }
        if (!FarmLabor.pay(payer, account, cost)) {
            old.forEach((pos, before) -> world.setBlockState(pos, before, Block.NOTIFY_ALL));
            lanterns.forEach((pos, before) -> world.setBlockState(pos, before, Block.NOTIFY_ALL));
            return Purchase.CANNOT_AFFORD;
        }
        progress.unlocked++; FarmConversionState.get(world.getServer()).markDirty();
        return Purchase.BOUGHT;
    }
    public static void register() {
        net.fabricmc.fabric.api.event.player.UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            if (!(level instanceof ServerWorld world) || player.isCreative()) return net.minecraft.util.ActionResult.PASS;
            var item = player.getStackInHand(hand).getItem();
            if (!(item instanceof net.minecraft.item.HoeItem) && !(item instanceof net.minecraft.item.BlockItem block && block.getBlock() instanceof CropBlock))
                return net.minecraft.util.ActionResult.PASS;
            if (!locked(world, hit.getBlockPos())) return net.minecraft.util.ActionResult.PASS;
            if (player instanceof ServerPlayerEntity serverPlayer) FarmLabor.hint(serverPlayer, "market_locked");
            return net.minecraft.util.ActionResult.FAIL;
        });
        ServerEntityEvents.ENTITY_LOAD.register((entity, world) -> {
            if (!entity.getCommandTags().contains(LAYOUT_TAG)) return;
            FarmSite farm = entity instanceof VillagerEntity villager ? FarmStorage.data(villager).farm
                    : entity instanceof DrakeWorkerEntity worker ? worker.farm()
                    : entity instanceof sscextras.entities.guardian.GuardianShellEntity guardian ? guardian.farm() : null;
            if (farm != null) initialize(world, farm, entity.getCommandTags().contains(CORELESS_STALL_TAG) ? DrakeFarmLayout.CORELESS_STALL
                    : entity.getCommandTags().contains(SIX_BLOCK_STALLS_TAG) ? 5
                    : entity.getCommandTags().contains(CART_STALLS_TAG) ? 4
                    : entity.getCommandTags().contains(LARGE_PLOTS_TAG) ? 3 : 2);
        });
    }
}
