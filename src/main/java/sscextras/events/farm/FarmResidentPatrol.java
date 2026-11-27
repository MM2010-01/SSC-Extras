package sscextras.events.farm;

import java.util.Comparator;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.Vec3d;
import sscextras.blocks.pedestal.DrakePedestal;
import sscextras.events.VillagerWork;
import sscextras.events.drakes.DrakeOutpostOwnership;
import sscextras.structures.farm.DrakeFarmLayout;
import sscextras.structures.farm.FarmFields;
import sscextras.structures.farm.FarmSite;
import sscextras.structures.farm.FarmStalls;

/** Idle movement yields immediately to customers, danger and assigned work. */
public final class FarmResidentPatrol {
    private Vec3d destination;
    private long reconsider;

    public boolean tick(VillagerEntity farmer, FarmSite farm) {
        if (farm == null || !(farmer.getWorld() instanceof ServerWorld world)) return false;
        var jobs = DrakeOutpostOwnership.get(world.getServer()).assignments();
        if (jobs.owner(farmer.getUuid()) != null || farmer.getCommandTags().contains("ssc_extras_guardian_worker")) {
            destination = null; reconsider = 0; // The assigned event now owns navigation and cleanup.
            return false;
        }
        if (farmer.getCustomer() != null || farmer.isBaby() || !farmer.isAlive() || farmer.isAiDisabled()
                || farmer.getTarget() != null || farmer.hurtTime > 0 || farmer.hasVehicle() || world.hasRaidAt(farmer.getBlockPos())
                || farmer.getBrain().hasActivity(net.minecraft.entity.ai.brain.Activity.PANIC)) {
            stop(farmer); return false;
        }
        if (world.getTime() >= reconsider) {
            reconsider = world.getTime() + 80 + farmer.getRandom().nextInt(40);
            var next = choose(farmer, world, farm);
            if (next == null) stop(farmer);
            else destination = next;
        }
        if (destination == null) return false;
        VillagerWork.wander(farmer, destination, .65);
        return true;
    }

    private static Vec3d choose(VillagerEntity farmer, ServerWorld world, FarmSite farm) {
        var random = farmer.getRandom();
        var assignments = DrakeOutpostOwnership.get(world.getServer()).assignments();
        var workers = world.getPlayers(player -> {
            var account = FarmLabor.account(player);
            return account != null && account.run == null && account.binding.farm().equals(farm)
                    && FarmLabor.accountEligible(player) && assignments.owner(player.getUuid()) == null;
        });
        if (!workers.isEmpty()) {
            workers.sort(Comparator.comparingInt(player -> FarmLabor.account(player).stall));
            var available = FarmConversions.residents(world, farm);
            available.removeIf(other -> assignments.owner(other.getUuid()) != null || other.getTarget() != null || other.isAiDisabled());
            for (var worker : workers) {
                var account = FarmLabor.account(worker);
                var home = FarmStalls.home(world, farm, account.stall);
                var attendant = attendant(available, account.stall, Vec3d.ofCenter(home));
                if (attendant == null) break;
                if (attendant == farmer) {
                    var slab = world.getBlockState(home);
                    var at = Vec3d.ofBottomCenter(home).add(random.nextBetween(-2, 2), 0, random.nextBetween(3, 5));
                    return VillagerWork.safeStation(farmer, at, box -> !DrakePedestal.isPedestal(slab)
                            || !DrakePedestal.clearance(home, slab).intersects(box));
                }
                available.remove(attendant);
            }
        }
        if (!world.isDay()) {
            if (farmer.isSleeping() || farm.insideFarmhouse(farmer.getPos())) return null;
            if (FarmPlots.modern(world, farm))
                return Vec3d.ofBottomCenter(farm.at(DrakeFarmLayout.FARMHOUSE_DOOR.north(2)));
            var bed = farmer.getBrain().getOptionalMemory(net.minecraft.entity.ai.brain.MemoryModuleType.HOME)
                    .filter(pos -> pos.getDimension().equals(world.getRegistryKey()) && farm.contains(pos.getPos()))
                    .map(pos -> pos.getPos()).orElseGet(() -> farm.at(DrakeFarmLayout.LEGACY_BEDS[FarmStorage.room(farmer)]));
            return farmer.squaredDistanceTo(Vec3d.ofCenter(bed)) < 16 ? null : Vec3d.ofBottomCenter(bed);
        }
        // The lane across the stall entrances is used by the full width of returning carts.
        // The barn aisle and its entrance keep idle residents beside the stalls and out of that lane.
        return VillagerWork.safeStation(farmer, FarmFields.point(farm,
                random.nextBetween(21, 27) + .5, random.nextBetween(14, 39) + .5));
    }

    private void stop(VillagerEntity farmer) {
        if (destination != null) VillagerWork.stopWalking(farmer);
        destination = null;
    }
    static VillagerEntity attendant(java.util.List<VillagerEntity> available, int stall, Vec3d position) {
        return available.stream().min(Comparator.comparing((VillagerEntity farmer) -> stall >= 0 && FarmStorage.data(farmer).room != stall)
                .thenComparingDouble(farmer -> farmer.squaredDistanceTo(position)).thenComparing(VillagerEntity::getUuid)).orElse(null);
    }
}
