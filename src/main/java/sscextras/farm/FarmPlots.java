package sscextras.farm;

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
import sscextras.FarmPlotConfig;
import sscextras.golem.DrakeWorkerEntity;

/** Shared land belongs to a farm, not one player. Existing farms retain their six planted fields. */
public final class FarmPlots {
    public static final String LAYOUT_TAG = "ssc_extras_farm_incremental";
    public static final int INITIAL = 3, TOTAL = 24;
    public static final class Progress {
        public int unlocked = INITIAL;
        public long autoPurchaseDay = Long.MIN_VALUE;
        public NbtCompound write() {
            var tag = new NbtCompound(); tag.putInt("Unlocked", unlocked); tag.putLong("AutoPurchaseDay", autoPurchaseDay); return tag;
        }
        public static Progress read(NbtCompound tag) {
            var result = new Progress(); result.unlocked = MathHelper.clamp(tag.getInt("Unlocked"), INITIAL, TOTAL);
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
    /** Explicit new-layout registration only; loading an old site never clears or converts its land. */
    public static void initialize(ServerWorld world, FarmSite farm) {
        var state = FarmConversionState.get(world.getServer());
        if (state.plots.putIfAbsent(GlobalPos.create(world.getRegistryKey(), farm.origin()), new Progress()) == null) state.markDirty();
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
                if (FarmFields.EXPANSION.get(index).contains(local)) return true;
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
        var field = FarmFields.EXPANSION.get(progress.unlocked);
        var account = FarmLabor.account(payer);
        if (!(payer instanceof ServerPlayerEntity) && account == null) return Purchase.CANNOT_AFFORD;
        int cost = price(progress);
        if ((long)FarmLabor.balance(payer, account) < (long)cost + reserve) return Purchase.CANNOT_AFFORD;
        var min = farm.at(new BlockPos(field.x0(), 2, field.z0()));
        var max = farm.at(new BlockPos(field.x1(), 2, field.z1()));
        if (!world.getOtherEntities(null, new Box(min.up(), max.add(1, 4, 1)), e -> e.isAlive() && !e.isSpectator()).isEmpty()) return Purchase.BLOCKED;
        var old = new java.util.LinkedHashMap<BlockPos, BlockState>();
        for (var p : BlockPos.iterate(min, max)) {
            if (!world.isChunkLoaded(p) || !world.getWorldBorder().contains(p) || !soil(world.getBlockState(p))
                    || world.getBlockEntity(p) != null || !world.isAir(p.up()) || !world.isAir(p.up(2)) || !world.isAir(p.up(3))
                    || (payer instanceof ServerPlayerEntity player ? !player.canModifyBlocks() || !world.canPlayerModifyAt(player, p)
                        : !world.getGameRules().getBoolean(GameRules.DO_MOB_GRIEFING))) return Purchase.BLOCKED;
            old.put(p.toImmutable(), world.getBlockState(p));
        }
        for (var p : old.keySet()) {
            var state = (p.getX() - min.getX()) % 8 == 3 ? Blocks.WATER.getDefaultState()
                    : Blocks.FARMLAND.getDefaultState().with(FarmlandBlock.MOISTURE, 7);
            if (!world.setBlockState(p, state, Block.NOTIFY_ALL)) {
                old.forEach((pos, before) -> world.setBlockState(pos, before, Block.NOTIFY_ALL)); return Purchase.BLOCKED;
            }
        }
        if (!FarmLabor.pay(payer, account, cost)) {
            old.forEach((pos, before) -> world.setBlockState(pos, before, Block.NOTIFY_ALL)); return Purchase.CANNOT_AFFORD;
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
                    : entity instanceof sscextras.guardian.GuardianShellEntity guardian ? guardian.farm() : null;
            if (farm != null) initialize(world, farm);
        });
    }
}
