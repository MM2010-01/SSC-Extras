package sscextras.events;

import net.minecraft.block.DoorBlock;
import net.minecraft.entity.*;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.*;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import java.util.*;
import java.util.function.Predicate;

/** Shared villager navigation and temporary work props; callers own reservations and ticking. */
public final class VillagerWork {
    public enum Recovery { NONE, NEARBY, DISTANT }
    private static final int STUCK_TICKS = 5 * 20;
    private static final int FARM_ARRIVAL_TICKS = 15 * 20;
    private static final String WORKER_TAG = "ssc_extras_guardian_worker";
    private static final String REPAIR_TAG = "ssc_extras_guardian_repair";
    private static final String PROP_KEY = "GuardianProp";
    private static final Map<VillagerEntity, Route> ROUTES = new WeakHashMap<>();
    private static final Predicate<Box> ANY_STATION = box -> true;
    private static final class Route {
        final Vec3d target;
        double remaining;
        int stuck;
        int nextPath;
        int lastProgress, lastSample, nextRecovery;
        boolean approached;
        Route(Vec3d target, double remaining, int now) {
            this.target = target; this.remaining = remaining; lastSample = lastProgress = now;
        }
    }
    private VillagerWork() { }
    public static void markWorker(VillagerEntity villager) { villager.addCommandTag(WORKER_TAG); }
    public static void markRepairWorker(VillagerEntity villager) { villager.addCommandTag(REPAIR_TAG); markWorker(villager); }
    public static boolean isWorker(VillagerEntity villager) { return villager.getCommandTags().contains(WORKER_TAG); }
    public static boolean walk(VillagerEntity villager, Vec3d target, double speed) {
        return walk(villager, target, speed, false);
    }
    public static boolean walk(VillagerEntity villager, Vec3d target, double speed, boolean recoverDistant) {
        return walk(villager, target, speed, recoverDistant ? Recovery.DISTANT : Recovery.NEARBY);
    }
    /** Unassigned village workers follow the requested recovery policy. Farm residents use their two deadlines. */
    public static boolean walk(VillagerEntity villager, Vec3d target, double speed, Recovery recovery) {
        return walk(villager, target, speed, recovery, ANY_STATION);
    }
    /** Check the worker's actual position on arrival and apply the same restriction to recovery. */
    public static boolean walk(VillagerEntity villager, Vec3d target, double speed, Recovery recovery, Predicate<Box> allowed) {
        markWorker(villager);
        villager.setAiDisabled(false);
        return navigate(villager, target, speed, recovery, allowed);
    }
    /** Idle movement uses the same native route without acquiring an event's worker tag. */
    public static void wander(VillagerEntity villager, Vec3d target, double speed) {
        navigate(villager, target, speed, Recovery.NONE, ANY_STATION);
    }
    /** The current walk has made no progress for the shared recovery interval. */
    public static boolean stalled(VillagerEntity villager) {
        var route = ROUTES.get(villager);
        return route != null && route.stuck >= (sscextras.events.farm.FarmStorage.isFarmer(villager) ? FARM_ARRIVAL_TICKS : STUCK_TICKS);
    }
    private static boolean navigate(VillagerEntity villager, Vec3d target, double speed, Recovery recovery, Predicate<Box> allowed) {
        if (villager.isSleeping()) villager.wakeUp();
        if (villager.squaredDistanceTo(target) < 1.44 && allowed.test(villager.getBoundingBox())) {
            villager.getNavigation().stop(); villager.setMovementSpeed(0); ROUTES.remove(villager); return true;
        }
        boolean farm = sscextras.events.farm.FarmStorage.isFarmer(villager);
        var route = sample(villager, target, farm);
        if (farm && recoverFarm(villager, target, route, allowed, null))
            return villager.squaredDistanceTo(target) < 1.44 && allowed.test(villager.getBoundingBox());
        if (villager.age >= route.nextPath && (villager.age % 10 == 0 || villager.getNavigation().isIdle())) {
            boolean started = villager.getNavigation().startMovingTo(target.x, target.y, target.z, speed);
            route.nextPath = villager.age + (started ? 0 : 10);
        }
        openRouteDoors(villager);
        if (recovery != Recovery.NONE && villager.horizontalCollision && villager.isOnGround() && target.y > villager.getY() + .3)
            villager.setVelocity(villager.getVelocity().add(0, .42, 0));
        if (!farm && recovery != Recovery.NONE && route.stuck >= STUCK_TICKS && (recovery == Recovery.DISTANT || villager.squaredDistanceTo(target) < 16)) {
            var safe = safeStation(villager, target, allowed);
            if (safe != null && safe.squaredDistanceTo(target) < 1.44) {
                villager.refreshPositionAndAngles(safe.x, safe.y, safe.z, villager.getYaw(), 0);
                villager.setVelocity(Vec3d.ZERO); villager.fallDistance = 0;
                villager.getNavigation().stop(); villager.setMovementSpeed(0); ROUTES.remove(villager); return true;
            }
        }
        return false;
    }
    private static Route sample(VillagerEntity farmer, Vec3d target, boolean farm) {
        int now = farmer.age;
        double remaining = farmer.getPos().distanceTo(target);
        var route = ROUTES.get(farmer);
        if (route == null || route.target.squaredDistanceTo(target) > 1 || farm && now - route.lastSample > 20) {
            route = new Route(target, remaining, now);
            ROUTES.put(farmer, route);
        }
        route.lastSample = now;
        if (!route.approached && remaining < route.remaining - .5) {
            route.remaining = remaining;
            route.lastProgress = now; route.stuck = 0;
        } else if (!farm) route.stuck++;
        if (farm) route.stuck = now - route.lastProgress;
        return route;
    }
    /** Keep the existing lead attached if a blocked farm guide must relocate beyond its length. */
    static boolean recoverFarmEscort(VillagerEntity farmer, ServerPlayerEntity follower, Vec3d target) {
        if (farmer.squaredDistanceTo(target) < 1) { ROUTES.remove(farmer); return false; }
        return recoverFarm(farmer, target, sample(farmer, target, true), ANY_STATION, follower);
    }
    /** Assigned workers skip the native brain's swim task. Keep their jump control
     * active in water, even between jobs or while waiting for a leashed player. */
    public static void leaveWater(VillagerEntity farmer, sscextras.events.farm.FarmResidentData resident) {
        if (!farmer.isTouchingWater() || farmer.hasVehicle() || !sscextras.events.farm.FarmStorage.isFarmer(farmer)
                || !resident.farm.contains(farmer.getBlockPos())) {
            resident.waterTicks = 0;
            return;
        }
        farmer.getJumpControl().setActive();
        int ticks = ++resident.waterTicks;
        if (ticks != 1 && ticks % 20 != 0 || ticks < 40 && !farmer.getNavigation().isIdle()) return;
        var bank = safeStation(farmer, farmer.getPos(), box -> {
            var feet = new Vec3d(box.getCenter().x, box.minY, box.getCenter().z);
            return feet.squaredDistanceTo(farmer.getPos()) <= 4 && resident.farm.contains(BlockPos.ofFloored(feet))
                    && !farmer.getWorld().containsFluid(box);
        });
        if (bank == null) return;
        if (ticks < 40) {
            farmer.getNavigation().startMovingAlong(farmer.getNavigation().findPathTo(bank.x, bank.y, bank.z, 0), .8);
        } else {
            // Recover on the adjacent bank only. The existing job still owns its destination and lead.
            land(farmer, bank);
            ROUTES.remove(farmer);
        }
    }
    private static boolean recoverFarm(VillagerEntity farmer, Vec3d target, Route route, Predicate<Box> allowed,
                                       ServerPlayerEntity follower) {
        if (route.stuck < STUCK_TICKS || farmer.age < route.nextRecovery && route.stuck != FARM_ARRIVAL_TICKS) return false;
        boolean finalAttempt = route.stuck >= FARM_ARRIVAL_TICKS;
        if (route.approached && !finalAttempt) return false;
        route.nextRecovery = farmer.age + 10;
        Vec3d landing = null;
        if (finalAttempt) {
            landing = safeStation(farmer, target, allowed);
            if (landing == null || landing.squaredDistanceTo(target) >= 1.44) return false;
        } else {
            var direction = farmer.getPos().subtract(target).multiply(1, 0, 1).normalize();
            if (direction.lengthSquared() < .01) direction = new Vec3d(0, 0, 1);
            for (int turn = 0; turn < 4 && landing == null; turn++) {
                landing = safeStation(farmer, target.add(direction.multiply(3)), box -> {
                    var feet = new Vec3d(box.getCenter().x, box.minY, box.getCenter().z);
                    double distance = feet.squaredDistanceTo(target);
                    return distance >= 2.25 && distance <= 25 && farmer.squaredDistanceTo(feet) >= 1;
                });
                direction = new Vec3d(-direction.z, 0, direction.x);
            }
            if (landing == null) return false;
        }
        if (follower != null && follower.squaredDistanceTo(landing) > 49) {
            var box = farmer.getDimensions(farmer.getPose()).getBoxAt(landing);
            var beside = safeStation(follower, landing, other -> !box.intersects(other));
            if (beside == null) return false;
            follower.requestTeleport(beside.x, beside.y, beside.z);
            follower.setVelocity(Vec3d.ZERO); follower.fallDistance = 0;
        }
        land(farmer, landing);
        route.nextPath = 0; route.approached = true;
        if (finalAttempt) ROUTES.remove(farmer);
        return true;
    }
    private static void land(VillagerEntity farmer, Vec3d landing) {
        farmer.refreshPositionAndAngles(landing.x, landing.y, landing.z, farmer.getYaw(), farmer.getPitch());
        farmer.setVelocity(Vec3d.ZERO); farmer.fallDistance = 0;
        farmer.getNavigation().stop();
    }
    private static void openRouteDoors(VillagerEntity villager) {
        var path = villager.getNavigation().getCurrentPath();
        if (path == null || path.isFinished()) return;
        var world = villager.getWorld();
        for (int i = Math.max(0, path.getCurrentNodeIndex() - 1); i <= Math.min(path.getLength() - 1, path.getCurrentNodeIndex() + 1); i++) {
            var pos = path.getNodePos(i);
            if (villager.squaredDistanceTo(Vec3d.ofBottomCenter(pos)) > 4) continue;
            var block = world.getBlockState(pos);
            if (block.getBlock() instanceof DoorBlock door && DoorBlock.canOpenByHand(block) && !block.get(DoorBlock.OPEN))
                door.setOpen(villager, world, block, pos, true);
            openGateBlock(villager, pos);
        }
    }
    private static boolean openGateBlock(VillagerEntity villager, BlockPos pos) {
        var state = villager.getWorld().getBlockState(pos);
        if (!(state.getBlock() instanceof net.minecraft.block.FenceGateBlock)) return false;
        if (!state.get(net.minecraft.block.FenceGateBlock.OPEN))
            villager.getWorld().setBlockState(pos, state.with(net.minecraft.block.FenceGateBlock.OPEN, true), 3);
        return true;
    }
    /** An assigned handler opens a specific nearby stall gate before a wide body starts navigating. */
    public static boolean openGate(VillagerEntity villager, BlockPos gate) { return gate(villager,gate,true); }
    /** Close only after both guide and follower have cleared the doorway. */
    public static boolean closeGate(net.minecraft.entity.mob.MobEntity handler, BlockPos gate) { return gate(handler,gate,false); }
    private static boolean gate(net.minecraft.entity.mob.MobEntity handler, BlockPos gate, boolean open) {
        if (!(handler.getWorld() instanceof ServerWorld world) || !world.isChunkLoaded(gate)) return false;
        var state=world.getBlockState(gate);
        if (!(state.getBlock() instanceof net.minecraft.block.FenceGateBlock)) return true;
        if (state.get(net.minecraft.block.FenceGateBlock.OPEN)==open) return true;
        if (handler.squaredDistanceTo(Vec3d.ofCenter(gate)) > 9) return false;
        var doorway=new net.minecraft.util.math.Box(gate).stretch(0,1,0).expand(.1);
        if (!open && (!world.getEntitiesByClass(LivingEntity.class,doorway,e->e.isAlive()&&!e.isSpectator()).isEmpty()
                || world.getPlayers(p->p.isAlive()&&!p.isSpectator()&&p.getBoundingBox().intersects(doorway)).size()>0)) return false;
        handler.getLookControl().lookAt(Vec3d.ofCenter(gate)); handler.swingHand(Hand.MAIN_HAND);
        world.setBlockState(gate,state.with(net.minecraft.block.FenceGateBlock.OPEN,open),3);
        world.playSound(null,gate,open?SoundEvents.BLOCK_FENCE_GATE_OPEN:SoundEvents.BLOCK_FENCE_GATE_CLOSE,SoundCategory.BLOCKS,.7f,1);
        return true;
    }
    public static boolean canCarryProp(VillagerEntity villager) {
        var held = villager.getMainHandStack();
        return held.isEmpty() || isProp(held);
    }
    private static boolean isProp(ItemStack held) { return held.hasNbt() && held.getNbt().getBoolean(PROP_KEY); }
    public static void prop(VillagerEntity villager, Item item) {
        if (!villager.getMainHandStack().isOf(item)) prop(villager, new ItemStack(item));
    }
    public static void prop(VillagerEntity villager, ItemStack display) {
        if (display.isEmpty()) { clearProp(villager); return; }
        var held = villager.getMainHandStack();
        if (!canCarryProp(villager)) return;
        var stack = display.copyWithCount(1); stack.getOrCreateNbt().putBoolean(PROP_KEY, true);
        if (ItemStack.areEqual(held, stack)) return;
        villager.equipStack(EquipmentSlot.MAINHAND, stack); villager.setEquipmentDropChance(EquipmentSlot.MAINHAND, 0);
    }
    public static void clearProp(VillagerEntity villager) {
        var held = villager.getMainHandStack();
        if (isProp(held)) villager.equipStack(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
    }
    public static void releaseWorker(VillagerEntity villager) {
        clearProp(villager);villager.setAiDisabled(false);stopWalking(villager);
        villager.removeScoreboardTag(WORKER_TAG);
        villager.removeScoreboardTag(REPAIR_TAG);
    }
    public static void stopWalking(VillagerEntity villager) {
        villager.getNavigation().stop(); villager.setMovementSpeed(0); ROUTES.remove(villager);
    }
    public static Vec3d safeStation(LivingEntity entity, Vec3d desired) {
        return safeStation(entity, desired, box -> true);
    }
    public static Vec3d safeStation(LivingEntity entity, Vec3d desired, java.util.function.Predicate<net.minecraft.util.math.Box> allowed) {
        return safeStation(entity.getWorld(), entity, desired, allowed);
    }
    public static Vec3d safeStation(net.minecraft.world.World world, LivingEntity entity, Vec3d desired,
            java.util.function.Predicate<net.minecraft.util.math.Box> allowed) {
        // Keep supported fractional surfaces, including the pedestal's .75-height top.
        var desiredBox = entity.getDimensions(entity.getPose()).getBoxAt(desired);
        var desiredFeet = BlockPos.ofFloored(desired);
        if (world.isChunkLoaded(desiredFeet) && world.isInBuildLimit(desiredFeet) && world.getWorldBorder().contains(desiredBox)
                && allowed.test(desiredBox) && world.getFluidState(desiredFeet).isEmpty() && world.isSpaceEmpty(entity, desiredBox)
                && world.getBlockCollisions(entity, desiredBox.offset(0, -.05, 0)).iterator().hasNext()) return desired;
        for (int radius = 0; radius <= 2; radius++) for (int x = -radius; x <= radius; x++) for (int z = -radius; z <= radius; z++) {
            if (Math.max(Math.abs(x), Math.abs(z)) != radius) continue;
            for (int dy : new int[]{0, 1, -1, 2, -2}) {
                var feet = BlockPos.ofFloored(desired).add(x, dy, z); var floor = feet.down();
                if (!world.isChunkLoaded(feet)) continue;
                var surface = world.getBlockState(feet).getCollisionShape(world, feet);
                double lift = surface.isEmpty() ? 0 : surface.getMax(net.minecraft.util.math.Direction.Axis.Y);
                if (lift >= 1) lift = 0;
                // Match Path.getNodePosition: wide bodies center across their native multi-block footprint.
                double center = (int)(entity.getWidth() + 1) * .5;
                var at = new Vec3d(feet.getX() + center, feet.getY(), feet.getZ() + center);
                if (lift > 0) at = at.add(0, lift, 0);
                var box = entity.getDimensions(entity.getPose()).getBoxAt(at);
                if (world.isChunkLoaded(feet) && world.isInBuildLimit(feet) && world.getWorldBorder().contains(box) && allowed.test(box)
                        && (lift > 0 || world.getBlockState(floor).isSideSolidFullSquare(world, floor, net.minecraft.util.math.Direction.UP))
                        && world.getFluidState(feet).isEmpty() && world.isSpaceEmpty(entity, box)) return at;
            }
        }
        return null;
    }
}
