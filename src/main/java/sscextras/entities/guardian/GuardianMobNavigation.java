package sscextras.entities.guardian;

import net.minecraft.entity.ai.control.FlightMoveControl;
import net.minecraft.entity.ai.control.MoveControl;
import net.minecraft.entity.ai.pathing.BirdNavigation;
import net.minecraft.entity.ai.pathing.EntityNavigation;
import net.minecraft.entity.ai.pathing.MobNavigation;
import net.minecraft.entity.ai.pathing.LandPathNodeMaker;
import net.minecraft.entity.ai.pathing.BirdPathNodeMaker;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.entity.ai.pathing.PathNodeNavigator;
import net.minecraft.entity.ai.pathing.PathNodeType;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.BlockView;
import net.minecraft.world.World;
import net.minecraft.world.chunk.ChunkCache;
import java.util.List;
import sscextras.entities.cart.CartEntity;

/** Resident-only adapter: the existing village goal selects one native ground/air controller at a time. */
public final class GuardianMobNavigation {
    private final GuardianShellEntity body;
    final EntityNavigation ground, air;
    final MoveControl walking, flight;
    GuardianMobNavigation(GuardianShellEntity body) {
        this.body = body; ground = body.getNavigation(); walking = body.getMoveControl();
        air = new BirdNavigation(body, body.getWorld()) {
            @Override public Path findPathTo(BlockPos target, int distance) {
                return hasTerrain(world, target.getX(), target.getZ()) ? super.findPathTo(target, distance) : null;
            }
            @Override protected PathNodeNavigator createPathNodeNavigator(int range) {
                var obstacles = new PathObstacles();
                nodeMaker = new BirdPathNodeMaker() {
                    @Override public void init(ChunkCache cache, MobEntity mob) { super.init(cache,mob); obstacles.capture(mob); }
                    @Override public void clear() { obstacles.clear(); super.clear(); }
                    @Override public PathNodeType getNodeType(BlockView world,int x,int y,int z,MobEntity mob) {
                        return obstacles.blocks(mob,x,y,z) ? PathNodeType.BLOCKED : super.getNodeType(world,x,y,z,mob);
                    }
                };
                return new PathNodeNavigator(nodeMaker,range);
            }
        }; air.setCanSwim(true);
        ((BirdNavigation)air).setCanEnterOpenDoors(true);
        flight = new FlightMoveControl(body, 20, true);
    }
    static MobNavigation ground(GuardianShellEntity body, World world) {
        return new MobNavigation(body,world) {
            @Override public Path findPathTo(BlockPos target, int distance) {
                return hasTerrain(world, target.getX(), target.getZ()) ? super.findPathTo(target, distance) : null;
            }
            @Override protected PathNodeNavigator createPathNodeNavigator(int range) {
                var obstacles = new PathObstacles();
                nodeMaker = new LandPathNodeMaker() {
                    @Override public void init(ChunkCache cache,MobEntity mob) { super.init(cache,mob); obstacles.capture(mob); }
                    @Override public void clear() { obstacles.clear(); super.clear(); }
                    @Override public PathNodeType getNodeType(BlockView world,int x,int y,int z,MobEntity mob) {
                        return obstacles.blocks(mob,x,y,z) ? PathNodeType.BLOCKED : super.getNodeType(world,x,y,z,mob);
                    }
                };
                nodeMaker.setCanEnterOpenDoors(true);
                return new PathNodeNavigator(nodeMaker,range);
            }
        };
    }
    /** Get only a ready chunk; a pending player chunk ticket may still be generating its terrain. */
    private static boolean hasTerrain(World world, int x, int z) {
        return world.getChunkManager().getWorldChunk(x >> 4, z >> 4) != null;
    }
    /** One loaded-entity snapshot per native search; carts retain their physical collision and inventory owners. */
    private static final class PathObstacles {
        private List<Box> boxes = List.of();
        void capture(MobEntity mob) {
            double range=mob.getAttributeValue(net.minecraft.entity.attribute.EntityAttributes.GENERIC_FOLLOW_RANGE)+16;
            boxes=mob.getWorld().getEntitiesByClass(CartEntity.class,mob.getBoundingBox().expand(range),
                    cart->!cart.isSpectator()&&mob.collidesWith(cart)).stream().map(CartEntity::getBoundingBox).toList();
        }
        void clear() { boxes=List.of(); }
        boolean blocks(MobEntity mob,int x,int y,int z) {
            // The native search sees missing chunks as air. Following such a path loads terrain on the server tick.
            if (!hasTerrain(mob.getWorld(), x, z)) return true;
            if(boxes.isEmpty())return false;
            // Path.getNodePosition centers a wide mob across its integer node footprint.
            double center=(int)(mob.getWidth()+1)*.5;
            var body=mob.getDimensions(mob.getPose()).getBoxAt(x+center,y,z+center).expand(.05,0,.05);
            for(var box:boxes)if(body.intersects(box))return true;
            return false;
        }
    }
    public boolean reachable(Vec3d target) {
        if (!body.powered() || body.core.isEmpty()) return false;
        var path = ground.findPathTo(BlockPos.ofFloored(target), 1);
        if (path != null && path.reachesTarget()) return true;
        path = body.energy() > 0 ? air.findPathTo(airTarget(target), 1) : null;
        return path != null && path.reachesTarget();
    }
    /** Farm alarms use the same controllers, with a rapid air interception or ground charge. */
    public boolean pursue(net.minecraft.entity.LivingEntity target) {
        return pursue(target.getPos());
    }
    boolean pursue(Vec3d position) { return rapidTo(position, 3, 1.15); }
    net.minecraft.entity.ai.pathing.Path searchPath(BlockPos position) {
        var path = ground.findPathTo(position, 0);
        return path != null && path.reachesTarget() ? path : air.findPathTo(position, 0);
    }
    /** The same farm charge carries a captive home, slowing early enough for a safe pedestal approach. */
    public boolean carryTo(Vec3d target) { return rapidTo(target, 6, .8); }
    private boolean rapidTo(Vec3d target, double slowRange, double slowSpeed) {
        double distance = body.squaredDistanceTo(target);
        if (body.farm() == null || distance < slowRange * slowRange) return moveTo(target, slowSpeed, false);
        if (distance > 12 * 12 && moveTo(target.add(0, 1, 0), 2.8, true)) return true;
        return moveTo(target, 3.2, false);
    }
    /** Flight is a fallback; requireFlight is only for physically blocked carry clearance. */
    public boolean moveTo(Vec3d target, double speed, boolean requireFlight) {
        if (!body.powered() || body.core.isEmpty()) return false;
        // An airborne walking mob cannot search for a land path, even when its last node just completed.
        // Wait for the step/jump to land instead of treating that temporary limitation as an air-only route.
        if (!requireFlight && !body.flying() && !body.isOnGround() && !body.isTouchingWater()
                && !body.isInLava() && !body.hasVehicle()) {
            ground.setSpeed(speed); return !ground.isIdle();
        }
        var path = !requireFlight ? ground.findPathTo(BlockPos.ofFloored(target), 1) : null;
        boolean fly = path == null || !path.reachesTarget();
        // Wide mobs can finish a native ground path outside interaction range, especially at a corner.
        // Close a clear final gap with the selected native controller instead of restarting that finished path.
        if (body.squaredDistanceTo(target) < 9
                && body.getWorld().isSpaceEmpty(body, body.getBoundingBox().stretch(target.subtract(body.getPos())))) {
            body.flightMode(fly); body.getNavigation().stop();
            body.getMoveControl().moveTo(target.x, target.y, target.z, speed); return true;
        }
        // Use the same arrival tolerance as reachable(); narrow stalls may only have a nearby clear air node.
        // The collision-checked final approach above closes the remaining physical gap.
        if (fly) path = air.findPathTo(airTarget(target), 1);
        if (path == null || !path.reachesTarget()) return false;
        body.flightMode(fly); body.getNavigation().startMovingAlong(path, speed);
        return true;
    }
    private static BlockPos airTarget(Vec3d target) {
        // A pedestal's .75-height surface is inside a solid block node; flying nodes need clear whole-block feet.
        return BlockPos.ofFloored(target.x, Math.ceil(target.y), target.z);
    }
    public void stop(boolean land) {
        body.getNavigation().stop();
        body.getMoveControl().moveTo(body.getX(), body.getY(), body.getZ(), 0);
        body.setVelocity(Vec3d.ZERO); body.setForwardSpeed(0); body.setUpwardSpeed(0);
        if (land) body.flightMode(false);
    }
}
