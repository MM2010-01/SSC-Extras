package sscextras.events.farm;

import java.util.Comparator;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.mob.Monster;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.onixary.shapeShifterCurseFabric.player_form.utils.FormUtils;
import net.onixary.shapeShifterCurseFabric.player_form.RegPlayerForms;
import net.onixary.shapeShifterCurseFabric.status_effects.attachment.EffectManager;
import sscextras.entities.player.instinct.CreatureInstinct;
import sscextras.entities.player.bodymorph.MoldedDrake;
import sscextras.entities.drakes.EarthenDrake;
import sscextras.entities.guardian.GuardianShellEntity;
import sscextras.structures.farm.FarmSite;

/** Farm offence attribution and capture admission. Native Guardian goals own the response. */
public final class FarmProtection {
    static final String PROPERTY = "FarmProperty";
    private FarmProtection() { }
    public static boolean captureEligible(ServerPlayerEntity player) {
        if (!player.isAlive() || player.isCreative() || player.isSpectator()) return false;
        if (sscextras.entities.golem.DrakeGolem.is(player)) return true;
        if (EarthenDrake.stage(player) >= 0 || MoldedDrake.active(player)) return true;
        var progression = CreatureInstinct.progressionForm(player);
        if (progression != null && progression.getFormGroup() == EarthenDrake.GROUP) return true;
        var transition = sscextras.entities.player.SscTransforms.data(player).transformEndForm;
        if (transition != null && transition.getFormGroup() == EarthenDrake.GROUP) return true;
        var form = FormUtils.getPlayerForm(player);
        // The farm physically molds an unenabled original body; it need not gain creature instinct first.
        return !EffectManager.hasTransformativeEffect(player)
                && (form == RegPlayerForms.ORIGINAL_BEFORE_ENABLE && !sscextras.entities.player.SscTransforms.transforming(player)
                    || CreatureInstinct.originalBody(form) && CreatureInstinct.canGain(player, EarthenDrake.CURSE));
    }
    public static boolean captureEligible(ServerPlayerEntity player, FarmSite farm) {
        return !FarmCommunity.abandoned(player.getServerWorld(), farm) && captureEligible(player)
                && (FarmDiscipline.escaped(player) || !FarmDiscipline.belongsElsewhere(player, farm));
    }
    /** Only a successful, unauthorized break opens a theft case. The cart shares the native harvest exemption. */
    public static void blockBroken(ServerPlayerEntity player, BlockPos pos, net.minecraft.block.BlockState broken) {
        if (player.isCreative() || player.isSpectator() || FarmLabor.authorizedHarvest(player, pos, broken)) return;
        var world = player.getServerWorld();
        if (sscextras.entities.golem.DrakeGolem.is(player)) {
            var farm = FarmSite.containing(world, pos);
            if (farm == null || FarmCommunity.abandoned(world, farm)) return;
            if (FarmCommunity.get(world, farm).thefts.add(player.getUuid())) {
                FarmConversionState.get(player.getServer()).markDirty();
                FarmConversions.hint(player, "block_theft");
            }
            offence(player, farm);
            return;
        }
        offence(world, player, pos);
    }
    public static void markDrops(ServerPlayerEntity player, BlockPos pos, net.minecraft.block.BlockState broken,
                                 java.util.List<net.minecraft.item.ItemStack> drops) {
        if (drops.isEmpty() || player.isCreative() || player.isSpectator() || !sscextras.entities.golem.DrakeGolem.is(player)
                || FarmLabor.authorizedHarvest(player, pos, broken)) return;
        var world = player.getServerWorld();
        var farm = FarmSite.containing(world, pos);
        if (farm == null || FarmCommunity.abandoned(world, farm)) return;
        for (var stack : drops) {
            var owner = stack.getOrCreateSubNbt(PROPERTY);
            owner.putString("World", world.getRegistryKey().getValue().toString());
            owner.putLong("Origin", farm.origin().asLong());
        }
    }
    static boolean stolenHere(net.minecraft.item.ItemStack stack, ServerWorld world, FarmSite farm) {
        var owner = stack.getSubNbt(PROPERTY);
        return owner != null && owner.getLong("Origin") == farm.origin().asLong()
                && owner.getString("World").equals(world.getRegistryKey().getValue().toString());
    }
    /** Seize goods on physical capture. A replay or a grab at a different site cannot confiscate twice. */
    public static void caughtStealing(ServerPlayerEntity player, FarmSite farm) {
        var world = player.getServerWorld();
        var state = FarmConversionState.get(player.getServer());
        var community = state.communities.get(net.minecraft.util.math.GlobalPos.create(world.getRegistryKey(), farm.origin()));
        if (community == null || !community.thefts.remove(player.getUuid())) return;
        var farmer = FarmConversions.residents(world, farm).stream().min(Comparator.comparingDouble(player::squaredDistanceTo)).orElse(null);
        FarmStorage.confiscateTheft(player, farm, farmer == null ? community.custody::add : FarmStorage.data(farmer)::take);
        state.markDirty();
        FarmConversions.hint(player, "goods_seized");
    }

    /** One continuous draw from a slab is one theft attempt. Membership can change during a draw. */
    public static final class ChargingAccess {
        private ServerWorld world;
        private BlockPos corner;
        private FarmSite farm;
        private int farmCount;
        private long lastAttempt;
        private boolean reported;

        public boolean allow(ServerPlayerEntity player, BlockPos pos) {
            if (player.isCreative() || player.isSpectator()) return true;
            var currentWorld = player.getServerWorld();
            long now = currentWorld.getTime();
            int count = FarmConversionState.get(player.getServer()).plots.size();
            if (world != currentWorld || !pos.equals(corner) || count != farmCount || now < lastAttempt || now - lastAttempt > 1) {
                world = currentWorld;
                corner = pos.toImmutable();
                farmCount = count;
                farm = FarmSite.containing(world, corner);
                reported = false;
            }
            lastAttempt = now;
            if (farm == null || FarmCommunity.abandoned(world, farm) || FarmDiscipline.registeredAt(player, farm)) {
                reported = false;
                return true;
            }
            boolean newAdmission = FarmConversions.powerTheft(player, farm, corner);
            if (newAdmission || !reported) {
                reported = true;
                player.sendMessage(net.minecraft.text.Text.translatable("message.ssc-extras.drake_pedestal.power_theft"), false);
                offence(world, player, corner);
            }
            return !FarmDiscipline.belongsElsewhere(player, farm);
        }
    }
    /** A farmer who meets an escapee can raise the same local alarm as a Guardian who spots one. */
    static boolean reclaim(ServerPlayerEntity player, VillagerEntity farmer) {
        var farm = FarmStorage.data(farmer).farm;
        if (!FarmDiscipline.escaped(player) || !captureEligible(player) || !farm.contains(player.getBlockPos())
                || !farm.contains(farmer.getBlockPos()) || player.hasVehicle() || player.hasPassengers()
                || sscextras.entities.player.PlayerControl.active(player) || sscextras.events.drakes.DrakeLeashing.attached(player)) return false;
        if (sscextras.entities.golem.DrakeGolem.is(player) && farmer.squaredDistanceTo(player) <= 4
                && sscextras.events.drakes.DrakeOutpostOwnership.get(player.getServer()).assignments().owner(player.getUuid()) == null) {
            var bays = sscextras.structures.farm.FarmStalls.available(player, farm);
            if (!bays.isEmpty() && FarmVolunteers.enrollGolem(player, farmer, bays.get(0))) {
                FarmDiscipline.recaptured(player, farm);
                clearAlert(player, farm);
                return true;
            }
        }
        return respond(player, player.getServerWorld().getEntitiesByClass(GuardianShellEntity.class, farm.area().expand(32),
                guard -> guard.isAlive() && farm.equals(guard.farm()) && !guard.isTeammate(player)));
    }
    public static void offence(ServerWorld world, Entity offender, BlockPos crime) {
        if (!(offender instanceof LivingEntity living) || !living.isAlive()
                || living instanceof PlayerEntity player && (player.isCreative() || player.isSpectator())) return;
        if (living instanceof ServerPlayerEntity player) {
            FarmLabor.interrupt(player); FarmCommands.offence(player, crime);
        }
        var guardians = world.getEntitiesByClass(GuardianShellEntity.class, new Box(crime).expand(GuardianShellEntity.FARM_SIGHT_RANGE),
                g -> g.isAlive() && g.farm() != null && g.farm().contains(crime) && !g.isTeammate(living));
        respond(living, guardians);
    }
    /** A witnessed escape belongs to its saved farm even after the player crosses its boundary. */
    public static boolean escape(ServerPlayerEntity player, FarmSite farm) {
        if (!captureEligible(player) || !farm.pursuitRange(player.getPos())) return false;
        return offence(player, farm);
    }
    /** Theft from a resident and witnessed escapes belong to that farm, even on the pursuit route. */
    public static boolean offence(ServerPlayerEntity player, FarmSite farm) {
        if (!player.isAlive() || player.isCreative() || player.isSpectator()) return false;
        FarmLabor.interrupt(player); FarmCommands.offence(player, farm.origin());
        var guards = player.getServerWorld().getEntitiesByClass(GuardianShellEntity.class,
                farm.area().expand(32), g -> g.isAlive() && farm.equals(g.farm()) && !g.isTeammate(player));
        return respond(player, guards);
    }
    private static boolean respond(LivingEntity offender, java.util.List<GuardianShellEntity> guardians) {
        return respond(offender, guardians, guard -> true);
    }
    private static boolean respond(LivingEntity offender, java.util.List<GuardianShellEntity> guardians,
            java.util.function.Predicate<GuardianShellEntity> eligible) {
        // One defender owns each response; shared event assignments prevent duplicate grabs.
        if (guardians.stream().anyMatch(g -> g.respondingTo(offender))) return false;
        var guard = guardians.stream().filter(GuardianShellEntity::canRespond).filter(eligible)
                .min(Comparator.comparingDouble(g -> g.squaredDistanceTo(offender))).orElse(null);
        if (guard == null) return false;
        guard.alarm(offender); return guard.respondingTo(offender);
    }
    /** Farm residents share one alarm per threat, including when a resting Guardian sees a monster. */
    public static void observeMobs(GuardianShellEntity witness) {
        var farm = witness.farm();
        if (farm == null || !witness.canRespond() || !(witness.getWorld() instanceof ServerWorld world)) return;
        var mobs = world.getEntitiesByClass(MobEntity.class, farm.area(), mob -> mob.isAlive()
                && farm.contains(mob.getBlockPos()) && !mob.isTeammate(witness)
                && (mob instanceof Monster || threatensVillager(mob, farm)));
        if (mobs.isEmpty()) return;
        mobs.sort(Comparator.comparing((MobEntity mob) -> !threatensVillager(mob, farm))
                .thenComparingDouble(witness::squaredDistanceTo));
        var guards = world.getEntitiesByClass(GuardianShellEntity.class, farm.area().expand(32),
                guard -> farm.equals(guard.farm()));
        for (var mob : mobs) {
            boolean attacking = threatensVillager(mob, farm);
            if (!attacking && !witness.seesFarmTarget(mob)) continue;
            if (respond(mob, guards, guard -> !guard.isTeammate(mob) && !guard.placedStatue()
                    && !guard.isAiDisabled() && (attacking || guard.seesFarmTarget(mob)))) return;
        }
    }
    private static boolean threatensVillager(MobEntity mob, FarmSite farm) {
        return mob.getTarget() instanceof VillagerEntity villager && farm.contains(villager.getBlockPos());
    }
    /** Actual sight admits visiting Drake Morphs and retains the authored farmhouse intrusion rule. */
    public static void observePlayers(GuardianShellEntity witness) {
        if (!(witness.getWorld() instanceof ServerWorld world) || witness.farm() == null || !witness.canRespond()) return;
        var farm = witness.farm();
        // Query the world's player list directly; Connector's spatial index can lag player moves/resizing.
        for (var player : world.getPlayers(
                p -> (farm.insideFarmhouse(p.getPos()) || FarmDiscipline.escaped(p) && farm.contains(p.getBlockPos())
                        || MoldedDrake.active(p) && !FarmDiscipline.registeredAt(p, farm) && farm.contains(p.getBlockPos())
                        && !(p.currentScreenHandler instanceof sscextras.screen.FarmMerchantScreenHandler)
                        && !FarmConversionState.get(p.getServer()).admissions.containsKey(p.getUuid())) && captureEligible(p, farm)
                    && (FarmDiscipline.escaped(p) || EarthenDrake.stage(p) >= 0 || MoldedDrake.active(p)
                        || sscextras.entities.golem.DrakeGolem.is(p) && FarmDiscipline.registeredAt(p, farm))
                    && !sscextras.entities.player.PlayerControl.active(p) && !p.hasVehicle() && !p.hasPassengers()
                    && !sscextras.events.drakes.DrakeLeashing.attached(p) && witness.seesFarmTarget(p))) {
            var guards = world.getEntitiesByClass(GuardianShellEntity.class, farm.area().expand(32),
                    g -> g.isAlive() && farm.equals(g.farm()));
            if (guards.stream().anyMatch(g -> g.respondingTo(player))) continue;
            FarmLabor.interrupt(player); FarmCommands.offence(player, player.getBlockPos());
            if (respond(player, guards)) FarmConversions.hint(player, FarmDiscipline.escaped(player) ? "escapee_spotted"
                    : farm.insideFarmhouse(player.getPos()) ? "farmhouse_spotted" : "morph_spotted");
        }
    }
    public static void delivered(GuardianShellEntity guard, ServerPlayerEntity player) {
        if (!(guard.getWorld() instanceof ServerWorld world) || guard.farm() == null) return;
        FarmConversions.delivered(player, guard.farm());
        clearAlert(player, guard.farm());
    }
    static boolean pursued(ServerPlayerEntity player, FarmSite farm) {
        return !player.getServerWorld().getEntitiesByClass(GuardianShellEntity.class, farm.area().expand(32),
                guard -> guard.isAlive() && farm.equals(guard.farm()) && guard.respondingTo(player)).isEmpty();
    }
    static void clearAlert(ServerPlayerEntity player, FarmSite farm) {
        FarmDiscipline.clear(player);
        for (var guard : player.getServerWorld().getEntitiesByClass(GuardianShellEntity.class, farm.area().expand(32),
                g -> farm.equals(g.farm()))) guard.clearOffender(player.getUuid());
    }
}
