package sscextras.entities.guardian;

import java.util.ArrayList;
import java.util.Comparator;
import net.minecraft.block.BlockState;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import sscextras.blocks.pedestal.DrakePedestal;
import sscextras.blocks.pedestal.GuardianPedestal;
import sscextras.entities.golem.AbstractGolemEntity;

/** Low-power detour for an AI-driven body. Only loaded, intact charging surfaces are considered. */
public final class CarvedPedestals {
    private static final int RADIUS = 40;
    private record Surface(BlockPos corner, Vec3d feet) { }
    private BlockPos destination;
    private long nextSearch, nextPath;
    private final sscextras.events.farm.FarmProtection.ChargingAccess access = new sscextras.events.farm.FarmProtection.ChargingAccess();

    public static boolean standing(LivingEntity body) {
        return GuardianPedestal.beneath(body) != null || DrakePedestal.beneath(body) != null;
    }
    boolean permits(net.minecraft.server.network.ServerPlayerEntity player) {
        var drake = DrakePedestal.beneath(player);
        return drake != null ? access.allow(player, drake) : GuardianPedestal.beneath(player) != null;
    }
    public boolean resting(AbstractGolemEntity body) {
        return destination != null && (destination.equals(GuardianPedestal.beneath(body)) || destination.equals(DrakePedestal.beneath(body)));
    }
    public void reset() { destination = null; nextSearch = nextPath = 0; }
    private static Vec3d surface(ServerWorld world, BlockPos pos) {
        var chunk = world.getChunkManager().getWorldChunk(pos.getX() >> 4, pos.getZ() >> 4);
        if (chunk == null) return null;
        var state = chunk.getBlockState(pos);
        if (DrakePedestal.isPedestal(state)) return DrakePedestal.intact(world, pos) ? DrakePedestal.position(pos, state) : null;
        return GuardianPedestal.intact(world, pos) ? GuardianPedestal.position(pos) : null;
    }
    private static boolean drakeCorner(BlockState state) { return DrakePedestal.isPedestal(state) && state.get(DrakePedestal.PART) == 0; }
    // A pedestal's walkable slab top lies inside a solid block node. Aim for the air node above it.
    private static BlockPos approach(Vec3d surface) {
        return BlockPos.ofFloored(surface.x, Math.ceil(surface.y), surface.z);
    }
    private static ArrayList<BlockPos> candidates(ServerWorld world, BlockPos from) {
        var result = new ArrayList<>(GuardianPedestal.nearby(world, from, RADIUS));
        for (int cx=(from.getX()-RADIUS)>>4; cx<=(from.getX()+RADIUS)>>4; cx++) {
            for (int cz=(from.getZ()-RADIUS)>>4; cz<=(from.getZ()+RADIUS)>>4; cz++) {
                var chunk = world.getChunkManager().getWorldChunk(cx, cz);
                if (chunk == null) continue;
                int first = Math.max(world.getBottomSectionCoord(), (from.getY()-RADIUS)>>4);
                int last = Math.min(world.getTopSectionCoord()-1, (from.getY()+RADIUS)>>4);
                for (int sy=first; sy<=last; sy++) {
                    var section = chunk.getSection(world.sectionCoordToIndex(sy));
                    if (!section.hasAny(CarvedPedestals::drakeCorner)) continue;
                    for (int y=0; y<16; y++) for (int z=0; z<16; z++) for (int x=0; x<16; x++) {
                        if (!drakeCorner(section.getBlockState(x,y,z))) continue;
                        var pos = new BlockPos((cx<<4)+x, (sy<<4)+y, (cz<<4)+z);
                        if (pos.isWithinDistance(from,RADIUS)) result.add(pos);
                    }
                }
            }
        }
        return result;
    }
    public boolean drive(AbstractGolemEntity body) {
        if (!(body.getWorld() instanceof ServerWorld world) || body.energy() <= 0) return false;
        double charge = body.energyFraction();
        if (charge >= 1) { reset(); return false; }
        if (destination == null && (charge >= .2 || body.statue())) return false;
        if (sscextras.items.golem.GolemCoreItem.aiType(body.installedCore()) == null) return false;
        long now = world.getTime();
        Path path = null;
        Vec3d at;
        if (destination == null) {
            if (now < nextSearch) return false;
            nextSearch = now + 80;
            var options = new ArrayList<Surface>();
            for (var pos : candidates(world, body.getBlockPos())) {
                var feet = surface(world, pos);
                if (feet != null) options.add(new Surface(pos, feet));
            }
            options.sort(Comparator.comparingDouble(option -> body.squaredDistanceTo(option.feet())));
            var underfoot = GuardianPedestal.beneath(body);
            if (underfoot == null) underfoot = DrakePedestal.beneath(body);
            at = null;
            for (var option : options) {
                if (!clear(body, option.feet())) continue;
                if (!option.corner().equals(underfoot)) {
                    path = body.getNavigation().findPathTo(approach(option.feet()), 0);
                    if (path == null || !path.reachesTarget()) continue;
                }
                destination = option.corner(); at = option.feet(); break;
            }
            if (destination == null) return false;
        } else {
            at = surface(world, destination);
            if (at == null || !clear(body, at)) { destination = null; body.getNavigation().stop(); return false; }
        }
        if (body.returningToChargeAt(destination)) { destination = null; return false; }
        if (resting(body)) {
            body.getNavigation().stop(); body.setMovementSpeed(0); body.setForwardSpeed(0); body.setSidewaysSpeed(0);
            return true;
        }
        if (now >= nextPath) {
            nextPath = now + 20;
            if (path == null) path = body.getNavigation().findPathTo(approach(at), 0);
            if (path == null || !path.reachesTarget() || !body.getNavigation().startMovingAlong(path, 1)) {
                destination = null; return false;
            }
        }
        body.getNavigation().tick(); body.getMoveControl().tick(); body.getLookControl().tick(); body.getJumpControl().tick();
        return true;
    }
    private static boolean clear(AbstractGolemEntity body, Vec3d center) {
        var box = body.getBoundingBox().offset(center.subtract(body.getPos())).contract(.01);
        return body.getWorld().isSpaceEmpty(body, box) && body.getWorld().getOtherEntities(body, box,
                e -> e instanceof LivingEntity && e.isAlive() && !e.isSpectator()).isEmpty();
    }
}
