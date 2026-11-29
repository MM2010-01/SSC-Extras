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
        Route(Vec3d target, double remaining) { this.target = target; this.remaining = remaining; }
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
    /** NONE leaves steps/jumps to native navigation and never relocates a stuck worker. */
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
        return route != null && route.stuck >= STUCK_TICKS;
    }
    private static boolean navigate(VillagerEntity villager, Vec3d target, double speed, Recovery recovery, Predicate<Box> allowed) {
        if (villager.isSleeping()) villager.wakeUp();
        if (villager.squaredDistanceTo(target) < 1.44 && allowed.test(villager.getBoundingBox())) {
            villager.getNavigation().stop(); villager.setMovementSpeed(0); ROUTES.remove(villager); return true;
        }
        double remaining = villager.getPos().distanceTo(target);
        var route = ROUTES.get(villager);
        if (route == null || route.target.squaredDistanceTo(target) > 1) {
            route = new Route(target, remaining); ROUTES.put(villager, route);
        }
        if (remaining < route.remaining - .5) { route.remaining = remaining; route.stuck = 0; }
        else route.stuck++;
        if (villager.age >= route.nextPath && (villager.age % 10 == 0 || villager.getNavigation().isIdle())) {
            boolean started = villager.getNavigation().startMovingTo(target.x, target.y, target.z, speed);
            route.nextPath = villager.age + (started ? 0 : 10);
        }
        openRouteDoors(villager);
        if (recovery != Recovery.NONE && villager.horizontalCollision && villager.isOnGround() && target.y > villager.getY() + .3)
            villager.setVelocity(villager.getVelocity().add(0, .42, 0));
        if (recovery != Recovery.NONE && route.stuck >= STUCK_TICKS && (recovery == Recovery.DISTANT || remaining < 4)) {
            var safe = safeStation(villager, target, allowed);
            if (safe != null && safe.squaredDistanceTo(target) < 1.44) {
                villager.refreshPositionAndAngles(safe.x, safe.y, safe.z, villager.getYaw(), 0);
                villager.setVelocity(Vec3d.ZERO); villager.fallDistance = 0;
                villager.getNavigation().stop(); villager.setMovementSpeed(0); ROUTES.remove(villager); return true;
            }
        }
        return false;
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
