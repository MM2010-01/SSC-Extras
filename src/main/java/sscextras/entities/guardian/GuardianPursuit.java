package sscextras.entities.guardian;

import java.util.Map;
import net.minecraft.entity.LivingEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.math.Vec3d;
import sscextras.events.NpcSearch;

/** Farm-only sight memory. The native village goal remains the sole movement owner. */
public final class GuardianPursuit {
    static final int LOCATION_MEMORY = 30 * 20, SEARCH_TIME = 60 * 20;
    private final GuardianShellEntity guardian;
    private final boolean collectingEscapee;
    private final NpcSearch.Waypoint waypoint = new NpcSearch.Waypoint();
    private Vec3d lastKnown;
    private long lastSeen;
    private boolean hidden;

    GuardianPursuit(GuardianShellEntity guardian, LivingEntity target) {
        this.guardian = guardian;
        collectingEscapee = target instanceof ServerPlayerEntity player && sscextras.events.farm.FarmDiscipline.escaped(player);
        lastKnown = target.getPos(); lastSeen = guardian.getWorld().getTime();
    }
    public static boolean detects(GuardianShellEntity guard, LivingEntity target) {
        return guard.getWorld() == target.getWorld() && guard.squaredDistanceTo(target)
                <= GuardianShellEntity.FARM_SIGHT_RANGE * GuardianShellEntity.FARM_SIGHT_RANGE && guard.canSee(target);
    }
    public static boolean inGrabRange(GuardianShellEntity guard, LivingEntity target) {
        return guard.getWorld() == target.getWorld() && guard.squaredDistanceTo(target) <= 4 && guard.canSee(target);
    }
    boolean update(LivingEntity target) {
        if (collectingEscapee && target instanceof ServerPlayerEntity player && !sscextras.events.farm.FarmDiscipline.escaped(player)) {
            guardian.clearOffender(target.getUuid());
            guardian.routes.stop(false);
            return false;
        }
        long now = guardian.getWorld().getTime();
        boolean seen = detects(guardian, target);
        if (seen) {
            if (!guardian.farm().pursuitRange(target.getPos())) { escaped(target); return false; }
            if (hidden) hint(target, "pursuit_found");
            lastKnown = target.getPos(); lastSeen = now; hidden = false; waypoint.clear();
        } else if (!hidden) { hidden = true; hint(target, "pursuit_lost"); }
        if (now - lastSeen >= LOCATION_MEMORY + SEARCH_TIME) { escaped(target); return false; }
        guardian.alertUntil = lastSeen + LOCATION_MEMORY + SEARCH_TIME;
        return true;
    }
    Vec3d destination() {
        return guardian.getWorld().getTime() - lastSeen < LOCATION_MEMORY ? lastKnown
                : NpcSearch.destination(guardian, lastKnown, Map.of(guardian, waypoint), guardian.routes::searchPath);
    }
    Vec3d lastKnown() { return lastKnown; }
    boolean hidden() { return hidden; }
    private void escaped(LivingEntity target) {
        guardian.clearOffender(target.getUuid());
        if (target instanceof ServerPlayerEntity player)
            sscextras.events.farm.FarmDiscipline.checkDeparture(player, guardian.farm());
        hint(target, "pursuit_escaped"); guardian.routes.stop(false);
    }
    private static void hint(LivingEntity target, String key) {
        if (target instanceof ServerPlayerEntity player) sscextras.events.farm.FarmConversions.hint(player, key);
    }
}
