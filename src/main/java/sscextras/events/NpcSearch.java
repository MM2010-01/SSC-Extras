package sscextras.events;

import java.util.Map;
import java.util.function.Function;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

/** Bounded loaded-terrain search around a supplied sighting; the caller owns detection and lifetime. */
public final class NpcSearch {
    public static final int RADIUS = 32;
    private NpcSearch() { }
    public static final class Waypoint {
        Vec3d destination;
        long nextChoice, expires;
        int sweep;
        public void clear() { destination = null; nextChoice = expires = 0; sweep = 0; }
    }
    public static Vec3d destination(MobEntity guard, Vec3d lastKnown,
            Map<? extends MobEntity, Waypoint> hunters, Function<BlockPos, Path> paths) {
        var search = hunters.get(guard);
        long time = guard.getWorld().getTime();
        var body = guard.getRootVehicle();
        if (time < search.nextChoice || search.destination != null && time < search.expires
                && body.squaredDistanceTo(search.destination) > 4) return search.destination == null ? lastKnown : search.destination;
        var previous = search.destination;
        search.destination = null;
        search.nextChoice = time + 20;
        int sector = 0;
        for (var other : hunters.keySet()) { if (other == guard) break; sector++; }
        double angle = Math.PI * 2 * sector / hunters.size() + search.sweep * Math.PI / 3;
        int radius = 8 + search.sweep++ % 4 * 8;
        for (int attempt = 0; attempt < 8; attempt++) {
            double direction = angle + attempt * Math.PI / 4;
            var candidate = BlockPos.ofFloored(lastKnown.add(Math.cos(direction) * radius, 0, Math.sin(direction) * radius));
            if (!guard.getWorld().isChunkLoaded(candidate)) continue;
            var path = paths.apply(candidate);
            if (path == null || !path.reachesTarget() || path.getLength() == 0) continue;
            var point = Vec3d.ofBottomCenter(path.getNodePos(path.getLength() - 1));
            double dx = point.x - lastKnown.x, dz = point.z - lastKnown.z;
            if (dx * dx + dz * dz > (RADIUS + 1) * (RADIUS + 1)
                    || Math.abs(point.y - lastKnown.y) > 8 || body.squaredDistanceTo(point) < 9
                    || previous != null && previous.squaredDistanceTo(point) < 16
                    || hunters.values().stream().anyMatch(other -> other.destination != null && other.destination.squaredDistanceTo(point) < 36)) continue;
            search.destination = point; search.expires = time + 160;
            return point;
        }
        return lastKnown;
    }
}
