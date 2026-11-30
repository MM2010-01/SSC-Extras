package sscextras.events.farm;

import java.util.UUID;
import net.minecraft.block.FluidDrainable;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.item.BucketItem;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import net.minecraft.world.event.GameEvent;
import sscextras.entities.petrification.Petrification;
import sscextras.events.VillagerWork;
import sscextras.structures.farm.FarmChamber;
import sscextras.structures.farm.FarmSite;

/** One admission's dry-chamber recovery. The bucket places and picks up ordinary world fluid. */
final class FarmBackupBucket {
    enum Step { FILL, FETCH, RETURN, REJOIN, SOAK }
    Step step = Step.FILL;
    private int dryTicks, lastTier, atStore;
    private BlockPos store, stand, source;
    private UUID collector;
    private long nextSearch;

    boolean away() { return step == Step.FETCH || step == Step.RETURN || step == Step.REJOIN; }
    UUID assignedCollector() { return away() ? collector : null; }

    void replaceMissingCarrier(VillagerEntity guide) {
        if ((step == Step.RETURN || step == Step.REJOIN) && !guide.getUuid().equals(collector)) {
            step = Step.FETCH;
            store = stand = null;
            atStore = 0;
        }
    }

    boolean needsBackup(int tier) {
        if (tier > lastTier) dryTicks = 0;
        else if (tier < 3) dryTicks++;
        lastTier = tier;
        if (dryTicks < 300) return false;
        step = Step.FETCH;
        return true;
    }

    void fetch(VillagerEntity guide, FarmSite farm) {
        var world = (ServerWorld)guide.getWorld();
        VillagerWork.clearProp(guide);
        if (!guide.getUuid().equals(collector)) {
            collector = guide.getUuid();
            atStore = 0;
        }
        if (store != null && (!FarmStorage.supplyContainer(world, store)
                || !world.isSpaceEmpty(guide, guide.getDimensions(guide.getPose()).getBoxAt(Vec3d.ofBottomCenter(stand)))
                || world.getBlockState(stand.down()).getCollisionShape(world, stand.down()).isEmpty())) {
            store = stand = null;
            atStore = 0;
        }
        if (store == null) {
            if (world.getTime() < nextSearch) return;
            nextSearch = world.getTime() + 20;
            var destination = FarmStorage.nearestSupply(guide, pos -> FarmChamber.outsideWorkshop(farm, pos));
            if (destination == null) return;
            store = destination.chest();
            stand = BlockPos.ofFloored(destination.stand());
        }
        var center = Vec3d.ofCenter(store);
        java.util.function.Predicate<Box> inReach = box -> {
            var body = box.getCenter();
            if (body.squaredDistanceTo(center) > 4 || !FarmChamber.outsideWorkshop(farm, BlockPos.ofFloored(body))) return false;
            var eyes = new Vec3d(body.x, box.minY + guide.getEyeHeight(guide.getPose()), body.z);
            return world.raycast(new RaycastContext(eyes, center, RaycastContext.ShapeType.COLLIDER,
                    RaycastContext.FluidHandling.NONE, guide)).getBlockPos().equals(store);
        };
        if (!inReach.test(guide.getBoundingBox())
                && !VillagerWork.walk(guide, Vec3d.ofBottomCenter(stand), .85, VillagerWork.Recovery.DISTANT, inReach)) {
            atStore = 0;
            return;
        }
        VillagerWork.stopWalking(guide);
        guide.getLookControl().lookAt(center.x, center.y, center.z);
        if (atStore == 0) guide.swingHand(Hand.MAIN_HAND);
        if (++atStore < 60) return;
        guide.swingHand(Hand.MAIN_HAND);
        VillagerWork.prop(guide, Petrification.BUCKET);
        step = Step.RETURN;
    }

    /** Only claim a source this bucket actually placed. The two lever attendants own the plumbing. */
    boolean soak(ServerPlayerEntity player, VillagerEntity guide) {
        var world = player.getServerWorld();
        if (source != null && world.isChunkLoaded(source) && !world.getFluidState(source).isOf(Petrification.STILL)) {
            source = null;
            if (!Petrification.stone(player)) {
                // Someone emptied the backup too. Give the plumbing a fresh chance before another trip.
                reset();
                VillagerWork.clearProp(guide);
                return false;
            }
        }
        if (Petrification.stone(player)) {
            if (!retrieve(world, guide)) return false;
            VillagerWork.prop(guide, Petrification.BUCKET);
            return true;
        }
        if (source == null) {
            var eyes = BlockPos.ofFloored(player.getEyePos());
            var fluid = world.getFluidState(eyes);
            if (!fluid.isOf(Petrification.STILL)) {
                VillagerWork.prop(guide, Petrification.BUCKET);
                if (!(world.isAir(eyes) || world.getBlockState(eyes).isOf(Petrification.LIQUID))
                        || !((BucketItem)Petrification.BUCKET).placeFluid(null, world, eyes, null)) return false;
                source = eyes;
                guide.swingHand(Hand.MAIN_HAND);
            }
        }
        VillagerWork.prop(guide, source == null ? Petrification.BUCKET : Items.BUCKET);
        return false;
    }

    boolean retrieve(ServerWorld world, VillagerEntity guide) {
        if (source == null) return true;
        if (!world.isChunkLoaded(source)) return false;
        var state = world.getBlockState(source);
        if (state.isOf(Petrification.LIQUID) && state.getFluidState().isOf(Petrification.STILL)
                && state.getBlock() instanceof FluidDrainable drain) {
            if (!drain.tryDrainFluid(world, source, state).isOf(Petrification.BUCKET)) return false;
            if (guide != null) {
                guide.swingHand(Hand.MAIN_HAND);
                drain.getBucketFillSound().ifPresent(sound -> world.playSound(null, guide.getBlockPos(), sound, SoundCategory.NEUTRAL, 1, 1));
                world.emitGameEvent(guide, GameEvent.FLUID_PICKUP, source);
            }
        }
        source = null;
        return true;
    }

    void reset() {
        step = Step.FILL;
        dryTicks = lastTier = atStore = 0;
        store = stand = source = null;
        collector = null;
        nextSearch = 0;
    }

    void save(NbtCompound admission) {
        if (step == Step.FILL && dryTicks == 0 && lastTier == 0) return;
        var tag = new NbtCompound();
        tag.putString("Step", step.name());
        tag.putInt("DryTicks", dryTicks);
        tag.putInt("LastTier", lastTier);
        if (step == Step.FETCH && store != null) {
            tag.putLong("Store", store.asLong());
            tag.putLong("Stand", stand.asLong());
            tag.putInt("AtStore", atStore);
        }
        if (assignedCollector() != null) tag.putUuid("Collector", collector);
        if (source != null) tag.putLong("Source", source.asLong());
        admission.put("BackupBucket", tag);
    }

    void read(NbtCompound tag) {
        reset();
        for (var value : Step.values()) if (value.name().equals(tag.getString("Step"))) step = value;
        dryTicks = tag.getInt("DryTicks");
        lastTier = tag.getInt("LastTier");
        if (tag.contains("Store") && tag.contains("Stand")) {
            store = BlockPos.fromLong(tag.getLong("Store"));
            stand = BlockPos.fromLong(tag.getLong("Stand"));
            atStore = tag.getInt("AtStore");
        }
        if (tag.containsUuid("Collector")) collector = tag.getUuid("Collector");
        if (tag.contains("Source")) source = BlockPos.fromLong(tag.getLong("Source"));
    }
}
