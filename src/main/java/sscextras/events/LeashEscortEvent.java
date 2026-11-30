package sscextras.events;

import net.minecraft.entity.mob.PillagerEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.registry.RegistryKey;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import java.util.List;
import sscextras.events.drakes.DrakeBattleGoal;
import sscextras.events.drakes.DrakeLeashing;
import sscextras.events.drakes.DrakeOutpostOwnership;

public final class LeashEscortEvent extends NpcEvent {
    public record Template(double separation, int pathInterval, int timeout) {
        public Template {
            if (!Double.isFinite(separation) || separation <= 0 || pathInterval <= 0 || timeout <= 0)
                throw new IllegalArgumentException("Invalid escort template");
        }
        public static final Template STANDARD = new Template(7, 10, 3600);
    }
    public record Route(RegistryKey<World> dimension, Vec3d from, Vec3d to) { }
    private final MobEntity guide;
    private final PlayerEntity target;
    private final Template template;
    private final Route route;
    private final EventAssignments assignments;
    private final NpcEvent reservationOwner;
    private final long started;
    private long nextPath;
    private Vec3d lastDestination;
    private boolean recovering;
    private boolean keepLeash;

    private LeashEscortEvent(MobEntity guide, PlayerEntity target, Vec3d destination, Template template, NpcEvent parent) {
        this.guide = guide; this.target = target; this.template = template;
        route = new Route(target.getWorld().getRegistryKey(), target.getPos(), destination);
        assignments = DrakeOutpostOwnership.get(target.getServer()).assignments();
        reservationOwner = parent == null ? this : parent;
        started = guide.age;
    }
    public static LeashEscortEvent start(MobEntity guide, PlayerEntity target, Vec3d destination, NpcEvent parent) {
        return start(guide, target, destination, Template.STANDARD, parent);
    }
    public static LeashEscortEvent start(MobEntity guide, PlayerEntity target, Vec3d destination, Template template, NpcEvent parent) {
        if (target.getWorld().isClient || guide.getWorld() != target.getWorld() || DrakeLeashing.holder(target) != guide) return null;
        var event = new LeashEscortEvent(guide, target, destination, template, parent);
        if (parent == null) {
            if (!event.assignments.acquire(event, List.of(guide.getUuid(), target.getUuid()))) return null;
        } else if (parent.status() == Status.FINISHED || event.assignments.owner(guide.getUuid()) != parent
                || event.assignments.owner(target.getUuid()) != parent) return null;
        event.resume(); return event;
    }
    public Route route() { return route; }
    public void handoff() { keepLeash = true; finish(); }
    public boolean valid() {
        return status() != Status.FINISHED && target.isAlive() && guide.isAlive() && guide.getWorld() == target.getWorld()
                && route.dimension().equals(target.getWorld().getRegistryKey()) && DrakeLeashing.holder(target) == guide
                && assignments.owner(guide.getUuid()) == reservationOwner && assignments.owner(target.getUuid()) == reservationOwner
                && guide.age - started < template.timeout();
    }
    public boolean move(Vec3d waypoint, double speed, boolean direct) {
        return move(waypoint, speed, direct, false);
    }
    /** Shorten an event-owned lead only for its caller's confined final approach. */
    public boolean approach(Vec3d waypoint, double speed, boolean direct) {
        return move(waypoint, speed, direct, true);
    }
    private boolean move(Vec3d waypoint, double speed, boolean direct, boolean close) {
        if (!valid()) { finish(); return false; }
        DrakeLeashing.approachEscort(target, reservationOwner, close && waypoint != null && guide.squaredDistanceTo(waypoint) <= 9);
        var recovery = DrakeLeashing.recoveryDestination(target, guide);
        boolean nextRecovery = recovery != null;
        if (nextRecovery != recovering) { nextPath = 0; recovering = nextRecovery; }
        if (recovery != null) { waypoint = recovery; direct = false; pause(); }
        else {
            resume();
            if (guide.getRootVehicle().squaredDistanceTo(target) > template.separation() * template.separation()) waypoint = null;
        }
        var navigation = guide.getNavigation();
        if (waypoint == null) {
            mounted(null, 0, false); navigation.stop(); guide.getMoveControl().moveTo(guide.getX(),guide.getY(),guide.getZ(),0); return true;
        }
        if (!recovering && guide instanceof net.minecraft.entity.passive.VillagerEntity farmer
                && target instanceof net.minecraft.server.network.ServerPlayerEntity follower
                && sscextras.events.farm.FarmStorage.isFarmer(farmer)
                && VillagerWork.recoverFarmEscort(farmer, follower, waypoint)) nextPath = 0;
        if (direct) {
            if (!mounted(waypoint, speed, true)) {
                navigation.stop(); guide.getMoveControl().moveTo(waypoint.x, waypoint.y, waypoint.z, speed);
            }
        } else if (guide.age >= nextPath || lastDestination == null || lastDestination.squaredDistanceTo(waypoint) > 1) {
            nextPath = guide.age + template.pathInterval(); lastDestination = waypoint;
            if (!mounted(waypoint, speed, false))
                navigation.startMovingAlong(navigation.findPathTo(waypoint.x, waypoint.y, waypoint.z, 0), speed);
        }
        return true;
    }
    private boolean mounted(Vec3d waypoint, double speed, boolean direct) {
        return guide instanceof PillagerEntity pillager && DrakeBattleGoal.of(pillager).movePursuit(target,waypoint,speed,direct);
    }
    @Override protected void release() {
        DrakeLeashing.approachEscort(target, reservationOwner, false);
        if (reservationOwner == this) {
            if (!keepLeash && assignments.owner(target.getUuid()) == this && DrakeLeashing.holder(target) == guide) DrakeLeashing.detach(target, false);
            assignments.release(this);
        }
    }
}
