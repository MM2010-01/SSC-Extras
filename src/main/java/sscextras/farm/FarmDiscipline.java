package sscextras.farm;

import java.util.*;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.math.Vec3d;
import sscextras.golem.*;
import sscextras.guardian.*;
import sscextras.player.PlayerControl;

/** Count completed recaptures, not attack packets or every tick against the boundary. */
public final class FarmDiscipline {
    public static final int ESCAPE_SIGHT_TICKS = 100;
    private static final Map<ServerPlayerEntity, Escape> ESCAPES = new WeakHashMap<>();
    private record Escape(UUID witness, long since, long last) { }
    private FarmDiscipline() { }

    /** Native attack callbacks and damage guards can stop the same harmless attempted offence at different points. */
    public static void protectedAttack(net.minecraft.entity.player.PlayerEntity attacker, net.minecraft.entity.Entity target) {
        if (attacker instanceof ServerPlayerEntity player && eligible(player) && GuardianEquipment.protects(player, target))
            FarmProtection.offence(player.getServerWorld(), player, target.getBlockPos());
    }

    public static boolean eligible(ServerPlayerEntity player) {
        var body = DrakeGolemBody.get(player);
        return player.isAlive() && !player.isCreative() && !player.isSpectator()
                && DrakeGolem.is(player) && body != null
                && FarmEquipment.collar(player) != null;
    }
    /** The physical farm collar carries its own disciplinary history across body transfers. */
    public static void recaptured(ServerPlayerEntity player, FarmSite farm) {
        ESCAPES.remove(player);
        offence(player, farm);
    }
    /** Shared strike transaction for one completed recapture or one unpaid daily bill. Never seals eyes. */
    public static int offence(ServerPlayerEntity player, FarmSite farm) {
        var binding = FarmEquipment.collar(player);
        if (!eligible(player) || binding == null || !binding.farm().equals(farm)
                || !binding.world().equals(player.getWorld().getRegistryKey())) return 0;
        var collar = GuardianEquipment.equipped(player, "necklace");
        int limit = sscextras.FarmWorkConfig.offences();
        int count = Math.min(limit, Math.max(0, collar.getOrCreateNbt().getInt("FarmOffences")) + 1);
        collar.getOrCreateNbt().putInt("FarmOffences", count);
        player.currentScreenHandler.sendContentUpdates();
        FarmConversions.hint(player, count >= limit ? "command_due"
                : count == limit - 1 ? "command_warning" : "discipline_warning");
        if (count >= limit) FarmCommands.request(player);
        return count;
    }
    /** Called only for real movement packets. Five seconds of witnessed outward attempts mark one incident. */
    public static void movement(ServerPlayerEntity player, Vec3d next, boolean blocked) {
        if (!eligible(player) || PlayerControl.active(player) || player.hasVehicle() || player.hasPassengers()
                || sscextras.drake.DrakeLeashing.attached(player)
                || !Double.isFinite(next.x) || !Double.isFinite(next.y) || !Double.isFinite(next.z)
                || next.squaredDistanceTo(player.getPos()) > 16) { ESCAPES.remove(player); return; }
        var binding = FarmEquipment.collar(player);
        if (!binding.world().equals(player.getWorld().getRegistryKey())) { ESCAPES.remove(player); return; }
        var world = player.getServerWorld(); long now = world.getTime();
        var previous = ESCAPES.get(player);
        if (!blocked) {
            // Native correction acknowledgements at the unchanged position are not an inward retreat.
            if (previous == null || next.squaredDistanceTo(player.getPos()) > .0001 || now - previous.last() > 10)
                ESCAPES.remove(player);
            return;
        }
        LivingEntity witness = previous == null ? null : world.getEntity(previous.witness()) instanceof LivingEntity living ? living : null;
        if (!witness(witness, player, binding.farm())) {
            witness = world.getEntitiesByClass(GuardianShellEntity.class, binding.farm().area().expand(8),
                    g -> binding.farm().equals(g.farm()) && witness(g, player, binding.farm())).stream().findFirst().orElse(null);
            if (witness == null) witness = FarmConversions.residents(world, binding.farm()).stream()
                    .filter(v -> witness(v, player, binding.farm())).findFirst().orElse(null);
            previous = null;
        }
        if (witness == null) { ESCAPES.remove(player); return; }
        long since = previous == null || now - previous.last() > 10 || now < previous.last() ? now : previous.since();
        ESCAPES.put(player, new Escape(witness.getUuid(), since, now));
        if (now - since < ESCAPE_SIGHT_TICKS) return;
        // A marked incident is now owned by the Guardian's existing alarm/capture lifecycle.
        FarmProtection.offence(world, player, player.getBlockPos());
    }
    private static boolean witness(LivingEntity actor, ServerPlayerEntity player, FarmSite farm) {
        if (actor == null || !actor.isAlive() || actor.isRemoved() || actor.getWorld() != player.getWorld()
                || !actor.canSee(player)) return false;
        return actor instanceof GuardianShellEntity guardian ? farm.equals(guardian.farm()) && guardian.powered()
                && guardian.squaredDistanceTo(player) <= GuardianShellEntity.FARM_SIGHT_RANGE * GuardianShellEntity.FARM_SIGHT_RANGE
                : actor instanceof VillagerEntity villager && farm.equals(FarmStorage.data(villager).farm)
                    && villager.squaredDistanceTo(player) <= 32 * 32;
    }
}
