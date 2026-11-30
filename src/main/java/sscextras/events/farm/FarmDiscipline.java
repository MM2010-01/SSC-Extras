package sscextras.events.farm;

import java.util.*;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.math.Vec3d;
import sscextras.entities.golem.*;
import sscextras.entities.guardian.*;
import sscextras.entities.player.PlayerControl;
import sscextras.blocks.pedestal.DrakePedestal;
import sscextras.structures.farm.FarmSite;
import sscextras.items.farm.FarmEquipment;
import sscextras.items.guardian.GuardianEquipment;
import sscextras.structures.farm.FarmStalls;

/** Count completed recaptures, not attack packets or every tick against the boundary. */
public final class FarmDiscipline {
    public static final int ESCAPE_SIGHT_TICKS = 100;
    private static final Map<ServerPlayerEntity, Escape> ESCAPES = new WeakHashMap<>();
    private record Escape(UUID witness, long since, long last) { }
    private FarmDiscipline() { }
    public static void clear(ServerPlayerEntity player) { ESCAPES.remove(player); }

    public static boolean escaped(ServerPlayerEntity player) {
        var admission = FarmConversionState.get(player.getServer()).admissions.get(player.getUuid());
        return admission != null && admission.escaped;
    }

    public static boolean escapedFrom(ServerPlayerEntity player, FarmEquipment.Binding binding) {
        var admission = FarmConversionState.get(player.getServer()).admissions.get(player.getUuid());
        return admission != null && admission.escaped && binding.world().equals(admission.world) && binding.farm().equals(admission.farm);
    }

    /** A stall or an unfinished admission also identifies trainees who do not wear a farm collar yet. */
    private static FarmEquipment.Binding registration(ServerPlayerEntity player) {
        var admission = FarmConversionState.get(player.getServer()).admissions.get(player.getUuid());
        if (admission != null) return new FarmEquipment.Binding(admission.world, admission.farm);
        var claim = FarmStalls.claim(player);
        if (claim != null) return new FarmEquipment.Binding(claim.world(), claim.farm());
        var account = FarmLabor.account(player);
        if (account != null) return account.binding;
        var collar = FarmEquipment.collar(player);
        return collar != null ? collar : FarmEquipment.cuffs(player);
    }

    public static boolean belongsElsewhere(ServerPlayerEntity player, FarmSite farm) {
        var home = registration(player);
        return home != null && (!home.world().equals(player.getWorld().getRegistryKey()) || !home.farm().equals(farm));
    }

    public static boolean registeredAt(ServerPlayerEntity player, FarmSite farm) {
        var home = registration(player);
        return home != null && home.world().equals(player.getWorld().getRegistryKey())
                && home.farm().equals(farm) && !escaped(player);
    }

    /** Leaving the pursuit area, or losing a pursuing home Guardian outside the farm, ends local custody. */
    public static void checkDeparture(ServerPlayerEntity player, FarmSite lostBy) {
        if (!player.isAlive() || player.isSpectator() || player.isDisconnected() || RuneboundGuardian.state(player).detached) return;
        var state = FarmConversionState.get(player.getServer());
        var data = state.admissions.get(player.getUuid());
        var home = registration(player);
        if (home == null || lostBy != null && !lostBy.equals(home.farm())) return;
        boolean local = home.world().equals(player.getWorld().getRegistryKey());
        if (local && home.farm().contains(player.getBlockPos()) || forced(player)) return;
        var account = FarmLabor.account(player);
        // Unfitted trainees still have an admission to resume. An enrolled worker can shed its actual farm gear.
        boolean worker = account != null || data == null && FarmStalls.claim(player) != null
                || data != null && (data.activated || data.escaped && data.trainingStep < 0);
        if (worker && (data == null || !data.switchingCore() && (data.ritual == null || data.activated))
                && FarmEquipment.collar(player) == null && FarmEquipment.cuffs(player) == null) {
            if (local && FarmProtection.pursued(player, home.farm())) return;
            FarmLabor.unregister(player, home);
            clear(player);
            FarmConversions.hint(player, "escaped_farm");
            return;
        }
        if (player.isCreative() || local && lostBy == null && home.farm().pursuitRange(player.getPos())
                || data != null && (data.escaped || data.ritual != null || data.drakeModel != null
                || data.housing != FarmConversionState.Housing.NONE || data.collecting)) return;
        if (account != null && account.freedomPaid) return;
        if (data == null) {
            data = new FarmConversionState.Admission();
            data.world = home.world();
            data.farm = home.farm();
            state.admissions.put(player.getUuid(), data);
        }
        if (data.run != null) { data.run.finish(); data.run = null; }
        data.escaped = true;
        data.intakePedestal = null;
        data.caretaker = null;
        data.attendants.clear();
        FarmLabor.interrupt(player);
        FarmCommands.stop(player);
        var cart = ((sscextras.entities.cart.CartTowing.State)player).sscExtras$towedCart();
        if (cart != null && account != null && cart.getUuid().equals(account.cart)) cart.unhitch(false);
        FarmStalls.release(player, home);
        FarmStalls.syncName(player);
        clear(player);
        state.markDirty();
        FarmConversions.hint(player, "escaped_farm");
    }

    /** Suspend preparation outside its current station; the existing admission keeps all committed progress. */
    static boolean trainingEscape(ServerPlayerEntity player, FarmConversionState.Admission admission) {
        var claim = FarmStalls.claim(player);
        boolean outside;
        if (admission.intakePedestal != null) { clear(player); return false; }
        if (admission.trainingStep == 0) {
            if (claim == null) return false; // The fitting event owns missing/invalid housing cleanup.
            var home = FarmStalls.home(player.getServerWorld(), admission.farm, claim.stall());
            if (!DrakePedestal.intact(player.getWorld(), home)) return false;
            outside = player.squaredDistanceTo(DrakePedestal.position(home, player.getWorld().getBlockState(home))) > 4;
        } else outside = admission.trainingStep == 1 ? !admission.farm.contains(player.getBlockPos())
                : !FarmConversions.detained(player, admission.farm);
        if (!outside) { clear(player); return false; }
        if (admission.run != null) { admission.run.finish(); admission.run = null; }
        if (!FarmProtection.captureEligible(player) || forced(player)) { clear(player); return true; }
        observe(player, admission.farm);
        return true;
    }
    private static boolean forced(ServerPlayerEntity player) {
        return PlayerControl.active(player) || player.hasVehicle() || player.hasPassengers()
                || sscextras.events.drakes.DrakeLeashing.attached(player);
    }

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
        FarmProtection.caughtStealing(player, farm);
        int count = offence(player, farm);
        if (count > 0 && count < sscextras.config.FarmWorkConfig.offences() - 1)
            FarmConversions.hint(player, "discipline_warning");
    }
    /** Shared strike transaction for one completed recapture or one unpaid daily bill. Never seals eyes. */
    public static int offence(ServerPlayerEntity player, FarmSite farm) {
        return offences(player, farm, 1);
    }
    static int offences(ServerPlayerEntity player, FarmSite farm, long added) {
        var binding = FarmEquipment.collar(player);
        if (!eligible(player) || binding == null || !binding.farm().equals(farm)
                || !binding.world().equals(player.getWorld().getRegistryKey())) return 0;
        var collar = GuardianEquipment.equipped(player, "necklace");
        int limit = sscextras.config.FarmWorkConfig.offences();
        int count = (int)Math.min(limit, Math.max(0, collar.getOrCreateNbt().getInt("FarmOffences")) + added);
        collar.getOrCreateNbt().putInt("FarmOffences", count);
        player.currentScreenHandler.sendContentUpdates();
        if (FarmEquipment.command(collar) || collar.getOrCreateNbt().getBoolean("FarmCommandRequested")) return count;
        if (count >= limit) {
            if (FarmCommands.request(player)) FarmConversions.hint(player, "command_due");
        } else if (count == limit - 1) FarmConversions.hint(player, "command_warning");
        return count;
    }
    /** Called only for real movement packets. Five seconds of witnessed outward attempts mark one incident. */
    public static void movement(ServerPlayerEntity player, Vec3d next, boolean blocked) {
        if (!eligible(player)) {
            // Trainee recognition is sampled by the admission coordinator, independently of cuff packets.
            if (!FarmConversionState.get(player.getServer()).admissions.containsKey(player.getUuid())) clear(player);
            return;
        }
        if (forced(player)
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
        observe(player, binding.farm());
    }
    private static void observe(ServerPlayerEntity player, FarmSite farm) {
        var world = player.getServerWorld(); long now = world.getTime();
        var previous = ESCAPES.get(player);
        LivingEntity witness = previous == null ? null : world.getEntity(previous.witness()) instanceof LivingEntity living ? living : null;
        if (!witness(witness, player, farm)) {
            witness = world.getEntitiesByClass(GuardianShellEntity.class, farm.area().expand(32),
                    g -> farm.equals(g.farm()) && witness(g, player, farm)).stream().findFirst().orElse(null);
            if (witness == null) witness = FarmConversions.residents(world, farm).stream()
                    .filter(v -> witness(v, player, farm)).findFirst().orElse(null);
            previous = null;
        }
        if (witness == null) { ESCAPES.remove(player); return; }
        long since = previous == null || now - previous.last() > 10 || now < previous.last() ? now : previous.since();
        ESCAPES.put(player, new Escape(witness.getUuid(), since, now));
        if (previous == null) FarmConversions.hint(player, "escape_spotted");
        if (now - since < ESCAPE_SIGHT_TICKS) return;
        // A marked incident is now owned by the Guardian's existing alarm/capture lifecycle.
        if (FarmProtection.escape(player, farm)) FarmConversions.hint(player, "escape_marked");
    }
    private static boolean witness(LivingEntity actor, ServerPlayerEntity player, FarmSite farm) {
        if (actor == null || !actor.isAlive() || actor.isRemoved() || actor.getWorld() != player.getWorld()
                || !actor.canSee(player)) return false;
        return actor instanceof GuardianShellEntity guardian ? farm.equals(guardian.farm()) && guardian.powered()
                && guardian.seesFarmTarget(player)
                : actor instanceof VillagerEntity villager && farm.equals(FarmStorage.data(villager).farm)
                    && villager.squaredDistanceTo(player) <= 32 * 32;
    }
}
